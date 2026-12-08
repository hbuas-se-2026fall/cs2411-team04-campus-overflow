package com.campusoverflow.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.identity.api.UserSummary;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SearchResultView.Author#of(long, UserSummary)} 的映射契约。
 *
 * <p>单独成文件的原因：「已注销用户」这个占位是跨上下文的一致性约定——{@code co-qa} 的
 * {@code AuthorView.of(...)} 用的是同一句文案。两个上下文各写一份映射，一旦有人改了其中一处，
 * 同一个已注销用户就会在「问题详情」和「搜索结果」里显示成两种说法。这里把 discovery 这一侧的
 * 约定钉住，改文案时至少有一个地方会红。
 */
class SearchResultViewTest {

    @Test
    @DisplayName("用户存在时逐字段透传，不做任何改写")
    void mapsExistingUser() {
        UserSummary summary = new UserSummary(10L, "小明", Role.TEACHER, true, "计算机工程学院");

        SearchResultView.Author author = SearchResultView.Author.of(10L, summary);

        assertThat(author.id()).isEqualTo(10L);
        assertThat(author.displayName()).isEqualTo("小明");
        assertThat(author.role()).isEqualTo("TEACHER");
        assertThat(author.verified()).isTrue();
    }

    @Test
    @DisplayName("用户不存在时用「已注销用户」占位，与 co-qa 的 AuthorView 保持一致")
    void usesPlaceholderWhenUserMissing() {
        SearchResultView.Author author = SearchResultView.Author.of(99L, null);

        assertThat(author.id()).isEqualTo(99L);
        assertThat(author.displayName()).isEqualTo("已注销用户");
        assertThat(author.role()).isEqualTo("STUDENT");
        assertThat(author.verified()).isFalse();
    }

    @Test
    @DisplayName("占位的 id 仍然是真实作者 id，不是 0——前端可能用它做跳转")
    void placeholderKeepsOriginalId() {
        assertThat(SearchResultView.Author.of(12345L, null).id()).isEqualTo(12345L);
    }

    @Test
    @DisplayName("角色以字符串暴露给前端，避免把 shared-kernel 的枚举泄进 REST 契约")
    void exposesRoleAsString() {
        SearchResultView.Author author = SearchResultView.Author.of(1L,
                new UserSummary(1L, "小红", Role.ADMIN, false, null));

        assertThat(author.role()).isEqualTo("ADMIN");
        assertThat(author.verified()).isFalse();
    }

    @Test
    @DisplayName("搜索结果视图字段与命中行一一对应，没有多余的转换")
    void viewCarriesAllFields() {
        Instant createdAt = Instant.parse("2026-11-20T02:30:00Z");
        SearchResultView.Author author = SearchResultView.Author.of(10L,
                new UserSummary(10L, "小明", Role.STUDENT, true, "计算机工程学院"));

        SearchResultView view = new SearchResultView(7L, "红黑树为什么要旋转", "摘要", List.of("数据结构", "红黑树"),
                100L, author, 12, 3, true, false, createdAt);

        assertThat(view.id()).isEqualTo(7L);
        assertThat(view.title()).isEqualTo("红黑树为什么要旋转");
        assertThat(view.excerpt()).isEqualTo("摘要");
        assertThat(view.tags()).containsExactly("数据结构", "红黑树");
        assertThat(view.courseId()).isEqualTo(100L);
        assertThat(view.author()).isSameAs(author);
        assertThat(view.score()).isEqualTo(12);
        assertThat(view.answerCount()).isEqualTo(3);
        assertThat(view.accepted()).isTrue();
        assertThat(view.bountyOpen()).isFalse();
        assertThat(view.createdAt()).isEqualTo(createdAt);
    }
}
