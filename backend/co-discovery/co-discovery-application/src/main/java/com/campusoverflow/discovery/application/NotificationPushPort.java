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
 *
 * <p><b>已知限制（评审 P2-4）：</b>推送发生在事务提交<b>之前</b>。若此刻建连或重连的基线查询
 * 在提交之后执行，基线里已经含这条新通知，前端再叠加 {@code +1} 就会多 1。同理事务回滚时
 * 也会多 1，而常驻连接没有周期性对账，误差要等下次重连才自愈。彻底消除需要
 * {@code TransactionSynchronization.afterCommit} + 事件序号（前端只接受更新的版本），
 * 超出本卡范围。当前由三个收敛点限制影响：① 重连必得新基线；② 标记已读时推负数增量，
 * 顺手把累计误差一起拉回；③ 刷新页面重新取绝对数。误差幅度为个位数，且只影响红点显示，
 * 不影响任何数据正确性。
 */
@FunctionalInterface
public interface NotificationPushPort {

    /** 推送端口在测试与「未启用推送」场景下的空实现，避免各处判空。 */
    NotificationPushPort NOOP = (recipientId, delta) -> {
    };

    /**
     * 告诉某个用户「你的未读数变了 {@code delta} 条」。{@code delta} 可以为负
     * （标记已读时推 {@code -1} 或 {@code -n}）。
     *
     * <p>实现必须是<b>非阻塞、失败不影响主流程</b>的：调用点在通知落库/已读之后，
     * 推送失败只应记日志，不能把已经成功的业务操作回滚。
     */
    void pushUnreadDelta(long recipientId, int delta);
}
