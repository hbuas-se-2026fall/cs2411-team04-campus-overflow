package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.DiscoveryTestFixtures.InMemoryProcessed;
import com.campusoverflow.discovery.application.fake.DiscoveryTestFixtures.RecordingIndex;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.ContentDeletedEvent;
import com.campusoverflow.qa.api.event.QuestionEditedEvent;
import com.campusoverflow.qa.api.event.QuestionPostedEvent;
import com.campusoverflow.qa.api.event.VoteCastEvent;
import com.campusoverflow.reputation.api.event.BountyAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyClosedEvent;
import com.campusoverflow.reputation.api.event.BountyOpenedEvent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 搜索投影器的应用层测试：手写替身、不启动 Spring。
 * 重点验证「事件 → 投影写端调用」的映射关系，以及同一 eventId 重复投递时不重复写入。
 */
class SearchIndexProjectorTest {

    private static final Instant NOW = Instant.parse("2026-11-29T02:00:00Z");
    private static final long QUESTION_ID = 10L;
    private static final long ANSWER_ID = 100L;
    private static final long ASKER = 1L;
    private static final long ANSWERER = 2L;

    private RecordingIndex index;
    private SearchIndexProjector projector;

    @BeforeEach
    void setUp() {
        index = new RecordingIndex();
        projector = new SearchIndexProjector(index, new InMemoryProcessed());
    }

    @Test
    @DisplayName("提问：插入一篇包含标题、正文、标签的搜索文档")
    void questionPostedInsertsDocument() {
        projector.on(posted("e-post"));

        assertThat(index.inserts).singleElement().satisfies(doc -> {
            assertThat(doc.questionId()).isEqualTo(QUESTION_ID);
            assertThat(doc.authorId()).isEqualTo(ASKER);
            assertThat(doc.courseId()).isEqualTo(7L);
            assertThat(doc.title()).isEqualTo("跳表数据结构怎么实现");
            assertThat(doc.bodyText()).isEqualTo("跳表是一种随机化的数据结构");
            assertThat(doc.tags()).containsExactly("数据结构", "算法");
            assertThat(doc.createdAt()).isEqualTo(NOW);
        });
    }

    @Test
    @DisplayName("编辑：更新标题、正文与标签")
    void questionEditedUpdatesText() {
        projector.on(edited("e-edit"));

        assertThat(index.textUpdates).singleElement().satisfies(u -> {
            assertThat(u.questionId()).isEqualTo(QUESTION_ID);
            assertThat(u.title()).isEqualTo("跳表与红黑树怎么选");
            assertThat(u.bodyText()).isEqualTo("两种有序结构各有什么取舍");
            assertThat(u.tags()).containsExactly("数据结构");
            assertThat(u.at()).isEqualTo(NOW);
        });
    }

    @Test
    @DisplayName("回答：问题的回答数 +1")
    void answerSubmittedIncrementsCount() {
        projector.on(answer("e-answer"));

        assertThat(index.countAdjusts).singleElement().satisfies(a -> {
            assertThat(a.questionId()).isEqualTo(QUESTION_ID);
            assertThat(a.delta()).isEqualTo(1);
            assertThat(a.at()).isEqualTo(NOW);
        });
    }

    @Test
    @DisplayName("采纳：问题被标记为已采纳")
    void acceptedMarksDocument() {
        projector.on(accepted("e-accept"));

        assertThat(index.acceptedMarks).singleElement().satisfies(m -> {
            assertThat(m.questionId()).isEqualTo(QUESTION_ID);
            assertThat(m.at()).isEqualTo(NOW);
        });
    }

    @Test
    @DisplayName("删除问题：投影被标记为已删除")
    void deletedQuestionIsMarkedDeleted() {
        projector.on(deleted("e-delete", "QUESTION"));

        assertThat(index.deleted).containsExactly(QUESTION_ID);
    }

    @Test
    @DisplayName("删除回答：不把问题标记为已删除")
    void deletedAnswerDoesNotDeleteQuestion() {
        projector.on(deleted("e-delete-answer", "ANSWER"));

        assertThat(index.deleted).isEmpty();
    }

    @Test
    @DisplayName("删除回答：问题的回答数 -1，问题本身仍可被搜到")
    void deletedAnswerDecrementsAnswerCount() {
        projector.on(answer("e-answer"));
        projector.on(deleted("e-delete-answer", "ANSWER"));

        assertThat(index.countAdjusts).extracting(a -> a.delta()).containsExactly(1, -1);
        assertThat(index.countAdjusts).allSatisfy(a -> assertThat(a.questionId()).isEqualTo(QUESTION_ID));
        assertThat(index.deleted).isEmpty();
    }

