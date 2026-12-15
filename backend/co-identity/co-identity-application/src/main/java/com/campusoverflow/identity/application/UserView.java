package com.campusoverflow.identity.application;

import com.campusoverflow.identity.domain.UserStatus;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;

/**
 * 管理员视图：学号/工号已脱敏。
 *
 * <p>{@code status} 排在末尾：record 按位置解构，插在中间会让所有按位置传参的调用点错位。
 * 它由 {@link AdminUserService#toView} 从 {@code User.status()} 透传，用于让管理页在刷新后
 * 依然能显示「已禁用」——否则禁用成功只能靠前端本地标灰，刷新即丢。
 */
public record UserView(long id, String maskedUsername, String displayName, Role role, boolean verified,
                       String college, String className, Instant createdAt, UserStatus status) {
}
