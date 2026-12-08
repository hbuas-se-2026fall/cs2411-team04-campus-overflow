package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationType;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 已读操作的推送行为（评审 P1-1 的回归保护）。
 *
 * <p>改造前顶栏每 30 秒轮询一次未读数，「标记已读」后最多半分钟红点自己会降下去。改成 SSE 后
 * 服务端只在<b>新通知落库</b>时推 {@code +1}，已读不推——结果是红点只能加不能减，刷新页面才归零。
 * 这组用例锁住修复：已读必须推负数增量。
 */
class NotificationServicePushTest {

    private static final Instant NOW = Instant.parse("2026-12-05T04:00:00Z");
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
    @DisplayName("标记单条已读：推 -1")
    void markReadPushesNegativeDelta() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        service.markRead(OWNER, n.id());

        assertThat(push.deltas).containsExactly(new Delta(1L, -1));
    }

    @Test
    @DisplayName("标记单条已读：本来就已读则不再推（否则红点越减越小）")
    void markReadOnAlreadyReadPushesNothing() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));
        service.markRead(OWNER, n.id());
        push.deltas.clear();

        service.markRead(OWNER, n.id());

        assertThat(push.deltas).isEmpty();
    }

    @Test
    @DisplayName("全部已读：推 -受影响条数")
    void markAllReadPushesNegativeAffectedCount() {
        notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED, "一", "/q/1", "e1", NOW));
        notifications.save(Notification.create(1L, NotificationType.ANSWER_ACCEPTED, "二", "/q/2", "e2", NOW));

        assertThat(service.markAllRead(OWNER)).isEqualTo(2);

        assertThat(push.deltas).containsExactly(new Delta(1L, -2));
    }

    @Test
    @DisplayName("全部已读：本来就没有未读则不推（-0 无意义，推负数会让红点变负）")
    void markAllReadWithNothingUnreadPushesNothing() {
        assertThat(service.markAllRead(OWNER)).isZero();

        assertThat(push.deltas).isEmpty();
    }

    @Test
    @DisplayName("全部已读：只影响自己的通知，不碰别人的红点")
    void markAllReadOnlyPushesForSelf() {
        notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED, "一", "/q/1", "e1", NOW));
        notifications.save(Notification.create(2L, NotificationType.MENTIONED, "二", "/q/2", "e2", NOW));

        service.markAllRead(OWNER);

        assertThat(push.deltas).containsExactly(new Delta(1L, -1));
    }

    @Test
    @DisplayName("单参构造等价于不推：既有测试与未启用推送的场景走这条")
    void singleArgConstructorUsesNoopPort() {
        NotificationService silent = new NotificationService(notifications);
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "一", "/q/1", "e1", NOW));

        silent.markRead(OWNER, n.id());
        silent.markAllRead(OWNER);

        // 没有可观察的推送，只断言业务行为没被破坏
        assertThat(notifications.findById(n.id()).orElseThrow().read()).isTrue();
        assertThat(silent.unreadCount(OWNER)).isZero();
    }

    @Test
    @DisplayName("列表与未读数不推送：读操作不该扰动红点")
    void readOnlyOperationsPushNothing() {
        notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED, "一", "/q/1", "e1", NOW));

        service.list(OWNER, new PageRequest(1, 20));
        service.unreadCount(OWNER);

        assertThat(push.deltas).isEmpty();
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
