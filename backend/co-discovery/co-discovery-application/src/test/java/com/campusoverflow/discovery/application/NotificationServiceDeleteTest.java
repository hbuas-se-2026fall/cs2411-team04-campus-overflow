package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationType;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 通知删除用例的测试（#117）：权限、列表过滤、未读数、推送增量。
 *
 * <p>推送是 SSE 顶栏红点的唯一数据来源，删除未读通知必须推 {@code -1} 且只能推一次，
 * 否则红点会越减越小；删除已读通知则不能推。
 */
class NotificationServiceDeleteTest {

    private static final Instant NOW = Instant.parse("2026-12-11T02:00:00Z");
    private static final Actor OWNER = new Actor(1L, "张同学", Role.STUDENT);
    private static final Actor OTHER = new Actor(2L, "李同学", Role.STUDENT);

    private InMemoryNotifications notifications;
    private RecordingPush push;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        notifications = new InMemoryNotifications();
        push = new RecordingPush();
        service = new NotificationService(notifications, push);
    }

    @Test
    @DisplayName("接收者删除后，列表查不到且未读数归零")
    void ownerCanDeleteAndListNoLongerShowsIt() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        service.delete(OWNER, n.id());

        assertThat(notifications.findById(n.id()).orElseThrow().deleted()).isTrue();
        assertThat(service.list(OWNER, new PageRequest(1, 20)).items()).isEmpty();
        assertThat(service.unreadCount(OWNER)).isZero();
    }

    @Test
    @DisplayName("非接收者删除抛 DIS-3002，通知仍在列表中")
    void strangerCannotDeleteOthersNotification() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        assertThatThrownBy(() -> service.delete(OTHER, n.id()))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.code()).isEqualTo("DIS-3002"));

        assertThat(service.list(OWNER, new PageRequest(1, 20)).total()).isEqualTo(1);
        assertThat(notifications.findById(n.id()).orElseThrow().deleted()).isFalse();
    }

    @Test
    @DisplayName("删除不存在的通知抛 DIS-4001")
    void deleteThrowsWhenNotificationMissing() {
        assertThatThrownBy(() -> service.delete(OWNER, 999L))
                .isInstanceOfSatisfying(NotFoundException.class,
                        e -> assertThat(e.code()).isEqualTo("DIS-4001"));
    }

    @Test
    @DisplayName("删除未读通知推 -1，重复删除不再推（否则红点越减越小）")
    void deleteUnreadPushesMinusOneOnlyOnce() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        service.delete(OWNER, n.id());
        service.delete(OWNER, n.id());

        assertThat(push.deltas).containsExactly(new Delta(1L, -1));
    }

    @Test
    @DisplayName("删除已读通知不推：未读数为 0 时再减会把红点变负")
    void deleteReadPushesNothing() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));
        service.markRead(OWNER, n.id());
        push.deltas.clear();

        service.delete(OWNER, n.id());

        assertThat(push.deltas).isEmpty();
    }

    @Test
    @DisplayName("删除之后再次标记已读，不再推 -1（已删除通知不计入未读数）")
    void markReadAfterDeletePushesNothing() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));
        service.delete(OWNER, n.id());
        push.deltas.clear();

        service.markRead(OWNER, n.id());

        assertThat(push.deltas).isEmpty();
        assertThat(service.unreadCount(OWNER)).isZero();
    }

    @Test
    @DisplayName("删除时间取自注入的 Clock，与全项目（CommentService/AnswerCommandService）一致")
    void deleteTimestampComesFromInjectedClock() {
        Instant fixed = Instant.parse("2026-01-01T00:00:00Z");
        Clock clock = Clock.fixed(fixed, ZoneOffset.UTC);
        NotificationService svc = new NotificationService(notifications, push, clock);
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        svc.delete(OWNER, n.id());

        assertThat(notifications.findById(n.id()).orElseThrow().deletedAt()).isEqualTo(fixed);
    }

    /** 记录所有推送，供断言。 */
    private static final class RecordingPush implements NotificationPushPort {
        private final List<Delta> deltas = new ArrayList<>();

        @Override
        public void pushUnreadDelta(long recipientId, int delta) {
            deltas.add(new Delta(recipientId, delta));
        }
    }

    private record Delta(long recipientId, int delta) {
    }
}
