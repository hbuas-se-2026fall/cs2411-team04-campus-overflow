package com.campusoverflow.discovery.application.fake;

import com.campusoverflow.discovery.domain.search.SearchHit;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.discovery.domain.search.SearchPort;
import com.campusoverflow.discovery.domain.search.SearchQuery;
import com.campusoverflow.identity.api.CourseSummary;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 手写测试替身（Test Double）。{@link com.campusoverflow.discovery.application.DiscoveryQueryService}
 * 只依赖 {@link SearchPort}、{@link SearchIndex}、{@link IdentityApi} 三个端口，
 * 因此这些测试不需要 Spring 容器、不需要 MySQL，整个类跑完是毫秒级。
 *
 * <p>刻意不用 Mockito：替身同时承担「喂数据」和「记录调用」两个职责，读测试时
 * 不用在 {@code when(...)} 与 {@code verify(...)} 之间来回跳。
 */
public final class QueryTestFixtures {

    private QueryTestFixtures() {
    }

    /** 搜索端口替身：返回预先排好序的命中，并记录收到的查询条件。 */
    public static class StubSearchPort implements SearchPort {
        private List<SearchHit> hits = List.of();
        private long total;
        public final List<SearchQuery> queries = new ArrayList<>();

        /** 用给定的命中列表构造一页结果，{@code total} 默认等于命中数。 */
        public StubSearchPort withHits(SearchHit... items) {
            this.hits = List.of(items);
            this.total = items.length;
            return this;
        }

        /** 单独设置总数：用于验证「本页 2 条但总共有 57 条」时分页字段不被覆盖。 */
        public StubSearchPort withTotal(long total) {
            this.total = total;
            return this;
        }

        @Override
        public PageResult<SearchHit> search(SearchQuery query) {
            queries.add(query);
            return new PageResult<>(hits, total, query.page().page(), query.page().size());
        }
    }

    /**
     * 搜索投影读端替身。
     *
     * <p>写方法（insert/updateText/...）在本卡的读路径用例里不该被调用，
     * 一律记为 {@link #unexpectedWrites} 而不是直接抛异常——抛异常会掩盖「到底调了几次」这个信息，
     * 记录成列表则能在断言里同时看清「调了没有」和「调了几次」。
     */
    public static class StubSearchIndex implements SearchIndex {
        private final Map<Long, List<String>> tags = new LinkedHashMap<>();
        private List<RelatedCandidate> candidates = List.of();
        public final List<String> unexpectedWrites = new ArrayList<>();
        public final List<Long> tagQueries = new ArrayList<>();
        public final List<Integer> candidateLimits = new ArrayList<>();

        /** 为某个问题登记标签；没有登记过的问题，{@code findTags} 返回空列表。 */
        public StubSearchIndex withTags(long questionId, String... values) {
            tags.put(questionId, List.of(values));
            return this;
        }

        public StubSearchIndex withCandidates(RelatedCandidate... items) {
            this.candidates = List.of(items);
            return this;
        }

        @Override
        public List<String> findTags(long questionId) {
            tagQueries.add(questionId);
            return tags.getOrDefault(questionId, List.of());
        }

        @Override
        public List<RelatedCandidate> findCandidatesSharingTags(long questionId, List<String> sharedTags, int limit) {
            candidateLimits.add(limit);
            return candidates;
        }

        @Override
        public void insert(com.campusoverflow.discovery.domain.search.SearchDocument document) {
            unexpectedWrites.add("insert");
        }

        @Override
        public void updateText(long questionId, String title, String bodyText, List<String> tags, Instant at) {
            unexpectedWrites.add("updateText");
        }

        @Override
        public void adjustAnswerCount(long questionId, int delta, Instant at) {
            unexpectedWrites.add("adjustAnswerCount");
        }

        @Override
        public void adjustScore(long questionId, int delta) {
            unexpectedWrites.add("adjustScore");
        }

        @Override
        public void markAccepted(long questionId, Instant at) {
            unexpectedWrites.add("markAccepted");
        }

        @Override
        public void setBountyOpen(long questionId, boolean open) {
            unexpectedWrites.add("setBountyOpen");
        }

        @Override
        public void markDeleted(long questionId) {
            unexpectedWrites.add("markDeleted");
        }
    }

    /**
     * Identity 开放主机服务替身。
     *
     * <p>{@link #findUsersCalls} 记录每次批量查询收到的 id 集合，用来验证
     * 「一页 N 条只查 1 次」而不是 N 次。
     */
    public static class StubIdentity implements IdentityApi {
        private final Map<Long, UserSummary> users = new HashMap<>();
        public final List<Collection<Long>> findUsersCalls = new ArrayList<>();
        public int findUserCalls;

        public StubIdentity withUser(long id, String name, Role role) {
            users.put(id, new UserSummary(id, name, role, true, "计算机工程学院"));
            return this;
        }

        @Override
        public Optional<UserSummary> findUser(long userId) {
            findUserCalls++;
            return Optional.ofNullable(users.get(userId));
        }

        @Override
        public Map<Long, UserSummary> findUsers(Collection<Long> userIds) {
            findUsersCalls.add(List.copyOf(userIds));
            Map<Long, UserSummary> result = new HashMap<>();
            userIds.forEach(id -> {
                UserSummary user = users.get(id);
                if (user != null) {
                    result.put(id, user);
                }
            });
            return result;
        }

        @Override
        public Optional<UserSummary> findByDisplayName(String displayName) {
            return users.values().stream().filter(u -> u.displayName().equals(displayName)).findFirst();
        }

        @Override
        public Optional<CourseSummary> findCourse(long courseId) {
            return Optional.of(new CourseSummary(courseId, "CS2001", "数据结构", "2026-秋", 100L));
        }

        @Override
        public boolean canManageCourse(long userId, Long courseId) {
            return false;
        }
    }
}
