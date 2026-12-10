package com.campusoverflow.qa.domain;

import java.util.List;
import java.util.Optional;

public interface CommentRepository {
    Optional<Comment> findById(long id);

    /**
     * 查某条顶层评论下的所有二级回复（含已软删除的）。
     *
     * <p>只用于级联软删：父评论被删时，挂在它下面的回复要一并标记删除。因为
     * {@link Comment#post} 限制了「只能回复顶层评论」，评论最多两层，
     * 这个查询的返回集上限就是「一条评论的直接回复数」，不会有 N+1。
     *
     * <p>不过滤 {@code deleted_at IS NULL}——级联时要看到已经删掉的回复，
     * 避免对已删除的重复调用 {@code softDelete}。读路径的过滤在
     * {@code JdbcQaReadModel.findComments} 的 SQL 里。
     */
    List<Comment> findByParentId(long parentId);

    Comment save(Comment comment);
}
