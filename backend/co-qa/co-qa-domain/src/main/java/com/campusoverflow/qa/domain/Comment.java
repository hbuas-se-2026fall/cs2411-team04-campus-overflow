package com.campusoverflow.qa.domain;

import com.campusoverflow.shared.domain.BusinessRuleException;
import com.campusoverflow.shared.domain.ForbiddenException;
import com.campusoverflow.shared.domain.Guard;
import com.campusoverflow.shared.security.Actor;
import java.time.Instant;

/** 评论：挂在问题或回答下，支持一层「二级回复」。 */
public class Comment {

    private Long id;
    private final TargetType targetType;
    private final long targetId;
    private final long questionId;
    private final long authorId;
    private final Long parentId;
    private final String body;
    private final Instant createdAt;
    /**
     * 软删除时间戳（ADR-006）。只有这一个字段可变——评论一经发表，目标、作者、正文都不再改动。
     */
    private Instant deletedAt;

    private Comment(Long id, TargetType targetType, long targetId, long questionId, long authorId, Long parentId,
                    String body, Instant createdAt) {
        this.id = id;
        this.targetType = targetType;
        this.targetId = targetId;
        this.questionId = questionId;
        this.authorId = authorId;
        this.parentId = parentId;
        this.body = body;
        this.createdAt = createdAt;
    }

    public static Comment post(TargetType targetType, long targetId, long questionId, long authorId, Comment parent,
                               String body, Instant now) {
        String text = Guard.requireText(body, 2, 600, "QA-1003", "评论正文");
        Long parentId = null;
        if (parent != null) {
            if (parent.parentId != null) {
                throw new BusinessRuleException("QA-1016", "只能回复顶层评论，不支持多级回复");
            }
            if (parent.targetType != targetType || parent.targetId != targetId) {
                throw new BusinessRuleException("QA-1017", "回复必须与父评论挂在同一对象下");
            }
            parentId = parent.id();
        }
        return new Comment(null, targetType, targetId, questionId, authorId, parentId, text, now);
    }

    public static Comment reconstitute(Long id, TargetType targetType, long targetId, long questionId, long authorId,
                                       Long parentId, String body, Instant createdAt, Instant deletedAt) {
        Comment c = new Comment(id, targetType, targetId, questionId, authorId, parentId, body, createdAt);
        c.deletedAt = deletedAt;
        return c;
    }

    /**
     * 软删除评论。只允许评论作者本人或该问题所属课程的教师/助教执行。
     *
     * <p>这里<b>不写「已删除就幂等返回」的分支</b>：重复删除由应用层在取聚合时就过滤掉
     * （{@code CommentService.delete} 的 {@code filter(c -> !c.deleted())}），最终抛
     * {@code QA-4003}「评论不存在或已删除」。两处都判会让同一个结果有两条代码路径，
     * 评审时说不清哪条生效。
     *
     * @param actor               操作人
     * @param actorManagesCourse  操作人是否该问题所属课程的教师/助教（由应用层查 Identity 后传入）
     * @param now                 软删除时间
     */
    public void softDelete(Actor actor, boolean actorManagesCourse, Instant now) {
        if (!actor.is(authorId) && !actorManagesCourse) {
            throw new ForbiddenException("QA-3005", "只有评论作者或课程管理者可以删除该评论");
        }
        this.deletedAt = now;
    }

    public void assignId(long id) {
        if (this.id != null) {
            throw new IllegalStateException("ID 已分配");
        }
        this.id = id;
    }

    public boolean deleted() { return deletedAt != null; }

    public Long id() { return id; }
    public TargetType targetType() { return targetType; }
    public long targetId() { return targetId; }
    public long questionId() { return questionId; }
    public long authorId() { return authorId; }
    public Long parentId() { return parentId; }
    public String body() { return body; }
    public Instant createdAt() { return createdAt; }

    /** 供仓储适配器回写用；与 {@link Question#deletedAt()}、{@link Answer#deletedAt()} 保持一致。 */
    public Instant deletedAt() { return deletedAt; }
}
