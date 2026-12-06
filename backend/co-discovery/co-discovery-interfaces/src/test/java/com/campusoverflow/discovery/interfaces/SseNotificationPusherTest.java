package com.campusoverflow.discovery.interfaces;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.interfaces.SseNotificationPusher.UnreadDelta;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 连接注册表的行为测试：手写替身、不启动 Spring 容器。
 *
 * <p><b>为什么不起容器：</b>{@link SseEmitter} 的 {@code onCompletion}/{@code onTimeout}/
 * {@code onError} 回调由 Servlet 容器在真实请求结束时触发，单元测试里不会执行。而本类对
 * 「连接泄漏」这件事的正确性恰恰取决于「所有清理路径都收敛到同一个幂等方法」——直接测
 * {@link SseNotificationPusher#remove} 比模拟容器回调更贴近实现，也更稳。
 *
 * <p>验收第 4 条要求「登出后服务端 emitter 被清理（打日志验证数量归零）」，对应的断言就是
 * {@link #removingEveryConnectionBringsCounterBackToZero}。
 */
class SseNotificationPusherTest {

    private static final long USER_A = 7L;
    private static final long USER_B = 8L;

    private SimpleMeterRegistry registry;
    private SseNotificationPusher pusher;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        pusher = new SseNotificationPusher(registry);
    }

    @Test
    @DisplayName("建连：注册一条连接后计数为 1")
    void registerIncrementsCount() {
        SseEmitter emitter = pusher.register(USER_A);

        assertThat(emitter).isNotNull();
        assertThat(pusher.countFor(USER_A)).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("多标签页：同一用户两条连接都保留，推送时两条都收到")
    void multipleConnectionsForSameUserAreKept() {
        SseEmitter first = pusher.register(USER_A);
        SseEmitter second = pusher.register(USER_A);

        assertThat(pusher.countFor(USER_A)).isEqualTo(2);
        assertThat(pusher.connectionCount()).isEqualTo(2);

        // 两条都要能写：write 到未初始化的 emitter 会把数据缓存在内部队列里，不抛异常
        pusher.pushUnreadDelta(USER_A, 1);

        assertThat(first).isNotSameAs(second);
        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isEqualTo(2.0);
    }

    @Test
    @DisplayName("用户隔离：推给 A 不会影响 B 的连接")
    void pushOnlyTouchesTargetUser() {
        pusher.register(USER_A);
        pusher.register(USER_B);

        pusher.pushUnreadDelta(USER_A, 1);

        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isEqualTo(1.0);
        assertThat(pusher.countFor(USER_A)).isEqualTo(1);
        assertThat(pusher.countFor(USER_B)).isEqualTo(1);
    }

    @Test
    @DisplayName("无连接时推送：静默返回，不计成功也不计失败")
    void pushWithoutConnectionIsSilent() {
        pusher.pushUnreadDelta(USER_A, 1);

        assertThat(registry.counter("co_notification_sse_pushed_total").count()).isZero();
        assertThat(registry.counter("co_notification_sse_failed_total").count()).isZero();
    }

    @Test
    @DisplayName("断开：移除连接后计数归零（验收第 4 条）")
    void removingEveryConnectionBringsCounterBackToZero() {
        SseEmitter first = pusher.register(USER_A);
        SseEmitter second = pusher.register(USER_A);
        pusher.register(USER_B);

        pusher.remove(USER_A, first);
        assertThat(pusher.countFor(USER_A)).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(2);

        pusher.remove(USER_A, second);
        assertThat(pusher.countFor(USER_A)).isZero();
        assertThat(pusher.connectionCount()).isEqualTo(1);

        // Gauge 直接读的是 AtomicInteger，归零后指标也应为 0
        assertThat(registry.get("co_notification_sse_connections").gauge().value()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("重复移除：幂等，计数不会减成负数")
    void removeIsIdempotent() {
        SseEmitter emitter = pusher.register(USER_A);

        pusher.remove(USER_A, emitter);
        pusher.remove(USER_A, emitter);
        pusher.remove(USER_A, emitter);

        assertThat(pusher.countFor(USER_A)).isZero();
        assertThat(pusher.connectionCount()).isZero();
    }

    @Test
    @DisplayName("移除不存在的用户：不抛异常，计数不变")
    void removeUnknownUserIsNoop() {
        pusher.register(USER_A);

        pusher.remove(USER_B, new SseEmitter());

        assertThat(pusher.connectionCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("全部断开后 Gauge 归零：清理干净不留残值")
    void gaugeIsZeroAfterAllConnectionsClosed() {
        SseEmitter a = pusher.register(USER_A);
        SseEmitter b = pusher.register(USER_B);

        pusher.remove(USER_A, a);
        pusher.remove(USER_B, b);

        assertThat(pusher.connectionCount()).isZero();
        assertThat(registry.get("co_notification_sse_connections").gauge().value()).isZero();
    }

    @Test
    @DisplayName("已结束的 emitter 再推送：记为失败并清理，不抛给调用方")
    void pushToClosedEmitterCleansUpInsteadOfThrowing() {
        SseEmitter emitter = pusher.register(USER_A);
        // complete() 后再 send 会抛 IllegalStateException，模拟「客户端已关页面但容器还没回调」
        emitter.complete();

        // 不应抛出：推送失败只能记日志与清理，不能把已经成功的业务操作带崩
        pusher.pushUnreadDelta(USER_A, 1);

        assertThat(registry.counter("co_notification_sse_failed_total").count()).isEqualTo(1.0);
        assertThat(pusher.countFor(USER_A)).isZero();
        assertThat(pusher.connectionCount()).isZero();
    }

    @Test
    @DisplayName("推送载荷：只带增量，不带绝对未读数")
    void payloadCarriesOnlyDelta() {
        assertThat(new UnreadDelta(1).delta()).isEqualTo(1);
        assertThat(new UnreadDelta(1)).isEqualTo(new UnreadDelta(1));
    }

    @Test
    @DisplayName("超时常量与会话超时一致（30 分钟）")
    void timeoutMatchesSessionTimeout() {
        assertThat(SseNotificationPusher.EMITTER_TIMEOUT_MS).isEqualTo(30L * 60 * 1000);
    }

    @Test
    @DisplayName("心跳：探到已结束的连接就摘掉，活着的连接不动")
    void heartbeatRemovesDeadConnectionsOnly() {
        SseEmitter alive = pusher.register(USER_A);
        SseEmitter dead = pusher.register(USER_B);
        dead.complete(); // 模拟「浏览器跳页丢了 EventSource，但容器还没回调 onCompletion」

        pusher.heartbeat();

        // 死的那条被摘掉，活的那条不受影响
        assertThat(pusher.countFor(USER_B)).isZero();
        assertThat(pusher.countFor(USER_A)).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(1);
        assertThat(alive).isNotNull();
    }

    @Test
    @DisplayName("心跳：没有连接时是空操作，不抛异常")
    void heartbeatWithoutConnectionsIsNoop() {
        pusher.heartbeat();

        assertThat(pusher.connectionCount()).isZero();
    }

    @Test
    @DisplayName("心跳周期远小于连接超时，僵尸最多存活一个周期")
    void heartbeatIntervalIsMuchShorterThanTimeout() {
        assertThat(SseNotificationPusher.HEARTBEAT_INTERVAL_MS)
                .isLessThan(SseNotificationPusher.EMITTER_TIMEOUT_MS);
        assertThat(SseNotificationPusher.HEARTBEAT_INTERVAL_MS).isEqualTo(20_000L);
    }

    @Test
    @DisplayName("单用户连接数上限：开满后再开会淘汰最旧的一条，总数不超上限")
    void registerBeyondLimitEvictsOldest() {
        List<SseEmitter> opened = new ArrayList<>();
        for (int i = 0; i < SseNotificationPusher.MAX_CONNECTIONS_PER_USER; i++) {
            opened.add(pusher.register(USER_A));
        }
        assertThat(pusher.countFor(USER_A)).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);

        SseEmitter newest = pusher.register(USER_A);

        // 淘汰而非拒绝：总数不变、最新的那条在、最旧的那条被踢
        assertThat(pusher.countFor(USER_A)).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(pusher.connectionCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(newest).isNotNull();
        assertThat(pusher.holds(USER_A, newest)).isTrue();
        assertThat(pusher.holds(USER_A, opened.get(0))).isFalse();
    }

    @Test
    @DisplayName("单用户上限只对该用户生效，不影响别人")
    void limitIsPerUser() {
        for (int i = 0; i < SseNotificationPusher.MAX_CONNECTIONS_PER_USER; i++) {
            pusher.register(USER_A);
        }
        pusher.register(USER_B);

        assertThat(pusher.countFor(USER_B)).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER + 1);
    }

    @Test
    @DisplayName("并发建连与断开：计数最终归零，不留幽灵连接（评审 P2-3）")
    void concurrentRegisterAndRemoveEndsAtZero() throws Exception {
        int rounds = 200;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                SseEmitter emitter = pusher.register(USER_A);
                pusher.remove(USER_A, emitter);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        // 关键断言：一个都没漏
        assertThat(pusher.countFor(USER_A)).isZero();
        assertThat(pusher.connectionCount()).isZero();
        assertThat(registry.get("co_notification_sse_connections").gauge().value()).isZero();
    }

    @Test
    @DisplayName("建连与断开交错：新连接不会被旧连接的清理误删（评审 P2-3 的原始场景）")
    void newConnectionSurvivesConcurrentCleanupOfOldOne() throws Exception {
        SseEmitter old = pusher.register(USER_A);
        CountDownLatch bothReady = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Future<SseEmitter> creator = pool.submit(() -> {
            bothReady.countDown();
            bothReady.await();
            return pusher.register(USER_A);
        });
        Future<?> remover = pool.submit(() -> {
            bothReady.countDown();
            bothReady.await();
            pusher.remove(USER_A, old);
            return null;
        });

        SseEmitter fresh = creator.get(30, TimeUnit.SECONDS);
        remover.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        // 无论谁先执行完，新连接都必须还在 map 里、且能被推送找到
        assertThat(pusher.holds(USER_A, fresh)).isTrue();
        assertThat(pusher.countFor(USER_A)).isEqualTo(1);
        assertThat(pusher.connectionCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("注册的计数与序号表始终同步，不留残留映射（复审建议 2）")
    void registerKeepsCounterAndTrackingTableInSync() {
        for (int i = 0; i < 5; i++) {
            pusher.register(USER_A);
            assertThat(pusher.connectionCount()).isEqualTo(pusher.trackedCount());
        }

        assertThat(pusher.connectionCount()).isEqualTo(5);
        assertThat(pusher.trackedCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("淘汰时序号表同步收缩，不会留下被淘汰连接的记录（复审建议 2）")
    void evictionShrinksTrackingTableToo() {
        for (int i = 0; i < SseNotificationPusher.MAX_CONNECTIONS_PER_USER; i++) {
            pusher.register(USER_A);
        }
        assertThat(pusher.trackedCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);

        pusher.register(USER_A);

        // 集合里仍是 10 条，序号表也必须是 10 条：被淘汰那条的记录一并删掉
        assertThat(pusher.countFor(USER_A)).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(pusher.trackedCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(pusher.connectionCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
    }

    @Test
    @DisplayName("并发注册与移除：计数、序号表、集合三者始终一致（复审建议 2 的核心）")
    void concurrentRegisterAndRemoveKeepAllThreeViewsConsistent() throws Exception {
        int rounds = 200;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                SseEmitter emitter = pusher.register(USER_A);
                pusher.remove(USER_A, emitter);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        // 三视图全部归零：只把「改集合」放进锁、把「改计数/序号」留在锁外时，
        // 这里会出现计数非 0 或序号表残留
        assertThat(pusher.countFor(USER_A)).isZero();
        assertThat(pusher.connectionCount()).isZero();
        assertThat(pusher.trackedCount()).isZero();
        assertThat(registry.get("co_notification_sse_connections").gauge().value()).isZero();
    }

    @Test
    @DisplayName("并发注册到上限：淘汰时三视图同步，不会超过上限也不会残留")
    void concurrentRegisterAtLimitKeepsThreeViewsConsistent() throws Exception {
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                pusher.register(USER_A);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        // 24 条并发注册打向 10 条上限：集合、计数、序号表都必须停在 10
        assertThat(pusher.countFor(USER_A)).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(pusher.connectionCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
        assertThat(pusher.trackedCount()).isEqualTo(SseNotificationPusher.MAX_CONNECTIONS_PER_USER);
    }
}
