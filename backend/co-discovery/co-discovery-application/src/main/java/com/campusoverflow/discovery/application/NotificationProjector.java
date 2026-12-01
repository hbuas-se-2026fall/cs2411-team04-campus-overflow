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

    public NotificationProjector(NotificationRepository notifications, IdentityApi identity) {
        this.notifications = notifications;
        this.identity = identity;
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

    /** 统一封装「判重 + 构造 + 落库」；唯一键 {@code (source_event_id, recipient_id)} 兜底。 */
    private void notify(long recipientId, NotificationType type, String title, String link, String eventId,
                        Instant at) {
        if (notifications.exists(eventId, recipientId)) {
            log.debug("跳过重复通知 recipient={} type={} event={}", recipientId, type, eventId);
            return;
        }
        notifications.save(Notification.create(recipientId, type, title, link, eventId, at));
    }

    private String name(long userId) {
        return identity.findUser(userId).map(UserSummary::displayName).orElse(UNKNOWN_NAME);
    }

    private static String questionLink(long questionId) {
        return "/questions/" + questionId;
    }
}
