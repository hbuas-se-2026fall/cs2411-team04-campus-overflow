package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.StubIdentity;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationType;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerEndorsedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.CommentPostedEvent;
import com.campusoverflow.reputation.api.event.BadgeAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyAwardedEvent;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 通知投影器的应用层测试：手写替身、不启动 Spring。
 * 覆盖「自答不通知」「@最多 5 人」「查不到昵称用某同学」「同一事件只产生一条通知」四条规则。
 */
class NotificationProjectorTest {

    private static final Instant NOW = Instant.parse("2026-11-29T03:00:00Z");
    private static final long QUESTION_ID = 10L;
    private static final long ASKER = 1L;
    private static final long ANSWERER = 2L;

    private InMemoryNotifications notifications;
    private StubIdentity identity;
    private NotificationProjector projector;

    @BeforeEach
    void setUp() {
        notifications = new InMemoryNotifications();
        identity = new StubIdentity()
                .withUser(ASKER, "张同学")
                .withUser(ANSWERER, "李同学");
        projector = new NotificationProjector(notifications, identity);
    }

    @Test
    @DisplayName("回答：通知问题作者")
    void answerNotifiesQuestionAuthor() {
        projector.on(answer("e-answer"));

        assertThat(notifications.all()).singleElement().satisfies(n -> {
            assertThat(n.recipientId()).isEqualTo(ASKER);
            assertThat(n.type()).isEqualTo(NotificationType.ANSWER_RECEIVED);
            assertThat(n.title()).isEqualTo("你的问题有了新回答");
            assertThat(n.link()).isEqualTo("/questions/" + QUESTION_ID);
            assertThat(n.read()).isFalse();
            assertThat(n.sourceEventId()).isEqualTo("e-answer");
        });
    }

    @Test
    @DisplayName("自答：回答自己的问题不通知")
    void selfAnswerDoesNotNotify() {
        projector.on(new AnswerSubmittedEvent("e-self", NOW, 100L, QUESTION_ID, ASKER, ASKER, "跳表怎么实现"));

        assertThat(notifications.all()).isEmpty();
    }

    @Test
    @DisplayName("采纳：通知回答者；自己采纳自己不通知")
    void acceptanceNotifiesAnswerAuthorOnly() {
        projector.on(accepted("e-accept", ASKER));

        assertThat(notifications.all()).singleElement()
                .satisfies(n -> assertThat(n.type()).isEqualTo(NotificationType.ANSWER_ACCEPTED));

        projector.on(accepted("e-self-accept", ANSWERER));

        assertThat(notifications.all()).hasSize(1);
    }

    @Test
    @DisplayName("教师认证：通知回答者")
    void endorsementNotifiesAnswerAuthor() {
        projector.on(new AnswerEndorsedEvent("e-endorse", NOW, 100L, QUESTION_ID, ANSWERER, 9L, "跳表怎么实现"));

        assertThat(notifications.all()).singleElement()
                .satisfies(n -> assertThat(n.type()).isEqualTo(NotificationType.ANSWER_ENDORSED));
    }

    @Test
    @DisplayName("@提醒：每个被提及的人各收到一条")
    void mentionNotifiesEachMentionedUser() {
        identity.withUser(3L, "王同学");

        projector.on(comment("e-comment", "请教一下 @李同学 和 @王同学"));

        assertThat(notifications.all()).hasSize(2)
                .allSatisfy(n -> assertThat(n.type()).isEqualTo(NotificationType.MENTIONED))
                .extracting(Notification::recipientId)
                .containsExactlyInAnyOrder(ANSWERER, 3L);
    }

    @Test
    @DisplayName("@提醒：每条评论最多 5 人")
    void mentionIsCappedAtFive() {
        for (long id = 20L; id < 27L; id++) {
            identity.withUser(id, "同学" + id);
        }

        projector.on(comment("e-many", "@同学20 @同学21 @同学22 @同学23 @同学24 @同学25 @同学26"));

        assertThat(notifications.all()).hasSize(5);
    }

    @Test
    @DisplayName("@提醒：作者昵称查不到时用「某同学」占位")
    void unknownUserFallsBackToPlaceholder() {
        projector.on(comment("e-anon", "请问 @李同学 这个怎么理解", 99L));

        assertThat(notifications.all()).singleElement().satisfies(n -> {
            assertThat(n.recipientId()).isEqualTo(ANSWERER);
            assertThat(n.title()).isEqualTo("某同学 在评论中提到了你");
        });
    }

    @Test
    @DisplayName("@提醒：提到自己不通知")
    void mentioningSelfDoesNotNotify() {
        projector.on(comment("e-self-mention", "我是 @张同学", ASKER));

        assertThat(notifications.all()).isEmpty();
    }

    @Test
    @DisplayName("幂等：同一 eventId 重复投递只产生一条通知")
    void duplicateEventProducesSingleNotification() {
        projector.on(answer("e-answer"));
        projector.on(answer("e-answer"));

        assertThat(notifications.all()).hasSize(1);
    }

    @Test
    @DisplayName("悬赏结算：通知获奖者")
    void bountyAwardedNotifiesWinner() {
        projector.on(new BountyAwardedEvent("e-bounty", NOW, 500L, QUESTION_ID, ASKER, ANSWERER, 100));

        assertThat(notifications.all()).singleElement().satisfies(n -> {
            assertThat(n.recipientId()).isEqualTo(ANSWERER);
            assertThat(n.type()).isEqualTo(NotificationType.BOUNTY_AWARDED);
        });
    }

    @Test
    @DisplayName("徽章：通知获得者，链接指向个人主页")
    void badgeAwardedNotifiesOwner() {
        projector.on(new BadgeAwardedEvent("e-badge", NOW, ANSWERER, "FIRST_ANSWER", "初来乍到"));

        assertThat(notifications.all()).singleElement().satisfies(n -> {
            assertThat(n.type()).isEqualTo(NotificationType.BADGE_AWARDED);
            assertThat(n.title()).isEqualTo("你获得了新徽章：初来乍到");
            assertThat(n.link()).isEqualTo("/users/" + ANSWERER);
        });
    }

    // ---------------- 事件构造 ----------------

    private static AnswerSubmittedEvent answer(String eventId) {
        return new AnswerSubmittedEvent(eventId, NOW, 100L, QUESTION_ID, ANSWERER, ASKER, "跳表怎么实现");
    }

    private static AnswerAcceptedEvent accepted(String eventId, long acceptedById) {
        return new AnswerAcceptedEvent(eventId, NOW, 100L, QUESTION_ID, ANSWERER, ASKER, acceptedById, "跳表怎么实现");
    }

    private static CommentPostedEvent comment(String eventId, String body) {
        return comment(eventId, body, ASKER);
    }

    private static CommentPostedEvent comment(String eventId, String body, long authorId) {
        return new CommentPostedEvent(eventId, NOW, 900L, QUESTION_ID, authorId, body);
    }
}
