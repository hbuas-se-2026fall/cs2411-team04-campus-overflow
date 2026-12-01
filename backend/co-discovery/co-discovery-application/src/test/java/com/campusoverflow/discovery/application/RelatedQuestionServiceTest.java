package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubIdentity;
import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubSearchIndex;
import com.campusoverflow.discovery.application.fake.QueryTestFixtures.StubSearchPort;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 相关问题用例测试：验证编排（标签为空短路、候选放大倍数、相似度计算、limit 截断），
 * 排序规则本身属于领域策略，另有 {@code RelatedQuestionPolicyTest} 覆盖。
 */
class RelatedQuestionServiceTest {

    private static final long QUESTION_ID = 10L;

    private final StubSearchPort search = new StubSearchPort();
    private final StubSearchIndex index = new StubSearchIndex();
    private final StubIdentity identity = new StubIdentity();

    private DiscoveryQueryService service;

    @BeforeEach
    void setUp() {
        service = new DiscoveryQueryService(search, index, identity);
    }

    private static SearchIndex.RelatedCandidate candidate(long id, int sharedTags, int tagCount, int score,
                                                         boolean accepted) {
        return new SearchIndex.RelatedCandidate(id, "候选 " + id, sharedTags, tagCount, score, 3, accepted);
    }

    @Test
    @DisplayName("候选按 Jaccard 相似度降序返回，并带上算好的 similarity")
    void relatedRanksByJaccardSimilarity() {
        // 当前问题 3 个标签：ownTagCount = 3
        index.withTags(QUESTION_ID, "数据结构", "红黑树", "树");
        index.withCandidates(
                candidate(1L, 1, 5, 100, true),   // J = 1/(5+3-1) = 1/7
                candidate(2L, 3, 3, 0, false),    // J = 3/(3+3-3) = 1.0
                candidate(3L, 2, 4, 50, false));  // J = 2/(4+3-2) = 2/5

        List<RelatedQuestionView> result = service.related(QUESTION_ID, 5);

        assertThat(result).extracting(RelatedQuestionView::id).containsExactly(2L, 3L, 1L);
        assertThat(result.get(0).similarity()).isCloseTo(1.0, within(1e-9));
        assertThat(result.get(1).similarity()).isCloseTo(2.0 / 5.0, within(1e-9));
        assertThat(result.get(2).similarity()).isCloseTo(1.0 / 7.0, within(1e-9));
    }

    @Test
    @DisplayName("相似度相同时按得分降序、再按已采纳优先")
    void relatedBreaksTiesByScoreThenAccepted() {
        index.withTags(QUESTION_ID, "数据结构", "红黑树");
        index.withCandidates(
                candidate(1L, 1, 3, 5, false),    // J = 1/(3+2-1) = 1/4
                candidate(2L, 1, 3, 99, false),   // J 相同，得分更高
                candidate(3L, 1, 3, 99, true));   // 得分相同，已采纳优先

        List<RelatedQuestionView> result = service.related(QUESTION_ID, 5);

        assertThat(result).extracting(RelatedQuestionView::id).containsExactly(3L, 2L, 1L);
    }

    @Test
    @DisplayName("limit 截断发生在排序之后，取的是最相关的几条")
    void relatedTruncatesAfterRanking() {
        index.withTags(QUESTION_ID, "数据结构", "红黑树", "树");
        index.withCandidates(
                candidate(1L, 1, 6, 0, false),   // J = 1/(6+3-1) = 1/8，最不相关
                candidate(2L, 2, 4, 0, false),   // J = 2/(4+3-2) = 2/5
                candidate(3L, 3, 3, 0, false));  // J = 1.0，最相关

        List<RelatedQuestionView> result = service.related(QUESTION_ID, 2);

        assertThat(result).extracting(RelatedQuestionView::id).containsExactly(3L, 2L);
    }

    @Test
    @DisplayName("limit 小于等于 0 时返回空列表且不查端口")
    void relatedRespectsNonPositiveLimit() {
        index.withTags(QUESTION_ID, "数据结构");

        assertThat(service.related(QUESTION_ID, 0)).isEmpty();
        assertThat(service.related(QUESTION_ID, -3)).isEmpty();
        assertThat(index.tagQueries).isEmpty();
        assertThat(index.candidateLimits).isEmpty();
    }

    @Test
    @DisplayName("问题不存在或没有标签时返回空列表，不继续查候选")
    void relatedReturnsEmptyForUnknownQuestion() {
        // 没有 withTags 登记 → findTags 返回空
        List<RelatedQuestionView> result = service.related(QUESTION_ID, 5);

        assertThat(result).isEmpty();
        assertThat(index.tagQueries).containsExactly(QUESTION_ID);
        assertThat(index.candidateLimits).isEmpty();
    }

    @Test
    @DisplayName("端口只返回空候选时结果为空，不抛异常")
    void relatedReturnsEmptyWhenNoCandidate() {
        index.withTags(QUESTION_ID, "数据结构");
        index.withCandidates();

        assertThat(service.related(QUESTION_ID, 5)).isEmpty();
    }

    @Test
    @DisplayName("候选查询的 limit 是请求值的 2 倍，给领域排序留换手余量")
    void relatedAsksForTwiceTheLimit() {
        index.withTags(QUESTION_ID, "数据结构");
        index.withCandidates(candidate(1L, 1, 2, 0, false));

        service.related(QUESTION_ID, 5);

        assertThat(index.candidateLimits).containsExactly(10);
    }

    @Test
    @DisplayName("放大倍数在 int 边界上不溢出成负数")
    void relatedDoesNotOverflowCandidateLimit() {
        index.withTags(QUESTION_ID, "数据结构");
        index.withCandidates();

        service.related(QUESTION_ID, Integer.MAX_VALUE);

        // 溢出的话这里会是一个负数，端口层拼出 LIMIT -2 这类非法 SQL
        assertThat(index.candidateLimits).containsExactly(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("候选视图字段逐个对应，标题与回答数来自投影行")
    void relatedMapsCandidateFields() {
        index.withTags(QUESTION_ID, "数据结构", "红黑树");
        index.withCandidates(new SearchIndex.RelatedCandidate(7L, "红黑树的旋转", 2, 2, 0, 4, true));

        List<RelatedQuestionView> result = service.related(QUESTION_ID, 1);

        assertThat(result).hasSize(1);
        RelatedQuestionView view = result.get(0);
        assertThat(view.id()).isEqualTo(7L);
        assertThat(view.title()).isEqualTo("红黑树的旋转");
        assertThat(view.answerCount()).isEqualTo(4);
        assertThat(view.accepted()).isTrue();
        assertThat(view.similarity()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    @DisplayName("读路径不查 Identity，也不触碰投影写端")
    void relatedDoesNotTouchIdentityOrIndexWrites() {
        index.withTags(QUESTION_ID, "数据结构");
        index.withCandidates(candidate(1L, 1, 2, 0, false));

        service.related(QUESTION_ID, 3);

        assertThat(identity.findUsersCalls).isEmpty();
        assertThat(identity.findUserCalls).isZero();
        assertThat(index.unexpectedWrites).isEmpty();
    }
}
