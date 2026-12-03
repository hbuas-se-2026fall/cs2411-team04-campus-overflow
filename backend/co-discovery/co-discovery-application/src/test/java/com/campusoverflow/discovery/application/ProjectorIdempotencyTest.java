package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.discovery.application.fake.DiscoveryTestFixtures.InMemoryProcessed;
import com.campusoverflow.discovery.application.fake.DiscoveryTestFixtures.RecordingIndex;
import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.InMemoryNotifications;
import com.campusoverflow.discovery.application.fake.NotificationTestFixtures.StubIdentity;
import com.campusoverflow.discovery.domain.notification.Notification;
import com.campusoverflow.qa.api.event.AnswerAcceptedEvent;
import com.campusoverflow.qa.api.event.AnswerSubmittedEvent;
import com.campusoverflow.qa.api.event.CommentPostedEvent;
import com.campusoverflow.qa.api.event.ContentDeletedEvent;
import com.campusoverflow.qa.api.event.QuestionEditedEvent;
import com.campusoverflow.qa.api.event.QuestionPostedEvent;
import com.campusoverflow.qa.api.event.VoteCastEvent;
import com.campusoverflow.reputation.api.event.BadgeAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyAwardedEvent;
import com.campusoverflow.reputation.api.event.BountyClosedEvent;
import com.campusoverflow.reputation.api.event.BountyOpenedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 投影幂等测试（#61 第 3 部分）。
 *
 * <p>两个投影器用了<strong>两套不同的幂等机制</strong>，测试必须分别钉住：
 *
 * <ul>
 *   <li>{@link SearchIndexProjector} 走 {@code ProcessedEventStore}，键是
 *       {@code (eventId, consumer)} —— 同一个 eventId 只要被<em>任何</em>消费者处理过就跳过，
 *       与收件人无关；</li>
 *   <li>{@link NotificationProjector} 走 {@code NotificationRepository.exists(eventId, recipientId)}，
 *       键是 {@code (sourceEventId, recipientId)} —— 同一个 eventId 可以合法地通知<em>多个</em>收件人。</li>
 * </ul>
 *
 * <p>因此「同一事件投递两次只生效一次」对前者意味着「只写一次投影」，对后者意味着
 * 「每个收件人各收到一条、且都不重复」。把两者的期望写成同一句话会掩盖真实差异，本类分开断言。
 *
 * <p>另一类必须覆盖的场景是<strong>去重不能过度</strong>：两个内容完全相同但 eventId 不同的事件
 * 是两条真实的业务事件（例如用户先发一帖、删掉、再发一帖），折叠它们会丢数据。
 */
class ProjectorIdempotencyTest {

    private static final Instant NOW = Instant.parse("2026-11-29T04:00:00Z");
    private static final long QUESTION_ID = 10L;
    private static final long OTHER_QUESTION_ID = 11L;
    private static final long ANSWER_ID = 100L;
    private static final long ASKER = 1L;
    private static final long ANSWERER = 2L;
    private static final long THIRD_PARTY = 3L;

    // ==================================================================
    // SearchIndexProjector：ProcessedEventStore，(eventId, consumer) 去重
    // ==================================================================

    @Nested
    @DisplayName("搜索投影器：ProcessedEventStore 去重")
    class SearchIndex {

        private RecordingIndex index;
        private InMemoryProcessed processed;
        private SearchIndexProjector projector;

        @BeforeEach
        void setUp() {
            index = new RecordingIndex();
            processed = new InMemoryProcessed();
            projector = new SearchIndexProjector(index, processed);
        }

        @Test
        @DisplayName("幂等：重复的编辑事件不会把同一段文本更新两次")
        void duplicateEditIsIgnored() {
            projector.on(edited("e-edit"));
            projector.on(edited("e-edit"));

            assertThat(index.textUpdates).hasSize(1);
        }

        @Test
        @DisplayName("幂等：重复的投票事件不会把得分重复累加")
        void duplicateVoteIsIgnored() {
            // score 是计数器，重复累加会让排序结果一路偏移且无法回滚，
            // 所以这一条比 insert 的幂等更值得单独钉住。
            projector.on(vote("e-vote", "QUESTION", 0, 1));
            projector.on(vote("e-vote", "QUESTION", 0, 1));

            assertThat(index.scoreAdjusts).singleElement()
                    .satisfies(a -> assertThat(a.delta()).isEqualTo(1));
        }

        @Test
        @DisplayName("幂等：重复的删除事件不会把问题标记两次")
        void duplicateDeleteIsIgnored() {
            projector.on(deleted("e-delete", "QUESTION"));
            projector.on(deleted("e-delete", "QUESTION"));

            assertThat(index.deleted).containsExactly(QUESTION_ID);
        }

        @Test
        @DisplayName("幂等：重复的采纳事件只标记一次")
        void duplicateAcceptanceIsIgnored() {
            projector.on(accepted("e-accept"));
            projector.on(accepted("e-accept"));

            assertThat(index.acceptedMarks).hasSize(1);
        }