    @Test
    @DisplayName("幂等：同一 eventId 投递两次只写一次投影")
    void duplicateEventIsIgnored() {
        projector.on(posted("e-post"));
        projector.on(posted("e-post"));
        projector.on(answer("e-answer"));
        projector.on(answer("e-answer"));

        assertThat(index.inserts).hasSize(1);
        assertThat(index.countAdjusts).hasSize(1);
    }

    @Test
    @DisplayName("问题投票：按 newValue - oldValue 调整得分")
    void questionVoteAdjustsScoreByDelta() {
        projector.on(vote("e-vote-1", "QUESTION", 0, 1));
        projector.on(vote("e-vote-2", "QUESTION", 1, -1));

        assertThat(index.scoreAdjusts).extracting(a -> a.delta()).containsExactly(1, -2);
        assertThat(index.scoreAdjusts).allSatisfy(a -> assertThat(a.questionId()).isEqualTo(QUESTION_ID));
    }

    @Test
    @DisplayName("回答投票：不影响搜索得分")
    void answerVoteDoesNotTouchScore() {
        projector.on(vote("e-vote-answer", "ANSWER", 0, 1));

        assertThat(index.scoreAdjusts).isEmpty();
    }

    @Test
    @DisplayName("悬赏：开启置 true，结算置 false")
    void bountyLifecycleTogglesFlag() {
        projector.on(bountyOpened("e-bounty-open"));
        projector.on(bountyAwarded("e-bounty-awarded"));

        assertThat(index.bountyFlags).extracting(f -> f.open()).containsExactly(true, false);
        assertThat(index.bountyFlags).allSatisfy(f -> assertThat(f.questionId()).isEqualTo(QUESTION_ID));
    }

    @Test
    @DisplayName("悬赏到期关闭：置 false")
    void bountyClosedClearsFlag() {
        projector.on(bountyClosed("e-bounty-closed"));

        assertThat(index.bountyFlags).singleElement().satisfies(f -> {
            assertThat(f.questionId()).isEqualTo(QUESTION_ID);
            assertThat(f.open()).isFalse();
        });
    }

    // ---------------- 事件构造 ----------------

    private static QuestionPostedEvent posted(String eventId) {
        return new QuestionPostedEvent(eventId, NOW, QUESTION_ID, ASKER, 7L, "跳表数据结构怎么实现",
                "跳表是一种随机化的数据结构", List.of("数据结构", "算法"));
    }

    private static QuestionEditedEvent edited(String eventId) {
        return new QuestionEditedEvent(eventId, NOW, QUESTION_ID, "跳表与红黑树怎么选", "两种有序结构各有什么取舍",
                List.of("数据结构"));
    }

    private static AnswerSubmittedEvent answer(String eventId) {
        return new AnswerSubmittedEvent(eventId, NOW, ANSWER_ID, QUESTION_ID, ANSWERER, ASKER, "跳表数据结构怎么实现");
    }

    private static AnswerAcceptedEvent accepted(String eventId) {
        return new AnswerAcceptedEvent(eventId, NOW, ANSWER_ID, QUESTION_ID, ANSWERER, ASKER, ASKER,
                "跳表数据结构怎么实现");
    }

    private static ContentDeletedEvent deleted(String eventId, String targetType) {
        // 删除回答时 targetId 是回答 id、questionId 是被删回答所属的问题 id，两者必须不同：
        // 否则投影器误用 targetId 调整计数也测不出来。
        long targetId = "QUESTION".equals(targetType) ? QUESTION_ID : ANSWER_ID;
        return new ContentDeletedEvent(eventId, NOW, targetType, targetId, QUESTION_ID);
    }

    private static VoteCastEvent vote(String eventId, String targetType, int oldValue, int newValue) {
        long targetId = "QUESTION".equals(targetType) ? QUESTION_ID : ANSWER_ID;
        return new VoteCastEvent(eventId, NOW, targetType, targetId, ASKER, ANSWERER, QUESTION_ID, oldValue,
                newValue);
    }

    private static BountyOpenedEvent bountyOpened(String eventId) {
        return new BountyOpenedEvent(eventId, NOW, 500L, QUESTION_ID, ASKER, 100, NOW.plusSeconds(86400));
    }

    private static BountyAwardedEvent bountyAwarded(String eventId) {
        return new BountyAwardedEvent(eventId, NOW, 500L, QUESTION_ID, ASKER, ANSWERER, 100);
    }

    private static BountyClosedEvent bountyClosed(String eventId) {
        return new BountyClosedEvent(eventId, NOW, 500L, QUESTION_ID, ASKER, 100);
    }
}
