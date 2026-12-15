-- 评论软删除（ADR-006）：与 qa_question / qa_answer 保持同一种软删除口径。
-- 评论此前「只能发不能删」，误发的评论永久留在页面上（PB-15 的完整性缺口）。
ALTER TABLE qa_comment
    ADD COLUMN deleted_at DATETIME(6) NULL COMMENT '软删除（ADR-006）' AFTER created_at;

-- 读模型按 question_id = ? AND deleted_at IS NULL 过滤，与既有 idx_comment_question 联合可用；
-- 单独建一条索引是为了让「查某问题下未删除评论」在评论量大时仍走索引前缀而不是回表过滤。
CREATE INDEX idx_comment_question_alive ON qa_comment (question_id, deleted_at);
