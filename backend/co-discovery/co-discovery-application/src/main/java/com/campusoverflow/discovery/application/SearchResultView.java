package com.campusoverflow.discovery.application;

import com.campusoverflow.identity.api.UserSummary;
import java.time.Instant;
import java.util.List;

public record SearchResultView(long id, String title, String excerpt, List<String> tags, Long courseId,
                               Author author, int score, int answerCount, boolean accepted, boolean bountyOpen,
                               Instant createdAt) {

    public record Author(long id, String displayName, String role, boolean verified) {

        /**
         * 由 Identity 的用户摘要构造作者视图。
         *
         * <p>{@code summary} 为 {@code null} 表示该用户已不存在（账号被清理或数据残留）：
         * 此时仍要给出一个可渲染的作者，否则整条搜索结果会因为一个作者缺失而无法展示。
         * 占位文案与 {@code co-qa} 的 {@code AuthorView.of(...)} 保持一致，避免同一个「已注销用户」
         * 在不同页面显示成两种说法。
         */
        public static Author of(long id, UserSummary summary) {
            if (summary == null) {
                return new Author(id, "已注销用户", "STUDENT", false);
            }
            return new Author(id, summary.displayName(), summary.role().name(), summary.verified());
        }
    }
}
