package com.campusoverflow.discovery.application;

import com.campusoverflow.discovery.domain.search.SearchDocument;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.ContentDeletedEvent;
import com.campusoverflow.qa.api.event.QuestionEditedEvent;
import com.campusoverflow.qa.api.event.QuestionPostedEvent;
import com.campusoverflow.qa.api.event.VoteCastEvent;
import com.campusoverflow.reputation.api.event.BountyAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyClosedEvent;
import com.campusoverflow.reputation.api.event.BountyOpenedEvent;
import com.campusoverflow.shared.event.IntegrationEvent;
import com.campusoverflow.shared.event.ProcessedEventStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 事件投影器：把上游事件折叠为搜索投影（dis_search_doc）。
 * 计数器类更新不是天然幂等的，因此每个事件先经 ProcessedEventStore 去重（与投影更新同一事务）。
 *
 * <p>幂等守卫是本类的第一道防线：同一 {@code eventId} 重复投递时，
 * {@link ProcessedEventStore#markProcessed(String, String)} 返回 {@code false}，处理器直接跳过，
 * 不会让 {@code answer_count}、{@code score} 被重复累加。
 *
 * <p>只有问题维度的投票会影响搜索排序：回答的票不进入投影（排序看的是问题本身的得分）。
 */
@Component
public class SearchIndexProjector {

    static final String CONSUMER = "discovery.search-index";

    /** {@code VoteCastEvent.targetType} / {@code ContentDeletedEvent.targetType} 的取值。 */
    private static final String TARGET_QUESTION = "QUESTION";

    private static final Logger log = LoggerFactory.getLogger(SearchIndexProjector.class);

    private final SearchIndex index;
    private final ProcessedEventStore processed;

    public SearchIndexProjector(SearchIndex index, ProcessedEventStore processed) {
        this.index = index;
        this.processed = processed;
    }

    /** 首次处理返回 true；重复投递返回 false，调用方应直接跳过。 */
    private boolean firstTime(IntegrationEvent e) {
        return processed.markProcessed(e.eventId(), CONSUMER);
    }

    @EventListener
    @Transactional
    public void on(QuestionPostedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.insert(new SearchDocument(e.questionId(), e.courseId(), e.authorId(), e.title(), e.plainText(),
                e.tags(), e.occurredAt()));
    }

    @EventListener
    @Transactional
    public void on(QuestionEditedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.updateText(e.questionId(), e.title(), e.plainText(), e.tags(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(AnswerSubmittedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.adjustAnswerCount(e.questionId(), 1, e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(ContentDeletedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        if (!TARGET_QUESTION.equals(e.targetType())) {
            // 回答被删除时问题仍应被搜到，但回答计数要减 1：
            // 「未回答」筛选（answer_count = 0）与 HOT 排序（answer_count DESC）都依赖它。
            index.adjustAnswerCount(e.questionId(), -1, e.occurredAt());
            return;
        }
        index.markDeleted(e.targetId());
    }

    @EventListener
    @Transactional
    public void on(AnswerAcceptedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.markAccepted(e.questionId(), e.occurredAt());
    }

    @EventListener
    @Transactional
    public void on(VoteCastEvent e) {
        if (!firstTime(e)) {
            return;
        }
        if (!TARGET_QUESTION.equals(e.targetType())) {
            // 回答的票不参与搜索排序，只影响声誉。
            log.debug("跳过回答投票事件的索引变更 event={}", e.eventId());
            return;
        }
        index.adjustScore(e.targetId(), e.newValue() - e.oldValue());
    }

    @EventListener
    @Transactional
    public void on(BountyOpenedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.setBountyOpen(e.questionId(), true);
    }

    @EventListener
    @Transactional
    public void on(BountyAwardedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.setBountyOpen(e.questionId(), false);
    }

    @EventListener
    @Transactional
    public void on(BountyClosedEvent e) {
        if (!firstTime(e)) {
            return;
        }
        index.setBountyOpen(e.questionId(), false);
    }
}
