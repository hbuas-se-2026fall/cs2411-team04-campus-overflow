package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubIdentity;
import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubSearchIndex;
import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubSearchPort;
import com.campusoverflow.discovery.domain.search.SearchHit;
import com.campusoverflow.discovery.domain.search.SearchQuery;
import com.campusoverflow.shared.page.PageRequest;
import com.campusoverflow.shared.page.PageResult;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 搜索用例测试：验证编排（批量取作者、空结果短路、分页字段透传、已注销用户兜底），
 * 而不是 SQL 本身——SQL 属于适配器层，用真库集成测试覆盖。
 */
class DiscoveryQueryServiceTest {

    private static final Instant CREATED_AT = Instant.parse("2026-11-20T02:30:00Z");

    private final StubSearchPort search = new StubSearchPort();
    private final StubSearchIndex index = new StubSearchIndex();
    private final StubIdentity identity = new StubIdentity();

    private DiscoveryQueryService service;

    @BeforeEach
    void setUp() {
        service = new DiscoveryQueryService(search, index, identity);
    }

    private static SearchQuery query(int page, int size) {
        return new SearchQuery("红黑树", null, null, null, false, false, new PageRequest(page, size));
    }

    private static SearchHit hit(long questionId, long authorId) {
        return new SearchHit(questionId, "第 " + questionId + " 个问题", "摘要 " + questionId,
                List.of("数据结构"), 100L, authorId, 7, 2, false, false, CREATED_AT);
    }

    @Test
    @DisplayName("翻过界时本页为空但 total 保留端口值，不能压成 0")
    void searchKeepsTotalWhenPageIsBeyondRange() {
        // 端口的两条 SQL 是分开的：COUNT(*) 与当页查询互不影响。
        // 用户手改 URL 到第 10 页（实际只有 6 页）时，本页为空而总数仍是 57。
        search.withHits().withTotal(57);

        PageResult<SearchResultView> result = service.search(query(10, 10));

        assertThat(result.items()).isEmpty();
        assertThat(result.total()).as("total 必须透传，否则前端无法纠正页码").isEqualTo(57);
        assertThat(result.page()).isEqualTo(10);
        assertThat(result.size()).isEqualTo(10);
        assertThat(identity.findUsersCalls).as("没有命中行就不必查 Identity").isEmpty();
    }

    @Test
    @DisplayName("命中行经过 Identity 映射为作者视图，字段逐个对应")
    void searchMapsHitsThroughIdentity() {
        search.withHits(hit(1L, 10L));
        identity.withUser(10L, "小明", Role.STUDENT);

        PageResult<SearchResultView> result = service.search(query(1, 20));

        assertThat(result.items()).hasSize(1);
        SearchResultView view = result.items().get(0);
        assertThat(view.id()).isEqualTo(1L);
        assertThat(view.title()).isEqualTo("第 1 个问题");
        assertThat(view.excerpt()).isEqualTo("摘要 1");
        assertThat(view.tags()).containsExactly("数据结构");
        assertThat(view.courseId()).isEqualTo(100L);
        assertThat(view.score()).isEqualTo(7);
        assertThat(view.answerCount()).isEqualTo(2);
        assertThat(view.accepted()).isFalse();
        assertThat(view.bountyOpen()).isFalse();
        assertThat(view.createdAt()).isEqualTo(CREATED_AT);
        assertThat(view.author().id()).isEqualTo(10L);
        assertThat(view.author().displayName()).isEqualTo("小明");
        assertThat(view.author().role()).isEqualTo("STUDENT");
        assertThat(view.author().verified()).isTrue();
    }

    @Test
    @DisplayName("一页多条命中只批量查一次作者，不做 N+1")
    void searchQueriesAuthorsInOneBatch() {
        search.withHits(hit(1L, 10L), hit(2L, 11L), hit(3L, 10L));
        identity.withUser(10L, "小明", Role.STUDENT).withUser(11L, "小红", Role.TA);

        service.search(query(1, 20));

        assertThat(identity.findUsersCalls).hasSize(1);
        assertThat(identity.findUserCalls).isZero();
        // 作者 id 去重后是 2 个（10 出现两次），顺序按首次出现
        assertThat(identity.findUsersCalls.get(0)).containsExactly(10L, 11L);
    }

    @Test
    @DisplayName("没有命中时不查 Identity，直接返回空页且保留页码")
    void searchReturnsEmptyPageWhenNoHit() {
        search.withHits();

        PageResult<SearchResultView> result = service.search(query(3, 10));

        assertThat(result.items()).isEmpty();
        assertThat(result.total()).isZero();
        assertThat(result.page()).isEqualTo(3);
        assertThat(result.size()).isEqualTo(10);
        assertThat(identity.findUsersCalls).isEmpty();
    }

    @Test
    @DisplayName("作者已不存在时显示「已注销用户」占位，而不是整条结果消失")
    void searchShowsDeletedUserPlaceholder() {
        search.withHits(hit(1L, 99L));

        PageResult<SearchResultView> result = service.search(query(1, 20));

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().get(0).author().id()).isEqualTo(99L);
        assertThat(result.items().get(0).author().displayName()).isEqualTo("已注销用户");
        assertThat(result.items().get(0).author().role()).isEqualTo("STUDENT");
        assertThat(result.items().get(0).author().verified()).isFalse();
    }

    @Test
    @DisplayName("总数来自端口而不是本页条数，翻页时不被改写")
    void searchKeepsTotalFromPort() {
        search.withHits(hit(1L, 10L), hit(2L, 10L)).withTotal(57L);
        identity.withUser(10L, "小明", Role.STUDENT);

        PageResult<SearchResultView> result = service.search(query(2, 2));

        assertThat(result.items()).hasSize(2);
        assertThat(result.total()).isEqualTo(57L);
        assertThat(result.totalPages()).isEqualTo(29L);
        assertThat(result.page()).isEqualTo(2);
        assertThat(result.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("查询条件原样交给端口，用例层不擅自改写关键词或分页")
    void searchPassesQueryThroughUnchanged() {
        search.withHits();
        SearchQuery input = query(4, 15);

        service.search(input);

        assertThat(search.queries).containsExactly(input);
        assertThat(search.queries.get(0).terms()).containsExactly("红黑树");
    }

    @Test
    @DisplayName("读路径不触碰投影写端")
    void searchDoesNotWriteToIndex() {
        search.withHits(hit(1L, 10L));
        identity.withUser(10L, "小明", Role.STUDENT);

        service.search(query(1, 20));

        assertThat(index.unexpectedWrites).isEmpty();
        assertThat(index.tagQueries).isEmpty();
    }
}
