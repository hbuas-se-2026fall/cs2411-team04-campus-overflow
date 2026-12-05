package com.campusoverflow.discovery.application;

/**
 * 未读数实时推送端口。
 *
 * <p><b>为什么是端口而不是直接持有 {@code SseEmitter}：</b>{@code SseEmitter} 属于
 * {@code spring-webmvc}，把它引进应用层会让「用例编排」依赖具体的传输协议——应用层就再也
 * 不能脱离 Web 容器做单元测试，也无法在不改代码的前提下换成 WebSocket 或消息队列。
 * 这里只声明「有新通知了，这个用户的未读数 +1」，怎么送到浏览器由接口层决定。
 *
 * <p><b>为什么只推增量而不推绝对未读数：</b>绝对数需要在推送时刻查一次
 * {@code countUnread}，而通知是在事务里落库的，查出来的数可能包含尚未提交的行；
 * 更要紧的是，同一用户可能开着多个标签页，各自推绝对数会在并发下互相覆盖成旧值。
 * 推 {@code +1} 让每个标签页在本地做加法，多端天然一致；建连时再单独推一次绝对数
 * （见 {@code NotificationSseController}）把基线摆正，两者配合不会漂移。
 */
@FunctionalInterface
public interface NotificationPushPort {

    /** 推送端口在测试与「未启用推送」场景下的空实现，避免各处判空。 */
    NotificationPushPort NOOP = (recipientId, delta) -> {
    };

    /**
     * 告诉某个用户「你的未读数又多了 {@code delta} 条」。
     *
     * <p>实现必须是<b>非阻塞、失败不影响主流程</b>的：调用点在通知落库之后，
     * 推送失败只应记日志，不能把已经成功的业务操作回滚。
     */
    void pushUnreadDelta(long recipientId, int delta);
}
