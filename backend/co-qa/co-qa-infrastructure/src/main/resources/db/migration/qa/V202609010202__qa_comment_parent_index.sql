-- 级联软删走 findByParentId(parent_id)，qa_init 里 parent_id 无索引（评审 #126 第 1 点）。
-- V202609010201 加的 idx_comment_question_alive (question_id, deleted_at) 服务的是读路径，
-- 前缀是 question_id，覆盖不到按 parent_id 的等值查询，删除一条顶层评论仍会全表扫。
CREATE INDEX idx_comment_parent ON qa_comment (parent_id);
