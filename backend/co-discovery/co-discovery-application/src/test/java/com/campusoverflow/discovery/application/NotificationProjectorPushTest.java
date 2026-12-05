package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.StubIdentity;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.reputation.api.event.BadgeAwardedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 投影器 → 推送端口 的接线测试。
 *
 * <p><b>为什么单独测这件事：</b>{@link NotificationProjectorTest} 与
 * {@link ProjectorIdempotencyTest} 用的是二参构造（不传推送端口），它们验证的是「事件 → 通知」，
 * 覆盖不到「通知落库后有没有真的推一条」。SSE 的整条链路（投影器 → 端口 → SseEmitter → 浏览器）
 * 里，这一段断了前端红点就永远不动，而所有其它测试仍然全绿。所以这里补一组专门盯接线的用例。
 *
 * <p><b>为什么推送要在「落库之后」而不是「判重之前」：</b>判重命中说明这条通知之前已经落过库、
 * 也推送过，再推一次会让前端把同一条通知数两遍。用例
 * {@link #duplicateEventDoesNotPushAgain} 钉的就是这个契约。
 */
class NotificationProjectorPushTest {

    private static final Instant NOW = Instant.parse("2026-12-05T02:00:00Z");
    private static final long ANSWER_ID = 100L;
    private static final long QUESTION_ID = 10L;
    private static final long ASKER = 1L;
    private static final long ANSWERER = 2L;
    private static final String TITLE = "跳表怎么实现";

    private InMemoryNotifications notifications;
    private StubIdentity identity;
    private RecordingPush push;
    private NotificationProjector projector;

    @BeforeEach
    void setUp() {
        notifications = new InMemoryNotifications();
        identity = new StubIdentity()
                .withUser(ASKER, "张同学")
                .withUser(ANSWERER, "李同学");
        push = new RecordingPush();
        projector = new NotificationProjector(notifications, identity, push);
    }

    @Test
    @DisplayName("回答：通知落库后给问题作者推一条增量")
    void answerPushesDeltaToQuestionAuthor() {
        projector.on(answerEvent("e-answer"));

        assertThat(notifications.all()).hasSize(1);
        assertThat(push.deltas).containsExactly(new Delta(ASKER, 1));
    }

    @Test
    @DisplayName("自答：不落库也不推送")
    void selfAnswerPushesNothing() {
        projector.on(new AnswerSubmittedEvent("e-self", NOW, ANSWER_ID, QUESTION_ID, ASKER, ASKER, TITLE));

        assertThat(notifications.all()).isEmpty();
        assertThat(push.deltas).isEmpty();
    }

    @Test
    @DisplayName("重复事件：判重命中时不再推第二条，否则前端会数两遍")
    void duplicateEventDoesNotPushAgain() {
        AnswerSubmittedEvent event = answerEvent("e-dup");

        projector.on(event);
        projector.on(event);

        assertThat(notifications.all()).hasSize(1);
        assertThat(push.deltas).containsExactly(new Delta(ASKER, 1));
    }

    @Test
    @DisplayName("徽章：推给徽章获得者")
    void badgePushesToOwner() {
        projector.on(new BadgeAwardedEvent("e-badge", NOW, ANSWERER, "FIRST_ANSWER", "初来乍到"));

        assertThat(push.deltas).containsExactly(new Delta(ANSWERER, 1));
    }

    @Test
    @DisplayName("二参构造：不传推送端口时不抛异常（测试与未启用推送的装配）")
    void twoArgConstructorUsesNoopPort() {
        NotificationProjector withoutPush = new NotificationProjector(notifications, identity);

        withoutPush.on(answerEvent("e-noop"));

        assertThat(notifications.all()).hasSize(1);
    }

    private static AnswerSubmittedEvent answerEvent(String eventId) {
        return new AnswerSubmittedEvent(eventId, NOW, ANSWER_ID, QUESTION_ID, ANSWERER, ASKER, TITLE);
    }

    /** 记录推送调用的替身。 */
    static final class RecordingPush implements NotificationPushPort {
        final List<Delta> deltas = new ArrayList<>();

        @Override
        public void pushUnreadDelta(long recipientId, int delta) {
            deltas.add(new Delta(recipientId, delta));
        }
    }

    record Delta(long recipientId, int delta) {
    }
}
