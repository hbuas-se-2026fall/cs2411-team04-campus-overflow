package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationType;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 通知用例服务的应用层测试：只依赖仓储端口，不启动 Spring。 */
class NotificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-29T04:00:00Z");
    private static final Actor OWNER = new Actor(1L, "张同学", Role.STUDENT);
    private static final Actor OTHER = new Actor(2L, "李同学", Role.STUDENT);

    private InMemoryNotifications notifications;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        notifications = new InMemoryNotifications();
        service = new NotificationService(notifications);
    }

    @Test
    @DisplayName("列表：只返回自己的通知并映射为视图")
    void listMapsOwnNotifications() {
        Notification mine = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));
        notifications.save(Notification.create(2L, NotificationType.BADGE_AWARDED,
                "你获得了新徽章：初来乍到", "/users/2", "e2", NOW));

        PageResult<NotificationView> page = service.list(OWNER, new PageRequest(1, 20));

        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items()).singleElement().satisfies(v -> {
            assertThat(v.id()).isEqualTo(mine.id());
            assertThat(v.type()).isEqualTo("ANSWER_RECEIVED");
            assertThat(v.title()).isEqualTo("你的问题有了新回答");
            assertThat(v.link()).isEqualTo("/questions/10");
            assertThat(v.read()).isFalse();
            assertThat(v.createdAt()).isEqualTo(NOW);
        });
    }

    @Test
    @DisplayName("未读数：只统计未读")
    void unreadCountReflectsUnreadOnly() {
        notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED, "一", "/q/1", "e1", NOW));
        notifications.save(Notification.create(1L, NotificationType.ANSWER_ACCEPTED, "二", "/q/2", "e2", NOW));
        Notification read = notifications.save(Notification.create(1L, NotificationType.MENTIONED, "三", "/q/3",
                "e3", NOW));
        read.markRead(1L);

        assertThat(service.unreadCount(OWNER)).isEqualTo(2);
    }

    @Test
    @DisplayName("标记已读：非接收者抛 DIS-3001")
    void markReadRejectsNonRecipient() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        assertThatThrownBy(() -> service.markRead(OTHER, n.id()))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.code()).isEqualTo("DIS-3001"));
    }

    @Test
    @DisplayName("标记已读：通知不存在抛 DIS-4001")
    void markReadThrowsWhenMissing() {
        assertThatThrownBy(() -> service.markRead(OWNER, 999L))
                .isInstanceOfSatisfying(NotFoundException.class,
                        e -> assertThat(e.code()).isEqualTo("DIS-4001"));
    }

    @Test
    @DisplayName("标记已读：本人操作成功且重复调用幂等")
    void markReadIsIdempotentForOwner() {
        Notification n = notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED,
                "你的问题有了新回答", "/questions/10", "e1", NOW));

        service.markRead(OWNER, n.id());
        service.markRead(OWNER, n.id());

        assertThat(notifications.findById(n.id()).orElseThrow().read()).isTrue();
        assertThat(service.unreadCount(OWNER)).isZero();
    }

    @Test
    @DisplayName("全部已读：返回受影响条数")
    void markAllReadReturnsAffectedCount() {
        notifications.save(Notification.create(1L, NotificationType.ANSWER_RECEIVED, "一", "/q/1", "e1", NOW));
        notifications.save(Notification.create(1L, NotificationType.ANSWER_ACCEPTED, "二", "/q/2", "e2", NOW));
        notifications.save(Notification.create(2L, NotificationType.MENTIONED, "三", "/q/3", "e3", NOW));

        assertThat(service.markAllRead(OWNER)).isEqualTo(2);
        assertThat(service.unreadCount(OWNER)).isZero();
        assertThat(service.unreadCount(OTHER)).isEqualTo(1);
    }
}
