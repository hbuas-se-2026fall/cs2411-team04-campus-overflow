package com.campusoverflow.identity.application;

import com.campusoverflow.identity.api.event.UserRegisteredEvent;
import com.campusoverflow.identity.domain.PasswordHasher;
import com.campusoverflow.identity.domain.PasswordPolicy;
import com.campusoverflow.identity.domain.User;
import com.campusoverflow.identity.domain.UserRepository;
import com.campusoverflow.shared.audit.AuditTrail;
import com.campusoverflow.shared.domain.ConflictException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.NotFoundException;
import com.campusoverflow.shared.event.EventIds;
import com.campusoverflow.shared.event.IntegrationEventPublisher;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import com.campusoverflow.shared.util.Masking;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：管理员的用户管理（校园身份认证、创建教职工、调整角色）。 */
@Service
public class AdminUserService {

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final IntegrationEventPublisher events;
    private final AuditTrail audit;
    private final SessionRevoker sessions;
    private final Clock clock;

    public AdminUserService(UserRepository users, PasswordHasher hasher, IntegrationEventPublisher events,
                            AuditTrail audit, SessionRevoker sessions, Clock clock) {
        this.users = users;
        this.hasher = hasher;
        this.events = events;
        this.audit = audit;
        this.sessions = sessions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResult<UserView> listByVerification(Actor actor, boolean verified, PageRequest page) {
        requireAdmin(actor);
        return users.findByVerified(verified, page).map(AdminUserService::toView);
    }

    @Transactional
    public void verify(Actor actor, long userId) {
        User user = load(userId);
        user.verify(actor);
        users.save(user);
        audit.record("USER_VERIFIED", actor.userId(), "USER", String.valueOf(userId), null);
    }

    @Transactional
    public long createStaff(Actor actor, CreateStaffCommand cmd) {
        PasswordPolicy.validate(cmd.password());
        User user = User.createStaff(actor, cmd.username(), cmd.displayName(), cmd.email(),
                hasher.hash(cmd.password()), cmd.role(), cmd.college(), clock.instant());
        if (users.existsByUsername(user.username()) || users.existsByDisplayName(user.displayName())
                || users.existsByEmail(user.email())) {
            throw new ConflictException("ID-2001", "工号、昵称或邮箱已被使用");
        }
        User saved = users.save(user);
        events.publish(new UserRegisteredEvent(EventIds.next(), clock.instant(), saved.id(), saved.displayName(),
                saved.role()));
        audit.record("STAFF_CREATED", actor.userId(), "USER", String.valueOf(saved.id()),
                saved.role() + " " + Masking.account(saved.username()));
        return saved.id();
    }

    @Transactional
    public void changeRole(Actor actor, long userId, Role role) {
        User user = load(userId);
        Role old = user.role();
        user.changeRole(actor, role);
        users.save(user);
        audit.record("ROLE_CHANGED", actor.userId(), "USER", String.valueOf(userId), old + " -> " + role);
    }

    /**
     * 禁用违规账号，并立即让其既有会话失效。
     *
     * <p>权限与「不能禁用自己」两条规则由 {@code User.disable} 负责，这里<b>不重复校验</b>，
     * 否则错误码会在领域层与应用层各出现一次，将来改规则容易只改一处。
     *
     * <p>顺序是「先保存、后清会话」，且清会话失败要抛出去让事务回滚。反过来（先清会话再保存）
     * 一旦保存失败，用户明明还在正常状态，却被踢下线了——虽然不危险但很难解释；
     * 而保存成功、清会话静默失败，则用户已被停用却还能拿旧 Cookie 继续操作，正是本卡要堵的漏洞。
     * 会话在 Redis、事务在 MySQL，两者无法真正原子，这里选择「宁可禁用失败，也不留下未清理的会话」。
     *
     * <p><b>注意这里说的「保存」不等于「已写入数据库」</b>：{@code users.save(user)} 最终走
     * {@code EntityManager.merge}，对已托管的实体只登记脏字段，UPDATE 语句要到事务提交时才发出。
     * 也就是说 {@code sessions.revokeAll(...)} 执行时，数据库里的 {@code status} 还是 {@code ACTIVE}。
     * 若此刻之后的提交阶段失败（连接断开、乐观锁冲突、约束冲突等），结果是「会话已清、状态未变」，
     * 与上面刻意避免的那个分支同形。这个窗口无法靠调整语句顺序消除——只要跨两个存储，
     * 就不存在同时提交的手段。要彻底消除需要引入本地消息表或两阶段提交，成本远超本卡范围。
     * 因此本方法的保证是「清会话失败会让状态回滚」，而<b>不是</b>「状态变更与会话清理必然同时生效」。
     */
    @Transactional
    public void disable(Actor actor, long userId) {
        User user = load(userId);
        user.disable(actor);
        users.save(user);
        int revoked = sessions.revokeAll(user.username());
        audit.record("USER_DISABLED", actor.userId(), "USER", String.valueOf(userId),
                revoked > 0 ? "已清理会话 " + revoked + " 个" : null);
    }

    private User load(long userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("ID-4001", "用户不存在"));
    }

    private static void requireAdmin(Actor actor) {
        if (!actor.isAdmin()) {
            throw new ForbiddenException("ID-3001", "仅管理员可执行该操作");
        }
    }

    static UserView toView(User u) {
        return new UserView(u.id(), Masking.account(u.username()), u.displayName(), u.role(), u.verified(),
                u.college(), u.className(), u.createdAt(), u.status());
    }
}
