package com.campusoverflow.discovery.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.shared.domain.ForbiddenException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link Notification#softDelete(long, Instant)} 的边界测试（#117）。
 *
 * <p>锁住三条规则：只能删自己的、重复删幂等、权限判定在幂等判定之前
 * （已删除的通知对非接收者依然是 403，不能从「没报错」推断出删除状态）。
 */
class NotificationSoftDeleteTest {

    private static final long RECIPIENT = 7L;
    private static final long STRANGER = 8L;
    private static final Instant NOW = Instant.parse("2026-12-11T02:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-11T03:00:00Z");

    private static Notification notification() {
        return Notification.create(RECIPIENT, NotificationType.ANSWER_RECEIVED, "你的问题收到新回答",
                "/questions/1", "evt-1", NOW);
    }

    @Test
    @DisplayName("新建的通知默认未删除")
    void newNotificationIsNotDeleted() {
        Notification n = notification();

        assertThat(n.deleted()).isFalse();
        assertThat(n.deletedAt()).isNull();
    }

    @Test
    @DisplayName("接收者删除后进入软删除状态并记录删除时间")
    void recipientCanSoftDelete() {
        Notification n = notification();

        n.softDelete(RECIPIENT, NOW);

        assertThat(n.deleted()).isTrue();
        assertThat(n.deletedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("非接收者删除抛 DIS-3002，且状态不变")
    void strangerCannotSoftDelete() {
        Notification n = notification();

        assertThatThrownBy(() -> n.softDelete(STRANGER, NOW))
                .isInstanceOfSatisfying(ForbiddenException.class,
                        e -> assertThat(e.code()).isEqualTo("DIS-3002"));

        assertThat(n.deleted()).isFalse();
        assertThat(n.deletedAt()).isNull();
    }

    @Test
    @DisplayName("重复删除幂等，保留首次删除时间")
    void repeatedSoftDeleteIsIdempotent() {
        Notification n = notification();
        n.softDelete(RECIPIENT, NOW);

        n.softDelete(RECIPIENT, LATER);

        assertThat(n.deletedAt()).as("保留首次删除时间，不能被重试覆盖").isEqualTo(NOW);
    }

    @Test
    @DisplayName("已删除之后，非接收者再删依然是 403（权限判定在幂等判定之前）")
    void strangerIsStillRejectedAfterDelete() {
        Notification n = notification();
        n.softDelete(RECIPIENT, NOW);

        assertThatThrownBy(() -> n.softDelete(STRANGER, LATER))
                .isInstanceOf(ForbiddenException.class);
    }
}
