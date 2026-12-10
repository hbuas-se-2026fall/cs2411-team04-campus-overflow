package com.campusoverflow.qa.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.campusoverflow.shared.domain.DomainException;
import com.campusoverflow.shared.security.Actor;
import com.campusoverflow.shared.security.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * 评论软删除的领域边界测试（T5-07 / PB-15）。
 *
 * <p>与 {@code VoteAndCommentTest} 的分工：那边验「发评论/回复的规则」，这里只验「删评论的规则」——
 * 谁有权删、删完之后 {@code deleted()} / {@code deletedAt()} 是什么、重复删会怎样。
 *
 * <p>权限只判两种人：评论作者本人、该问题所属课程的教师/助教（{@code actorManagesCourse} 由应用层查
 * Identity 后传入）。这里直接构造这两个布尔态，不关心 Identity 怎么查。
 */
class CommentDeleteTest {

    private static final Instant NOW = Instant.parse("2026-10-01T08:00:00Z");
    private static final Actor AUTHOR = new Actor(1, "小明", Role.STUDENT);
    private static final Actor TEACHER = new Actor(9, "王老师", Role.TEACHER);
    private static final Actor STRANGER = new Actor(7, "路人", Role.STUDENT);

    /** 一条已落库的顶层评论（id=100，作者 AUTHOR）。 */
    private static Comment persistedComment() {
        Comment c = Comment.post(TargetType.QUESTION, 10, 10, AUTHOR.userId(), null,
                "这条评论待会儿要被删掉", NOW);
        c.assignId(100);
        return c;
    }

    private static String codeOf(Runnable call) {
        try {
            call.run();
        } catch (DomainException e) {
            return e.code();
        } catch (Throwable t) {
            throw new AssertionError("期望领域异常，实际抛出：" + t, t);
        }
        throw new AssertionError("期望领域异常，实际没有抛出");
    }

    @Test
    void authorCanDeleteOwnComment() {
        Comment c = persistedComment();
        c.softDelete(AUTHOR, false, NOW.plusSeconds(60));

        assertThat(c.deleted()).isTrue();
        assertThat(c.deletedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void courseManagerCanDeleteOthersComment() {
        Comment c = persistedComment();
        c.softDelete(TEACHER, true, NOW.plusSeconds(60));

        assertThat(c.deleted()).isTrue();
        assertThat(c.deletedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void strangerCannotDeleteComment() {
        Comment c = persistedComment();

        assertThat(codeOf(() -> c.softDelete(STRANGER, false, NOW))).isEqualTo("QA-3005");
        assertThat(c.deleted()).isFalse();
        assertThat(c.deletedAt()).isNull();
    }

    /**
     * 领域层<b>不做</b>「已删除就幂等返回」：重复删除由应用层在取聚合时过滤掉（{@code QA-4003}）。
     *
     * <p>所以直接对同一个聚合调两次 {@code softDelete}，第二次会覆盖 {@code deletedAt} 而不是抛异常。
     * 这条断言存在的意义是钉住「幂等只有一条路径」，防止后人又往领域里加分支。
     */
    @Test
    void domainDoesNotGuardAgainstRepeatedDelete() {
        Comment c = persistedComment();
        c.softDelete(AUTHOR, false, NOW.plusSeconds(60));
        c.softDelete(AUTHOR, false, NOW.plusSeconds(120));

        assertThat(c.deletedAt()).isEqualTo(NOW.plusSeconds(120));
    }

    @Test
    void freshCommentIsNotDeleted() {
        Comment c = persistedComment();

        assertThat(c.deleted()).isFalse();
        assertThat(c.deletedAt()).isNull();
    }

    @Test
    void reconstituteCarriesDeletedAtFromDatabase() {
        Instant deletedAt = NOW.plusSeconds(300);
        Comment c = Comment.reconstitute(100L, TargetType.QUESTION, 10, 10, AUTHOR.userId(), null,
                "从数据库读回来的已删除评论", NOW, deletedAt);

        assertThat(c.deleted()).isTrue();
        assertThat(c.deletedAt()).isEqualTo(deletedAt);
    }

    @Test
    void reconstituteWithoutDeletedAtIsAlive() {
        Comment c = Comment.reconstitute(100L, TargetType.QUESTION, 10, 10, AUTHOR.userId(), null,
                "从数据库读回来的未删除评论", NOW, null);

        assertThat(c.deleted()).isFalse();
        assertThat(c.deletedAt()).isNull();
    }

    @Test
    void deletingReplyIsIndependentFromParent() {
        Comment top = persistedComment();
        Comment reply = Comment.post(TargetType.QUESTION, 10, 10, STRANGER.userId(), top,
                "一条二级回复", NOW);
        reply.assignId(101);

        reply.softDelete(STRANGER, false, NOW.plusSeconds(60));

        assertThat(reply.deleted()).isTrue();
        assertThat(top.deleted()).isFalse();
    }
}
