package com.campusoverflow.discovery.application;

import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationRepository;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用例：通知中心（列表、未读数、已读）。
 *
 * <p><b>已读操作为什么要推负数增量（评审 P1-1）：</b>改造前顶栏每 30 秒轮询一次未读数，
 * 「标记已读」后最多半分钟红点自己会降下去。改成 SSE 后，服务端只在<b>新通知落库</b>时推
 * {@code +1}，已读不推任何事件——结果是 SSE 正常工作时红点只能加不能减，刷新页面才归零。
 * 这是替代轮询带来的功能回归，必须在服务端补上：{@code markRead} 推 {@code -1}，
 * {@code markAllRead} 推 {@code -affected}。
 *
 * <p>推负数而不是推新基线，理由与 {@link NotificationPushPort} 一致：绝对数在事务内查会读到
 * 未提交行，多标签页并发也会互相覆盖。负数增量与 {@code +1} 走同一条路径，天然一致。
 * 顺带的好处是它把 P2-4 的累计误差也一起拉回来——每次已读都是一次收敛点。
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final NotificationPushPort pushPort;
    private final Clock clock;

    /**
     * 单参构造：保留给既有测试与「未启用推送」的场景。
     *
     * <p>不能删——{@code NotificationServiceTest} 的 6 个用例都走单参构造，
     * 删掉会全部编译失败，违反「不改已有测试」的规约。时钟用系统默认值。
     */
    public NotificationService(NotificationRepository notifications) {
        this(notifications, NotificationPushPort.NOOP, Clock.systemUTC());
    }

    /**
     * 双参构造：保留给需要断言推送的测试（{@code NotificationServiceDeleteTest} 等）。
     * 时钟用系统默认值。
     */
    public NotificationService(NotificationRepository notifications, NotificationPushPort pushPort) {
        this(notifications, pushPort, Clock.systemUTC());
    }

    @Autowired
    public NotificationService(NotificationRepository notifications, NotificationPushPort pushPort, Clock clock) {
        this.notifications = notifications;
        this.pushPort = pushPort;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResult<NotificationView> list(Actor actor, PageRequest page) {
        return notifications.findByRecipient(actor.userId(), page).map(NotificationService::toView);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Actor actor) {
        return notifications.countUnread(actor.userId());
    }

    /**
     * 标记单条已读。找不到抛 {@code DIS-4001}；非接收者由 {@link Notification#markRead(long)} 抛
     * {@code DIS-3001}；已读时重复调用幂等。
     *
     * <p>只在「本次真的从未读变已读」时推 {@code -1}：重复调用若也推，红点会被越减越小。
     */
    @Transactional
    public void markRead(Actor actor, long notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new NotFoundException("DIS-4001", "通知不存在：" + notificationId));
        boolean wasUnread = !notification.read() && !notification.deleted();
        notification.markRead(actor.userId());
        notifications.save(notification);
        if (wasUnread) {
            pushPort.pushUnreadDelta(actor.userId(), -1);
        }
    }

    /**
     * 删除通知（软删除）。找不到抛 {@code DIS-4001}；非接收者由
     * {@link Notification#softDelete(long, Instant)} 抛 {@code DIS-3002}；重复删除幂等。
     *
     * <p><b>删除未读通知必须推 {@code -1}</b>：列表与未读数都会被过滤掉这条通知，若红点不减，
     * 顶栏数字会与实际列表不一致。只在本条「删除前确实未读且未删除」时推，重复删除不重复减，
     * 否则红点会被越减越小甚至变负。
     */
    @Transactional
    public void delete(Actor actor, long notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new NotFoundException("DIS-4001", "通知不存在：" + notificationId));
        boolean wasUnread = !notification.read() && !notification.deleted();
        notification.softDelete(actor.userId(), clock.instant());
        notifications.save(notification);
        if (wasUnread) {
            pushPort.pushUnreadDelta(actor.userId(), -1);
        }
    }

    /**
     * 全部标记已读，返回受影响条数。
     *
     * <p>受影响条数为 0 时不推：本来就没有未读，推 {@code -0} 没有意义，推负数会让红点变负。
     */
    @Transactional
    public int markAllRead(Actor actor) {
        int affected = notifications.markAllRead(actor.userId());
        if (affected > 0) {
            pushPort.pushUnreadDelta(actor.userId(), -affected);
        }
        return affected;
    }

    private static NotificationView toView(Notification n) {
        return new NotificationView(n.id(), n.type().name(), n.title(), n.link(), n.read(), n.createdAt());
    }
}
