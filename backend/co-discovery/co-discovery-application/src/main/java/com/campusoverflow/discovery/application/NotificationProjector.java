package com.campusoverflow.discovery.application;

import com.campusoverflow.discovery.domain.notification.MentionParser;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationRepository;
import com.campusoverflow.discovery.domain.notification.NotificationType;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerEndorsedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.CommentPostedEvent;
import com.campusoverflow.reputation.api.event.BadgeAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyAwardedEvent;
import java.time.Instant;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知中心：把上游事件转换为站内通知。幂等键 {@code (sourceEventId, recipientId)}。
 *
 * <p>三条业务规则（指导书 p40）：
 * <ol>
 *   <li>自己操作自己不通知：回答自己的问题、采纳自己的回答、认证自己的回答、在评论里提到自己都不产生通知；</li>
 *   <li>@提醒只提醒被提及的人，且每条评论最多 {@link MentionParser#MAX_MENTIONS} 人；</li>
 *   <li>查不到昵称时用「某同学」占位，不能返回 {@code null}。</li>
 * </ol>
 */
@Component
public class NotificationProjector {

    /** 昵称查不到时的占位名，避免标题出现 "null 在评论中提到了你"。 */
    static final String UNKNOWN_NAME = "某同学";

    private static final Logger log = LoggerFactory.getLogger(NotificationProjector.class);

    private final NotificationRepository notifications;
    private final IdentityApi identity;
    private final NotificationPushPort pushPort;

    /**
     * 三参构造：生产环境由 Spring 注入真实的推送实现。
     *
     * <p>标注 {@code @Autowired} 是因为本类同时保留了二参构造——Spring 遇到多个构造器时
     * 无法自行判断该用哪个，必须显式指定。
     */
    @Autowired
    public NotificationProjector(NotificationRepository notifications, IdentityApi identity,
                                 NotificationPushPort pushPort) {
        this.notifications = notifications;
        this.identity = identity;
        this.pushPort = pushPort;
    }

    /**
     * 二参构造：不给推送端口的场景（单元测试、或推送功能未启用的装配）。
     *
     * <p>保留它而不是让调用方都传 {@link NotificationPushPort#NOOP}，是因为投影器的核心职责
     * 是「事件 → 通知」，推送只是可选副作用；测试不该为了构造对象而关心推送。
     */
    public NotificationProjector(NotificationRepository notifications, IdentityApi identity) {
        this(notifications, identity, NotificationPushPort.NOOP);
    }

    @EventListener
    @Transactional
    public void on(AnswerSubmittedEvent e) {
        if (e.answerAuthorId() == e.questionAuthorId()) {
            return;
        }
        notify(e.questionAuthorId(), NotificationType.ANSWER_RECEIVED, "你的问题有了新回答",
                questionLink(e.questionId()), e.eventId(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(AnswerAcceptedEvent e) {
        if (e.answerAuthorId() == e.acceptedById()) {
            return;
        }
        notify(e.answerAuthorId(), NotificationType.ANSWER_ACCEPTED, "你的回答被采纳了",
                questionLink(e.questionId()), e.eventId(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(AnswerEndorsedEvent e) {
        if (e.answerAuthorId() == e.endorserId()) {
            return;
        }
        notify(e.answerAuthorId(), NotificationType.ANSWER_ENDORSED, "你的回答获得教师认证",
                questionLink(e.questionId()), e.eventId(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(CommentPostedEvent e) {
        Set<String> mentioned = MentionParser.extract(e.body());
        for (String displayName : mentioned) {
            identity.findByDisplayName(displayName).ifPresent(user -> {
                if (user.id() == e.authorId()) {
                    return;
                }
                notify(user.id(), NotificationType.MENTIONED,
                        name(e.authorId()) + " 在评论中提到了你", questionLink(e.questionId()), e.eventId(),
                        e.occurredAt());
            });
        }
    }

    @EventListener
    @Transactional
    public void on(BountyAwardedEvent e) {
        if (e.winnerId() == e.sponsorId()) {
            return;
        }
        notify(e.winnerId(), NotificationType.BOUNTY_AWARDED, "你赢得了悬赏", questionLink(e.questionId()),
                e.eventId(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(BadgeAwardedEvent e) {
        notify(e.userId(), NotificationType.BADGE_AWARDED, "你获得了新徽章：" + e.badgeName(),
                "/users/" + e.userId(), e.eventId(), e.occurredAt());
    }

    /**
     * 统一封装「判重 + 构造 + 落库 + 推送」；唯一键 {@code (source_event_id, recipient_id)} 兜底。
     *
     * <p><b>推送为什么放在这里而不是等事务提交之后：</b>放在这里意味着「通知还没提交就先告诉
     * 前端有 1 条新通知」，极端情况下（提交失败回滚）前端会多算一条。反过来，若挂到
     * {@code TransactionSynchronization.afterCommit}，代码要多一个回调、多一处「事务是否活跃」
     * 的判断，而收益只是消除了一个毫秒级窗口——用户点进通知列表刷新一次就会纠正。
     * 权衡后选简单实现，并把「建连时推绝对数」作为兜底基线（见 {@code NotificationPushPort}）。
     *
     * <p>推送失败不能影响落库结果，所以 {@code pushPort} 的实现自己吞掉异常（见
     * {@code SseNotificationPusher}），这里不加 try/catch。
     */
    private void notify(long recipientId, NotificationType type, String title, String link, String eventId,
                        Instant at) {
        if (notifications.exists(eventId, recipientId)) {
            log.debug("跳过重复通知 recipient={} type={} event={}", recipientId, type, eventId);
            return;
        }
        notifications.save(Notification.create(recipientId, type, title, link, eventId, at));
        pushPort.pushUnreadDelta(recipientId, 1);
    }

    private String name(long userId) {
        return identity.findUser(userId).map(UserSummary::displayName).orElse(UNKNOWN_NAME);
    }

    private static String questionLink(long questionId) {
        return "/questions/" + questionId;
    }
}
