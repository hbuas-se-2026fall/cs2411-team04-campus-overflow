package com.campusoverflow.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.campusoverflow.identity.domain.PasswordHasher;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.identity.domain.UserStatus;
import com.campusoverflow.shared.audit.AuditTrail;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code AdminUserService.listByVerification} 的用例测试（T5-06）。
 *
 * <p>这个测试存在的唯一理由：管理页要显示「已禁用」标记，而这个标记的数据源是
 * {@code UserView.status}。若 {@code toView} 漏传 {@code u.status()}，编译不会报错
 * （record 的最后一个字段有默认构造路径），但管理页会把已禁用账号显示成「正常」——
 * 一个安静的错误。这里用一条断言把它钉住。
 *
 * <p>全部依赖手写 Fake，不引入 Mockito（与项目其余测试一致）。
 */
class AdminUserListViewTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final Actor admin = new Actor(1, "admin01", Role.ADMIN);
    private final Actor student = new Actor(2, "alice", Role.STUDENT);

    private InMemoryUsers users;
    private AdminUserService service;

    @BeforeEach
    void setUp() {
        users = new InMemoryUsers();
        PasswordHasher hasher = new PasswordHasher() {
            @Override
            public String hash(String raw) {
                return "hash";
            }

            @Override
            public boolean matches(String raw, String hash) {
                return false;
            }
        };
        service = new AdminUserService(users, hasher, event -> { }, (action, actorId, targetType, targetId, detail) -> { },
                username -> 0, CLOCK);
    }

    /** 待认证学生：`verified=false`，`status=ACTIVE`。 */
    private User pendingStudent(long id, String username) {
        User u = User.register(username, "小明" + id, username + "@campus.edu", "hash", "计算机工程学院",
                "计科2301", NOW);
        u.assignId(id);
        users.store.put(id, u);
        return u;
    }

    /** 已认证的教师，可选地先被禁用。 */
    private User verifiedTeacher(long id, String username, boolean disabled) {
        User u = User.reconstitute(id, username, "王老师" + id, username + "@campus.edu", "hash",
                Role.TEACHER, UserStatus.ACTIVE, true, null, null, NOW, 0);
        if (disabled) {
            // 直接构造已禁用状态：`disable` 拒绝禁用自己，这里用 reconstitute 更直接。
            u = User.reconstitute(id, username, "王老师" + id, username + "@campus.edu", "hash",
                    Role.TEACHER, UserStatus.DISABLED, true, null, null, NOW, 0);
        }
        users.store.put(id, u);
        return u;
    }

    @Test
    void listCarriesStatusOfEachUser() {
        pendingStudent(10, "2023001217");
        verifiedTeacher(11, "T2001", true);

        PageResult<UserView> page = service.listByVerification(admin, false, new PageRequest(1, 20));

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).status()).isEqualTo(UserStatus.ACTIVE);

        PageResult<UserView> verified = service.listByVerification(admin, true, new PageRequest(1, 20));

        assertThat(verified.items()).hasSize(1);
        assertThat(verified.items().get(0).status()).isEqualTo(UserStatus.DISABLED);
    }

    /**
     * 验收第 5 条的字面要求：刷新页面后「已禁用」标记依然在。
     *
     * <p>刷新时前端重新调 `GET /v1/admin/users?verified=true`，所以断言点就是
     * 「列表接口本身返回 DISABLED」——不是前端记住了什么。
     */
    @Test
    void disabledUserIsStillListedWithDisabledStatus() {
        User teacher = verifiedTeacher(11, "T2001", false);
        teacher.disable(new Actor(99, "admin02", Role.ADMIN));
        users.store.put(11L, teacher);

        PageResult<UserView> page = service.listByVerification(admin, true, new PageRequest(1, 20));

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).status()).isEqualTo(UserStatus.DISABLED);
        assertThat(page.items().get(0).displayName()).isEqualTo("王老师11");
    }

    /** 禁用不改变认证状态，所以已禁用用户仍留在「已认证」tab 里，不会因为被禁而消失。 */
    @Test
    void disabledUserStaysInVerifiedTab() {
        User teacher = verifiedTeacher(11, "T2001", false);
        teacher.disable(new Actor(99, "admin02", Role.ADMIN));

        assertThat(teacher.verified()).isTrue();
        assertThat(teacher.canLogin()).isFalse();
    }

    @Test
    void nonAdminCannotList() {
        pendingStudent(10, "2023001217");

        assertThatThrownBy(() -> service.listByVerification(student, false, new PageRequest(1, 20)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void maskedUsernameIsNeverPlaintext() {
        pendingStudent(10, "2023001217");

        UserView view = service.listByVerification(admin, false, new PageRequest(1, 20)).items().get(0);

        assertThat(view.maskedUsername()).isEqualTo("2023****17");
        assertThat(view.maskedUsername()).doesNotContain("2023001217");
    }

    // ---------------------------------------------------------------- 手写 Fake

    private static final class InMemoryUsers implements UserRepository {
        final Map<Long, User> store = new LinkedHashMap<>();

        @Override
        public Optional<User> findById(long id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public Optional<User> findByUsername(String username) {
            return store.values().stream().filter(u -> u.username().equals(username)).findFirst();
        }

        @Override
        public Optional<User> findByDisplayName(String displayName) {
            return store.values().stream().filter(u -> u.displayName().equals(displayName)).findFirst();
        }

        @Override
        public boolean existsByUsername(String username) {
            return findByUsername(username).isPresent();
        }

        @Override
        public boolean existsByDisplayName(String displayName) {
            return findByDisplayName(displayName).isPresent();
        }

        @Override
        public boolean existsByEmail(String email) {
            return store.values().stream().anyMatch(u -> u.email().equals(email));
        }

        @Override
        public List<User> findAllById(Collection<Long> ids) {
            return ids.stream().map(store::get).filter(java.util.Objects::nonNull).toList();
        }

        @Override
        public PageResult<User> findByVerified(boolean verified, PageRequest page) {
            List<User> hits = new ArrayList<>(store.values().stream().filter(u -> u.verified() == verified).toList());
            return new PageResult<>(hits, hits.size(), page.page(), page.size());
        }

        @Override
        public User save(User user) {
            store.put(user.id(), user);
            return user;
        }
    }
}