        @Test
        @DisplayName("幂等：重复的悬赏事件不会重复切换标记")
        void duplicateBountyEventsAreIgnored() {
            projector.on(bountyOpened("e-bounty-open"));
            projector.on(bountyOpened("e-bounty-open"));
            projector.on(bountyClosed("e-bounty-closed"));
            projector.on(bountyClosed("e-bounty-closed"));

            assertThat(index.bountyFlags).hasSize(2);
        }

        @Test
        @DisplayName("幂等：九类事件各自重复投递时，每一类都只生效一次")
        void everyEventTypeIsProcessedExactlyOnce() {
            List<Runnable> deliveries = List.of(
                    () -> projector.on(posted("e-post")),
                    () -> projector.on(edited("e-edit")),
                    () -> projector.on(answer("e-answer")),
                    () -> projector.on(deleted("e-delete", "QUESTION")),
                    () -> projector.on(accepted("e-accept")),
                    () -> projector.on(vote("e-vote", "QUESTION", 0, 1)),
                    () -> projector.on(bountyOpened("e-bounty-open")),
                    () -> projector.on(bountyAwarded("e-bounty-awarded")),
                    () -> projector.on(bountyClosed("e-bounty-closed")));

            for (Runnable delivery : deliveries) {
                delivery.run();
                delivery.run();
            }

            assertThat(index.inserts).hasSize(1);
            assertThat(index.textUpdates).hasSize(1);
            assertThat(index.countAdjusts).hasSize(1);
            assertThat(index.acceptedMarks).hasSize(1);
            assertThat(index.scoreAdjusts).hasSize(1);
            // 三个悬赏事件都写 bountyFlags，但问题 id 各不相同，各写一次共三条。
            assertThat(index.bountyFlags).hasSize(3);
            assertThat(index.deleted).containsExactly(QUESTION_ID);
        }

        @Test
        @DisplayName("去重键是事件而不是内容：内容相同但 eventId 不同的事件都会生效")
        void dedupKeyIsPerEventNotPerPayload() {
            // 用户发帖、删掉、再发一帖，内容一模一样但这是两条真实事件；
            // 若按内容去重，第二帖就永远不会进搜索索引。
            projector.on(posted("e-post-1"));
            projector.on(posted("e-post-2"));

            assertThat(index.inserts).hasSize(2);
            assertThat(index.inserts).extracting(doc -> doc.title()).containsOnly("跳表数据结构怎么实现");
        }

        @Test
        @DisplayName("去重键带消费者：别的消费者处理过同一事件，本消费者仍要处理")
        void dedupKeyIsScopedToThisConsumer() {
            // 搜索投影与通知投影会收到同一批事件。若去重键只有 eventId，
            // 先跑的消费者会把事件「吃掉」，后跑的那个永远收不到——这正是
            // ProcessedEventStore.markProcessed(eventId, consumer) 要带 consumer 的原因。
            processed.markProcessed("e-post", "some.other.consumer");

            projector.on(posted("e-post"));

            assertThat(index.inserts).hasSize(1);
        }

        @Test
        @DisplayName("端口契约：markProcessed 的参数顺序是 (eventId, consumer)")
        void markProcessedTakesEventIdThenConsumer() {
            // 这条钉的是端口契约本身。原始 TODO 注释写成 markIfAbsent(CONSUMER, eventId)
            // 且方法名也不对，照着抄会把两个参数写反；写反后去重仍然「看起来能用」
            // （同一事件仍被折叠），只是不同消费者之间会互相吃掉对方的事件。
            assertThat(processed.markProcessed("e-1", "consumer-a")).isTrue();
            assertThat(processed.markProcessed("e-1", "consumer-a")).as("同一消费者重复处理同一事件").isFalse();
            assertThat(processed.markProcessed("e-1", "consumer-b")).as("不同消费者处理同一事件").isTrue();
            assertThat(processed.markProcessed("e-2", "consumer-a")).as("同一消费者处理不同事件").isTrue();
        }
    }

    // ==================================================================
    // NotificationProjector：(sourceEventId, recipientId) 去重
    // ==================================================================

    @Nested
    @DisplayName("通知投影器：(sourceEventId, recipientId) 去重")
    class NotificationCenter {

        private InMemoryNotifications notifications;
        private StubIdentity identity;
        private NotificationProjector projector;

        @BeforeEach
        void setUp() {
            notifications = new InMemoryNotifications();
            identity = new StubIdentity()
                    .withUser(ASKER, "张同学")
                    .withUser(ANSWERER, "李同学")
                    .withUser(THIRD_PARTY, "王同学");
            projector = new NotificationProjector(notifications, identity);
        }

        @Test
        @DisplayName("幂等：重复的回答事件只通知一次")
        void duplicateAnswerNotifiesOnce() {
            projector.on(answer("e-answer"));
            projector.on(answer("e-answer"));

            assertThat(notifications.all()).singleElement()
                    .satisfies(n -> assertThat(n.recipientId()).isEqualTo(ASKER));
        }

