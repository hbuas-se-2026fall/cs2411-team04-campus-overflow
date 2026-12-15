package com.campusoverflow.discovery.application.fake;

import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.discovery.domain.notification.NotificationRepository;
import com.campusoverflow.identity.api.CourseSummary;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/** 通知相关的应用层测试替身：内存仓储 + 固定身份目录，不启动 Spring。 */
public final class NotificationTestFixtures {

    private NotificationTestFixtures() {
    }

    public static final class InMemoryNotifications implements NotificationRepository {

        private final Map<Long, Notification> rows = new LinkedHashMap<>();
        private final AtomicLong sequence = new AtomicLong();

        @Override
        public boolean exists(String sourceEventId, long recipientId) {
            return rows.values().stream()
                    .anyMatch(n -> n.sourceEventId().equals(sourceEventId) && n.recipientId() == recipientId);
        }

        @Override
        public Notification save(Notification notification) {
            if (notification.id() == null) {
                notification.assignId(sequence.incrementAndGet());
            }
            rows.put(notification.id(), notification);
            return notification;
        }

        @Override
        public Optional<Notification> findById(long id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public PageResult<Notification> findByRecipient(long recipientId, PageRequest page) {
            List<Notification> mine = rows.values().stream()
                    .filter(n -> n.recipientId() == recipientId && !n.deleted())
                    .toList();
            List<Notification> pageItems = mine.stream()
                    .skip(page.offset())
                    .limit(page.size())
                    .toList();
            return new PageResult<>(pageItems, mine.size(), page.page(), page.size());
        }

        @Override
        public long countUnread(long recipientId) {
            return rows.values().stream()
                    .filter(n -> n.recipientId() == recipientId && !n.read() && !n.deleted())
                    .count();
        }

        @Override
        public int markAllRead(long recipientId) {
            int updated = 0;
            for (Notification n : rows.values()) {
                if (n.recipientId() == recipientId && !n.read() && !n.deleted()) {
                    n.markRead(recipientId);
                    updated++;
                }
            }
            return updated;
        }

        public List<Notification> all() {
            return new ArrayList<>(rows.values());
        }
    }

    /** 只实现通知用得到的三个方法；课程相关返回空/拒绝。 */
    public static final class StubIdentity implements IdentityApi {

        private final Map<Long, UserSummary> users = new LinkedHashMap<>();

        public StubIdentity withUser(long id, String displayName) {
            users.put(id, new UserSummary(id, displayName, com.campusoverflow.shared.security.Role.STUDENT, false, null));
            return this;
        }

        @Override
        public Optional<UserSummary> findUser(long userId) {
            return Optional.ofNullable(users.get(userId));
        }

        @Override
        public Map<Long, UserSummary> findUsers(Collection<Long> userIds) {
            Map<Long, UserSummary> found = new LinkedHashMap<>();
            for (Long id : userIds) {
                if (users.containsKey(id)) {
                    found.put(id, users.get(id));
                }
            }
            return found;
        }

        @Override
        public Optional<UserSummary> findByDisplayName(String displayName) {
            return users.values().stream().filter(u -> u.displayName().equals(displayName)).findFirst();
        }

        @Override
        public Optional<CourseSummary> findCourse(long courseId) {
            return Optional.empty();
        }

        @Override
        public boolean canManageCourse(long userId, Long courseId) {
            return false;
        }
    }
}
