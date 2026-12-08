package com.campusoverflow.discovery.application.fake;

import com.campusoverflow.discovery.domain.search.SearchDocument;
import com.campusoverflow.discovery.domain.search.SearchIndex;
import com.campusoverflow.shared.event.ProcessedEventStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Discovery 应用层测试替身：只记录调用，不落库、不启动 Spring。 */
public final class DiscoveryTestFixtures {

    private DiscoveryTestFixtures() {
    }

    /** 记录所有写端调用，供断言直接读取。 */
    public static final class RecordingIndex implements SearchIndex {

        public final List<SearchDocument> inserts = new ArrayList<>();
        public final List<TextUpdate> textUpdates = new ArrayList<>();
        public final List<CountAdjust> countAdjusts = new ArrayList<>();
        public final List<ScoreAdjust> scoreAdjusts = new ArrayList<>();
        public final List<AcceptedMark> acceptedMarks = new ArrayList<>();
        public final List<BountyFlag> bountyFlags = new ArrayList<>();
        public final List<Long> deleted = new ArrayList<>();

        @Override
        public void insert(SearchDocument document) {
            inserts.add(document);
        }

        @Override
        public void updateText(long questionId, String title, String bodyText, List<String> tags, Instant at) {
            textUpdates.add(new TextUpdate(questionId, title, bodyText, tags, at));
        }

        @Override
        public void adjustAnswerCount(long questionId, int delta, Instant at) {
            countAdjusts.add(new CountAdjust(questionId, delta, at));
        }

        @Override
        public void adjustScore(long questionId, int delta) {
            scoreAdjusts.add(new ScoreAdjust(questionId, delta));
        }

        @Override
        public void markAccepted(long questionId, Instant at) {
            acceptedMarks.add(new AcceptedMark(questionId, at));
        }

        @Override
        public void setBountyOpen(long questionId, boolean open) {
            bountyFlags.add(new BountyFlag(questionId, open));
        }

        @Override
        public void markDeleted(long questionId) {
            deleted.add(questionId);
        }

        @Override
        public List<String> findTags(long questionId) {
            return List.of();
        }

        @Override
        public List<RelatedCandidate> findCandidatesSharingTags(long questionId, List<String> tags, int limit) {
            return List.of();
        }

        public record TextUpdate(long questionId, String title, String bodyText, List<String> tags, Instant at) {
        }

        public record CountAdjust(long questionId, int delta, Instant at) {
        }

        public record ScoreAdjust(long questionId, int delta) {
        }

        public record AcceptedMark(long questionId, Instant at) {
        }

        public record BountyFlag(long questionId, boolean open) {
        }
    }

    /** 按 {@code (consumer, eventId)} 去重，与真实实现语义一致。 */
    public static final class InMemoryProcessed implements ProcessedEventStore {

        private final Set<String> seen = new HashSet<>();

        @Override
        public boolean markProcessed(String eventId, String consumer) {
            return seen.add(consumer + "::" + eventId);
        }
    }
}
