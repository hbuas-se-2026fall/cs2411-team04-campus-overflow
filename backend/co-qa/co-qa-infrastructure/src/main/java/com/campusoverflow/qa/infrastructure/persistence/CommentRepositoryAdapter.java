package com.campusoverflow.qa.infrastructure.persistence;

import com.campusoverflow.qa.domain.Comment;
import com.campusoverflow.qa.domain.CommentRepository;
import com.campusoverflow.qa.domain.TargetType;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class CommentRepositoryAdapter implements CommentRepository {

    private final CommentJpaRepository jpa;

    public CommentRepositoryAdapter(CommentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<Comment> findById(long id) {
        return jpa.findById(id).map(CommentRepositoryAdapter::toDomain);
    }

    @Override
    public List<Comment> findByParentId(long parentId) {
        return jpa.findByParentId(parentId).stream().map(CommentRepositoryAdapter::toDomain).toList();
    }

    /**
     * 保存评论。
     *
     * <p><b>这里不能沿用「有 id 就 return」的早退写法。</b>评论正文确实不可编辑，但软删除是「改」
     * 不是「增」——早退的话 {@code softDelete} 只改了内存里的 {@code deletedAt}，数据库里永远是
     * NULL，删除功能静默失效，而单元测试因为测试替身是无条件 put 反而全绿。
     * 形状照 {@code AnswerRepositoryAdapter#save}。
     */
    @Override
    public Comment save(Comment c) {
        CommentJpaEntity e = c.id() == null
                ? new CommentJpaEntity(c.targetType().name(), c.targetId(), c.questionId(), c.authorId(),
                        c.parentId(), c.body(), c.createdAt())
                : jpa.findById(c.id()).orElseThrow();
        // 除 deletedAt 外的字段都是 final，创建后不会变，更新分支只需回写这一个
        e.setDeletedAt(c.deletedAt());
        CommentJpaEntity saved = jpa.save(e);
        if (c.id() == null) {
            c.assignId(saved.getId());
        }
        return c;
    }

    private static Comment toDomain(CommentJpaEntity e) {
        return Comment.reconstitute(e.getId(), TargetType.valueOf(e.getTargetType()), e.getTargetId(),
                e.getQuestionId(), e.getAuthorId(), e.getParentId(), e.getBody(), e.getCreatedAt(),
                e.getDeletedAt());
    }
}