        @Test
        @DisplayName("幂等：重复的采纳事件只通知一次")
        void duplicateAcceptanceNotifiesOnce() {
            projector.on(accepted("e-accept"));
            projector.on(accepted("e-accept"));

            assertThat(notifications.all()).singleElement()
                    .satisfies(n -> assertThat(n.recipientId()).isEqualTo(ANSWERER));
        }

        @Test
        @DisplayName("幂等：重复的徽章事件只通知一次")
        void duplicateBadgeNotifiesOnce() {
            projector.on(badge("e-badge"));
            projector.on(badge("e-badge"));

            assertThat(notifications.all()).hasSize(1);
        }

        @Test
        @DisplayName("去重键含收件人：一个事件可以合法地通知多人，且每人不重复")
        void dedupKeyIncludesRecipientSoDistinctRecipientsAreKept() {
            // 一条评论 @ 了两个人：若去重键只有 eventId，第二个人就收不到通知。
            // 投递两次后应当仍是「两个人各一条」，既不能变 1 条，也不能变 4 条。
            projector.on(comment("e-mention", "请教 @李同学 和 @王同学"));
            projector.on(comment("e-mention", "请教 @李同学 和 @王同学"));

            List<Notification> all = notifications.all();
            assertThat(all).hasSize(2);
            Map<Long, Long> perRecipient = all.stream()
                    .collect(Collectors.groupingBy(Notification::recipientId, Collectors.counting()));
            assertThat(perRecipient).containsOnlyKeys(ANSWERER, THIRD_PARTY);
            assertThat(perRecipient.values()).allSatisfy(count -> assertThat(count).isEqualTo(1L));
        }

        @Test
        @DisplayName("去重键是事件而不是内容：内容相同但 eventId 不同的事件都会通知")
        void dedupKeyIsPerEventNotPerPayload() {
            projector.on(answer("e-answer-1"));
            projector.on(answer("e-answer-2"));

            assertThat(notifications.all()).hasSize(2);
            assertThat(notifications.all()).extracting(Notification::sourceEventId)
                    .containsExactlyInAnyOrder("e-answer-1", "e-answer-2");
        }

        @Test
        @DisplayName("幂等：被折叠的是重复投递，不是不同收件人")
        void replayOnlyCollapsesSameRecipient() {
            // 同一 eventId 先通知 A（回答事件），再以同一 eventId 通知 B（@提醒）。
            // 两者收件人不同，都应保留；若实现把「eventId 出现过」当成整体去重，B 会丢。
            projector.on(answer("e-shared"));
            projector.on(comment("e-shared", "@王同学 你看下这个回答"));

            Map<Long, Long> perRecipient = notifications.all().stream()
                    .collect(Collectors.groupingBy(Notification::recipientId, Collectors.counting()));
            assertThat(perRecipient)
                    .as("回答事件通知提问者，@提醒通知被提及者")
                    .containsOnlyKeys(ASKER, THIRD_PARTY);
            assertThat(perRecipient.get(ASKER)).isEqualTo(1L);
            assertThat(perRecipient.get(THIRD_PARTY)).isEqualTo(1L);
        }

        @Test
        @DisplayName("重复投递不会改动已存在通知的已读状态")
        void replayDoesNotTouchExistingRow() {
            projector.on(answer("e-answer"));
            Notification first = notifications.all().get(0);
            first.markRead(ASKER);

            projector.on(answer("e-answer"));

            assertThat(notifications.all()).singleElement().satisfies(n -> {
                assertThat(n.id()).isEqualTo(first.id());
                assertThat(n.read()).as("重放不应把已读改回未读").isTrue();
            });
        }

        // ---------------- 事件构造 ----------------

        private AnswerSubmittedEvent answer(String eventId) {
            return new AnswerSubmittedEvent(eventId, NOW, ANSWER_ID, QUESTION_ID, ANSWERER, ASKER, "跳表怎么实现");
        }

        private AnswerAcceptedEvent accepted(String eventId) {
            return new AnswerAcceptedEvent(eventId, NOW, ANSWER_ID, QUESTION_ID, ANSWERER, ASKER, ASKER,
                    "跳表怎么实现");
        }

        private CommentPostedEvent comment(String eventId, String body) {
            return new CommentPostedEvent(eventId, NOW, 900L, QUESTION_ID, ASKER, body);
        }

        private BadgeAwardedEvent badge(String eventId) {
            return new BadgeAwardedEvent(eventId, NOW, ANSWERER, "FIRST_ANSWER", "初来乍到");
        }
    }

    // ==================================================================
    // 事件构造（搜索投影器用）
    // ==================================================================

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
        return new BountyClosedEvent(eventId, NOW, 500L, OTHER_QUESTION_ID, ASKER, 100);
    }
}
