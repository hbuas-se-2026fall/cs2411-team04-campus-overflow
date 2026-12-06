package com.campusoverflow.discovery.interfaces;

import com.campusoverflow.discovery.application.NotificationPushPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 连接注册表 + 未读数推送实现。
 *
 * <p><b>为什么放在接口层：</b>{@link SseEmitter} 是 {@code spring-webmvc} 的类型。应用层只认
 * {@link NotificationPushPort} 这个抽象，具体用 SSE、WebSocket 还是长轮询由本层决定——
 * 这样「通知怎么送到浏览器」可以换实现而不动用例代码，应用层也仍然能脱离 Web 容器单测。
 *
 * <p><b>连接生命周期（卡面三个坑之三）：</b>连接会在五种情况下消失，缺任何一种都会泄漏：
 * <ol>
 *   <li>正常结束 → {@code onCompletion}</li>
 *   <li>超过 30 分钟（与 {@code spring.session.timeout} 一致）→ {@code onTimeout}</li>
 *   <li>客户端断网/关页面，容器检测到写失败 → {@code onError}</li>
 *   <li>写事件时抛异常（容器还没来得及回调）→ 在 {@link #pushUnreadDelta} 里主动移除</li>
 *   <li>心跳探测发现连接已死 → 在 {@link #heartbeat} 里主动移除</li>
 * </ol>
 * 五条路都收敛到 {@link #remove}，它是幂等的（{@code Set.remove} 对不存在的元素返回 false），
 * 所以重复回调不会把计数减成负数。
 *
 * <p><b>为什么必须有心跳（第 5 条）：</b>实测发现，浏览器做一次页面跳转（{@code Page.navigate}）
 * 会直接丢弃 {@code EventSource}，但 Servlet 容器<b>不会</b>因此回调 {@code onCompletion}
 * 或 {@code onError}——它要等到这条异步请求真正需要写数据、写失败时才察觉。结果就是每跳一次页面
 * 就在服务端留下一条要等 30 分钟超时才回收的死连接，反复导航几十次后 Gauge 会涨到几十条，
 * 全是僵尸。心跳定期往每条连接写一个极小的 ping，写失败的那条立刻被摘掉，僵尸存活时间从
 * 「30 分钟」压到「一个心跳周期」。附带好处是避免中间的 Nginx/反向代理把长时间无数据的
 * 空闲连接掐掉。
 *
 * <p><b>为什么用 {@code ConcurrentHashMap.newKeySet()} 而不是 {@code ArrayList}：</b>同一个用户
 * 可能开多个标签页，每条连接都要收到推送。{@code CopyOnWriteArraySet} 在读多写少的场景也合适，
 * 但连接建立/断开相对频繁（每个页面一次），{@code newKeySet()} 的综合表现更好，且天然去重
 * （同一个 emitter 不会被注册两次）。
 *
 * <p><b>并发约定（评审 P2-3 与复审建议 2）：</b>{@link #register} 与 {@link #remove} 对同一个
 * 用户的所有状态变更——集合成员、{@code registeredAt} 序号、{@code activeConnections} 计数——
 * 都在 {@code connections} 的同一把 key 锁内完成（{@code compute} / {@code computeIfPresent}）。
 * 只把「改集合」放进锁、把「改计数」留在锁外，会与对方的写操作交错成「计数对、集合错」或反之。
 * 唯一留在锁外的是淘汰旧连接时的 {@code complete()}——那是 I/O，不该在 key 锁里做。
 */
@Component
public class SseNotificationPusher implements NotificationPushPort {

    private static final Logger log = LoggerFactory.getLogger(SseNotificationPusher.class);

    /**
     * 连接超时。取 30 分钟与 {@code spring.session.timeout: 30m} 对齐：会话过期时浏览器已经
     * 无法再认证，继续挂着一个 emitter 只会占内存；到点由容器回调 {@code onTimeout} 清理，
     * 前端 {@code EventSource} 会自动重连并带上新会话。
     */
    static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;

    /**
     * 心跳周期。取 20 秒：比 {@code spring.session.timeout} 小两个数量级，僵尸连接最多存活这么久；
     * 又远大于浏览器 {@code EventSource} 的默认重连间隔（约 3 秒），不会跟正常重连打架。
     */
    static final long HEARTBEAT_INTERVAL_MS = 20_000L;

    /**
     * 单个用户最多保留几条连接。超出时淘汰最旧的一条。
     *
     * <p>没有上限时，一个脚本或 curl 循环就能把内存与心跳成本顶到线性增长——每条连接都占一个
     * 未完成的异步请求、一个 {@code SseEmitter}、以及每 20 秒一次的写。正常用户开十几个标签页
     * 已经很极端，取 10 作上限，超出说明是异常客户端。淘汰而不是拒绝，是为了不让「开了第 11 个
     * 标签页」变成打不开页面的错误：踢掉最旧的那条，最新的照常可用。
     */
    static final int MAX_CONNECTIONS_PER_USER = 10;

    private final Map<Long, Set<SseEmitter>> connections = new ConcurrentHashMap<>();
    /**
     * 每条连接的注册序号，用来判定「谁最旧」。
     *
     * <p>不能靠 {@code ConcurrentHashMap.newKeySet()} 的迭代顺序：它的顺序取决于 hash，
     * 既不保证插入顺序也不保证稳定。拿 {@code iterator().next()} 当「最旧」在某些 key 上
     * 会淘汰刚建的那条，而留下最老的僵尸——这正是上限机制最不该发生的事。
     * 用单调递增的序号记录建连先后，淘汰时取序号最小的那条，行为确定。
     */
    private final Map<SseEmitter, Long> registeredAt = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicInteger activeConnections = new AtomicInteger();
    private final Counter pushed;
    private final Counter failed;

    public SseNotificationPusher(MeterRegistry registry) {
        this.pushed = Counter.builder("co_notification_sse_pushed_total")
                .description("通过 SSE 成功投递的未读数增量条数")
                .register(registry);
        this.failed = Counter.builder("co_notification_sse_failed_total")
                .description("通过 SSE 投递失败的次数（连接已断，已清理）")
                .register(registry);
        Gauge.builder("co_notification_sse_connections", activeConnections, AtomicInteger::get)
                .description("当前活跃的 SSE 连接数（验收第 4 条：登出后应归零）")
                .register(registry);
    }

    /**
     * 为某个用户建立一条连接。调用方负责先把当前未读数推给前端作为基线，
     * 之后收到的都是增量（见 {@link NotificationPushPort} 的说明）。
     */
    public SseEmitter register(long userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);

        // 「注册 + 计数 + 序号 + 淘汰」必须是同一个按 key 原子的操作。
        //
        // 只在 compute 里 add、把 registeredAt.put 与 incrementAndGet 留在锁外，会留下这个交错
        // （复审建议 2）：compute 已经把 emitter 放进 set，但这两步还没执行；此刻心跳或推送发现
        // 这条连接写失败并调 remove —— remove 从 map 里看得到它，于是先 decrement、
        // 再 registeredAt.remove；register 随后才 increment 并 put，结果 Gauge 停在 1 而 map 里
        // 已经没有连接，registeredAt 还留着一条永不清理的映射。
        //
        // 与 remove 的 P2-3 是同一类问题，所以两边都把「改集合」和「改计数/序号」放进同一把锁。
        // 只有淘汰者的 complete() 留在锁外：那是 I/O，不该在 ConcurrentHashMap 的 key 锁里做。
        List<SseEmitter> evicted = new ArrayList<>(1);
        long seq = sequence.incrementAndGet();
        connections.compute(userId, (id, existing) -> {
            Set<SseEmitter> emitters = existing == null ? ConcurrentHashMap.newKeySet() : existing;
            while (emitters.size() >= MAX_CONNECTIONS_PER_USER) {
                SseEmitter victim = oldestOf(emitters);
                emitters.remove(victim);
                evicted.add(victim);
            }
            emitters.add(emitter);
            registeredAt.put(emitter, seq);
            activeConnections.incrementAndGet();
            for (SseEmitter victim : evicted) {
                registeredAt.remove(victim);
                activeConnections.decrementAndGet();
            }
            return emitters;
        });

        for (SseEmitter victim : evicted) {
            log.warn("SSE 连接数达到上限 {}，淘汰一条旧连接 userId={}", MAX_CONNECTIONS_PER_USER, userId);
            try {
                victim.complete();
            } catch (RuntimeException ignored) {
                // 已经结束的 emitter 再 complete 会抛，忽略即可
            }
        }

        // 三条清理路径都指向同一个 remove；它幂等，重复回调不会把计数减成负数
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(() -> remove(userId, emitter));
        emitter.onError(e -> remove(userId, emitter));

        log.info("SSE 连接建立 userId={} 该用户连接数={} 全局连接数={}",
                userId, countFor(userId), activeConnections.get());
        return emitter;
    }

    @Override
    public void pushUnreadDelta(long recipientId, int delta) {
        Set<SseEmitter> emitters = connections.get(recipientId);
        if (emitters == null || emitters.isEmpty()) {
            // 用户没开页面，属正常情况，不打 warn 以免刷日志
            return;
        }
        for (SseEmitter emitter : emitters) {
            deliver(recipientId, emitter, SseEmitter.event().name("unread").data(new UnreadDelta(delta)));
        }
    }

    /**
     * 给一条连接写一个用户可见的事件（未读数增量、建连基线）。
     *
     * <p><b>为什么单独抽出来：</b>{@link #pushUnreadDelta} 与建连基线（{@code NotificationSseController}）
     * 的失败处理必须完全一致——都是「记 failed → remove → completeWithError」，两处各写一遍迟早会漂移。
     * 抽成一个方法后，两者的差别只剩「写什么事件」。
     *
     * <p><b>为什么兜 {@code RuntimeException} 而不只是 {@code IllegalStateException}：</b>端口契约
     * 写着「推送失败不影响主流程」，而 {@code pushUnreadDelta} 的调用点在 {@code NotificationProjector}
     * 的事务里。只要漏一种（例如 Jackson 序列化抛出的任意 RuntimeException），它就会冒泡到投影器 →
     * 通知事务回滚 → OutboxRelay 重试 → 同一个异常再抛一次，形成循环。
     *
     * @return 写入成功返回 {@code true}
     */
    boolean deliver(long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        return send(userId, emitter, event, true);
    }

    /**
     * 心跳探测：与 {@link #deliver} 走同一套失败处理，但成功不计入 {@code pushed}。
     *
     * <p>{@code co_notification_sse_pushed_total} 的含义是「用户可见的推送条数」。心跳 ping 只是
     * 探活，如果也计入，指标会随在线时长线性膨胀，把「真实推送量」淹掉——那样这个指标就没法用了。
     */
    private void probe(long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        send(userId, emitter, event, false);
    }

    private boolean send(long userId, SseEmitter emitter, SseEmitter.SseEventBuilder event, boolean countPushed) {
        try {
            emitter.send(event);
            if (countPushed) {
                pushed.increment();
            }
            return true;
        } catch (IOException | RuntimeException e) {
            failed.increment();
            log.debug("SSE 写入失败，清理连接 userId={} 原因={}", userId, e.getMessage());
            remove(userId, emitter);
            try {
                emitter.completeWithError(e);
            } catch (RuntimeException ignored) {
                // 已经结束的 emitter 再 complete 会抛，忽略即可
            }
            return false;
        }
    }

    /**
     * 幂等移除：不存在的连接直接返回 false，不影响计数。
     *
     * <p>包级可见是为了让测试能直接验证「五条清理路径都收敛到这一个方法」这件事——
     * 容器的 {@code onCompletion}/{@code onTimeout}/{@code onError} 回调无法在单元测试里触发
     * （{@code ResponseBodyEmitter} 的回调由 Servlet 容器调用，不初始化 handler 就不会执行），
     * 而这三条路径的实现就是转调本方法。直接测它等价于测那三条，且不需要起容器。
     *
     * <p><b>为什么整段放进 {@code computeIfPresent}：</b>「删元素 → 判空 → 删 key」三步分开写不是
     * 原子的。存在这个交错：remove 删掉旧 emitter 后 {@code isEmpty()} 为 true；同一用户的新连接
     * 此时 {@code add} 进同一个 set；remove 再执行 {@code connections.remove(userId, emitters)}，
     * 把这个<b>含新连接</b>的 set 从 map 里删掉。两参 {@code remove(key, value)} 只防「map 里的值
     * 已被换成另一个 set」，防不住「往同一个 set 里 add」。用 {@code computeIfPresent} 把三步合成
     * 一次按 key 原子的操作，register 也走同一把锁，交错就消失了。
     */
    void remove(long userId, SseEmitter emitter) {
        // 与 register 对称：改集合、改序号表、改计数必须在同一把 key 锁里完成。
        // 若只把「删集合元素」放进 compute、把 decrementAndGet 留在锁外，会与 register 的
        // incrementAndGet 交错成「计数对、集合错」——复审建议 2 指出的正是这一类。
        boolean[] removed = {false};
        connections.computeIfPresent(userId, (id, emitters) -> {
            if (!emitters.remove(emitter)) {
                // 不是这条连接（或已被移除），原样保留这个 set
                return emitters;
            }
            removed[0] = true;
            registeredAt.remove(emitter);
            activeConnections.decrementAndGet();
            return emitters.isEmpty() ? null : emitters;
        });
        if (!removed[0]) {
            return;
        }
        Set<SseEmitter> remaining = connections.get(userId);
        log.info("SSE 连接关闭 userId={} 该用户剩余={} 全局剩余={}",
                userId, remaining == null ? 0 : remaining.size(), activeConnections.get());
    }

    /**
     * 这批连接里最早建立的那条。按注册序号取最小值，不依赖集合的迭代顺序。
     *
     * <p>理论上不会为空（调用方保证 {@code emitters.size() >= MAX_CONNECTIONS_PER_USER >= 1}），
     * 但并发下若某条连接在遍历途中被别的线程摘掉，仍取兜底值保证不死循环。
     */
    private SseEmitter oldestOf(Set<SseEmitter> emitters) {
        SseEmitter oldest = null;
        long oldestSeq = Long.MAX_VALUE;
        for (SseEmitter candidate : emitters) {
            long seq = registeredAt.getOrDefault(candidate, Long.MAX_VALUE);
            if (seq < oldestSeq) {
                oldestSeq = seq;
                oldest = candidate;
            }
        }
        return oldest == null ? emitters.iterator().next() : oldest;
    }

    /**
     * 心跳：定期给每条连接写一个 ping，写失败的就是僵尸连接，立刻摘掉。
     *
     * <p>没有这一步，浏览器跳页留下的死连接要等 {@link #EMITTER_TIMEOUT_MS}（30 分钟）才回收，
     * 反复导航几十次 Gauge 就会涨到几十条全是僵尸。加上心跳后僵尸存活时间被压到一个心跳周期。
     *
     * <p>用 {@code @Scheduled} 而非独立线程池：项目已经在 {@code CampusOverflowApplication}
     * 上开了 {@code @EnableScheduling}（Outbox 中继在用），复用同一个调度器即可，不必再引一个线程池。
     * 单个心跳的耗时是「写一次几字节」，20 秒一次，不会阻塞中继。
     */
    @Scheduled(fixedDelay = HEARTBEAT_INTERVAL_MS)
    public void heartbeat() {
        if (connections.isEmpty()) {
            return;
        }
        int before = activeConnections.get();
        for (Map.Entry<Long, Set<SseEmitter>> entry : connections.entrySet()) {
            long userId = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                // 死连接（浏览器跳页/关标签/断网）在这里被发现并摘掉。
                // 走 probe 而不是 deliver：心跳不计入 pushed，否则指标会随在线时长膨胀。
                probe(userId, emitter, SseEmitter.event().name("ping").data("1"));
            }
        }
        int after = activeConnections.get();
        if (after != before) {
            log.info("SSE 心跳清理僵尸连接 {} -> {}", before, after);
        }
    }

    /** 某个用户当前有几条连接（同一账号多标签页时 > 1）。 */
    public int countFor(long userId) {
        Set<SseEmitter> emitters = connections.get(userId);
        return emitters == null ? 0 : emitters.size();
    }

    /**
     * 这条连接是否还挂在注册表里。包级可见，供测试验证「淘汰了谁」「新连接没被误删」。
     *
     * <p>不能只看 {@code countFor} 判断淘汰对象：数量相同但内容可能已被换掉，那正是
     * P2-3 竞态的形态——计数对、连接错。
     */
    boolean holds(long userId, SseEmitter emitter) {
        Set<SseEmitter> emitters = connections.get(userId);
        return emitters != null && emitters.contains(emitter);
    }

    /** 全局活跃连接数，供健康检查与验收验证使用。 */
    public int connectionCount() {
        return activeConnections.get();
    }

    /**
     * 序号表里还留着几条记录。包级可见，只给测试用。
     *
     * <p>它必须始终等于 {@link #connectionCount()}。两者不等就是「计数对、序号表残留」——
     * 复审建议 2 描述的那类交错：{@code register} 的 {@code put} 落在 {@code remove} 的
     * {@code remove} 之后，留下一条永远不会被清理的映射，进而让淘汰逻辑选错对象。
     * 只看 {@code countFor} 发现不了这种残留（集合里确实没这条连接了）。
     */
    int trackedCount() {
        return registeredAt.size();
    }

    /** 推送载荷。只带增量，理由见 {@link NotificationPushPort}。 */
    public record UnreadDelta(int delta) {
    }
}
