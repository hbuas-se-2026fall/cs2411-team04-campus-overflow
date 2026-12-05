package com.campusoverflow.discovery.interfaces;

import com.campusoverflow.discovery.application.NotificationPushPort;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
 *   <li>写事件时抛 {@link IOException}（容器还没来得及回调）→ 在 {@link #pushUnreadDelta} 里主动移除</li>
 *   <li>心跳探测发现连接已死 → 在 {@link #heartbeat} 里主动移除</li>
 * </ol>
 * 前四条路都收敛到 {@link #remove}，它是幂等的（{@code Set.remove} 对不存在的元素返回 false），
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

    private final Map<Long, Set<SseEmitter>> connections = new ConcurrentHashMap<>();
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
        connections.computeIfAbsent(userId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
        activeConnections.incrementAndGet();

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
            try {
                emitter.send(SseEmitter.event().name("unread").data(new UnreadDelta(delta)));
                pushed.increment();
            } catch (IOException | IllegalStateException e) {
                // 连接已断（客户端关页面/断网）但容器还没回调 onError：主动摘掉，避免下次再写
                failed.increment();
                log.debug("SSE 推送失败，清理连接 userId={} 原因={}", recipientId, e.getMessage());
                remove(recipientId, emitter);
                try {
                    emitter.completeWithError(e);
                } catch (RuntimeException ignored) {
                    // 已经结束的 emitter 再 complete 会抛，忽略即可
                }
            }
        }
    }

    /**
     * 幂等移除：不存在的连接直接返回 false，不影响计数。
     *
     * <p>包级可见是为了让测试能直接验证「四条清理路径都收敛到这一个方法」这件事——
     * 容器的 {@code onCompletion}/{@code onTimeout}/{@code onError} 回调无法在单元测试里触发
     * （{@code ResponseBodyEmitter} 的回调由 Servlet 容器调用，不初始化 handler 就不会执行），
     * 而这三条路径的实现就是转调本方法。直接测它等价于测那三条，且不需要起容器。
     */
    void remove(long userId, SseEmitter emitter) {
        Set<SseEmitter> emitters = connections.get(userId);
        if (emitters != null && emitters.remove(emitter)) {
            activeConnections.decrementAndGet();
            log.info("SSE 连接关闭 userId={} 该用户剩余={} 全局剩余={}",
                    userId, emitters.size(), activeConnections.get());
            if (emitters.isEmpty()) {
                // 用 remove(key, value) 而不是 remove(key)：期间可能刚好有新连接插进来，
                // 无条件删 key 会把刚建立的连接从表里抹掉，那条连接从此收不到任何推送
                connections.remove(userId, emitters);
            }
        }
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
                try {
                    emitter.send(SseEmitter.event().name("ping").data("1"));
                } catch (IOException | IllegalStateException e) {
                    // 这条连接已经死了（浏览器跳页/关标签/断网），主动摘掉
                    log.debug("SSE 心跳失败，清理连接 userId={} 原因={}", userId, e.getMessage());
                    remove(userId, emitter);
                    try {
                        emitter.completeWithError(e);
                    } catch (RuntimeException ignored) {
                        // 已经结束的 emitter 再 complete 会抛，忽略即可
                    }
                }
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

    /** 全局活跃连接数，供健康检查与验收验证使用。 */
    public int connectionCount() {
        return activeConnections.get();
    }

    /** 推送载荷。只带增量，理由见 {@link NotificationPushPort}。 */
    public record UnreadDelta(int delta) {
    }
}
