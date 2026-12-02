package com.campusoverflow.discovery.application;

import com.campusoverflow.discovery.domain.search.RelatedQuestionPolicy;
import com.campusoverflow.discovery.domain.search.SearchHit;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.discovery.domain.search.SearchPort;
import com.campusoverflow.discovery.domain.search.SearchQuery;
import com.campusoverflow.identity.api.IdentityApi;
import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.shared.page.PageResult;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 用例：搜索与筛选、相关问题推荐。 */
@Service
@Transactional(readOnly = true)
public class DiscoveryQueryService {

    /**
     * 相关问题候选的放大倍数：多取一倍交给领域策略排序后截断。
     *
     * <p>为什么不在端口层直接按 {@code limit} 取：端口返回的顺序是「共享标签数降序」这类
     * 数据库能算的粗略序，而 {@link RelatedQuestionPolicy#rank} 还要看 Jaccard 相似度、
     * 得分、是否已采纳。若端口只给 {@code limit} 条，排序阶段就没有可换手的余量——
     * 一个标签高度重合但得分低的问题会把真正该推荐的问题挤出候选集。
     */
    private static final int CANDIDATE_MULTIPLIER = 2;

    private final SearchPort search;
    private final SearchIndex index;
    private final IdentityApi identity;

    public DiscoveryQueryService(SearchPort search, SearchIndex index, IdentityApi identity) {
        this.search = search;
        this.index = index;
        this.identity = identity;
    }

    /**
     * 搜索与筛选问题。
     *
     * <p>作者信息用 {@link IdentityApi#findUsers} 批量取，而不是对每条命中调
     * {@link IdentityApi#findUser}：一页 20 条就是 20 次查询，属于典型的 N+1。
     */
    public PageResult<SearchResultView> search(SearchQuery query) {
        PageResult<SearchHit> hits = search.search(query);
        if (hits.items().isEmpty()) {
            // 本意是「本页没有命中就不必再查 Identity」，但 PageResult.empty 会把 total 一起归零。
            // 端口的 COUNT(*) 与当页查询是两条独立 SQL，「本页为空、总数 57」是合法状态
            // （翻过界、或筛选后行数变少）。total 归零会让前端以为一条都没有，从而不再纠正页码。
            return new PageResult<>(List.of(), hits.total(), hits.page(), hits.size());
        }

        Map<Long, UserSummary> authors = identity.findUsers(authorIds(hits.items()));
        List<SearchResultView> views = hits.items().stream()
                .map(hit -> toView(hit, authors.get(hit.authorId())))
                .toList();
        return new PageResult<>(views, hits.total(), hits.page(), hits.size());
    }

    /**
     * 相关问题推荐：按标签集合的 Jaccard 相似度排序。
     *
     * <p>{@code limit <= 0} 直接返回空列表而不是抛异常——调用方（REST 层的
     * {@code limit} 查询参数）传 0 或负数属于「不要结果」，不是参数错误。
     */
    public List<RelatedQuestionView> related(long questionId, int limit) {
        if (limit <= 0) {
            return List.of();
        }

        List<String> tags = index.findTags(questionId);
        if (tags.isEmpty()) {
            return List.of();
        }

        int ownTagCount = tags.size();
        List<SearchIndex.RelatedCandidate> candidates =
                index.findCandidatesSharingTags(questionId, tags, candidateLimit(limit));
        return RelatedQuestionPolicy.rank(candidates, ownTagCount, limit).stream()
                .map(candidate -> toView(candidate, ownTagCount))
                .toList();
    }

    /**
     * 计算候选查询的放大上限。
     *
     * <p>直接写 {@code limit * 2} 在 {@code limit} 接近 {@link Integer#MAX_VALUE} 时会溢出成负数，
     * 端口层拿到负数 limit 很可能拼出 {@code LIMIT -2} 这样的非法 SQL。这里在乘法前先判边界。
     */
    private static int candidateLimit(int limit) {
        return limit > Integer.MAX_VALUE / CANDIDATE_MULTIPLIER
                ? Integer.MAX_VALUE
                : limit * CANDIDATE_MULTIPLIER;
    }

    /**
     * 提取去重后的作者 id。
     *
     * <p>去重是必要的：同一作者在一页结果里出现多次很常见，重复的 id 会让
     * {@code findUsers} 的 {@code IN (...)} 列表变长，结果 Map 却只会更小。
     * 用 {@link LinkedHashSet} 而不是 {@code HashSet}，是为了让生成的 SQL 参数顺序稳定，
     * 出问题时能对着日志复现。
     */
    private static Set<Long> authorIds(List<SearchHit> hits) {
        Set<Long> ids = new LinkedHashSet<>();
        for (SearchHit hit : hits) {
            ids.add(hit.authorId());
        }
        return ids;
    }

    private static SearchResultView toView(SearchHit hit, UserSummary author) {
        return new SearchResultView(hit.questionId(), hit.title(), hit.snippet(), hit.tags(), hit.courseId(),
                SearchResultView.Author.of(hit.authorId(), author), hit.score(), hit.answerCount(),
                hit.accepted(), hit.bountyOpen(), hit.createdAt());
    }

    private static RelatedQuestionView toView(SearchIndex.RelatedCandidate candidate, int ownTagCount) {
        double similarity = RelatedQuestionPolicy.jaccard(candidate.sharedTags(), candidate.tagCount(), ownTagCount);
        return new RelatedQuestionView(candidate.questionId(), candidate.title(), candidate.answerCount(),
                candidate.accepted(), similarity);
    }
}
