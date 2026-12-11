-- 通知软删除（#117 / S5-08）：收件箱里的通知允许用户删除，删除后列表与未读数都不再计入。
--
-- 唯一键 uk_notification_event (source_event_id, recipient_id) 保持不变：
-- NotificationProjector 采用「先 exists() 判重、再插入」，已删除的行同样被视作「已存在」，
-- 事件重投只会跳过，既不会撞唯一键，也不会让用户删掉的通知复活。
ALTER TABLE dis_notification
    ADD COLUMN deleted_at DATETIME(6) NULL COMMENT '软删除时间，NULL 表示未删除' AFTER created_at;

-- 列表与未读数都按「recipient_id + deleted_at IS NULL」过滤；未读数额外要求 is_read = 0。
-- 索引按 (recipient_id, is_read, deleted_at) 组织，让 countUnread 的三个过滤列都走索引，
-- 无需回表判断 is_read。课程项目数据量下两种写法无差异，这里选与未读数查询最贴合的。
ALTER TABLE dis_notification
    ADD KEY idx_notification_recipient_alive (recipient_id, is_read, deleted_at);
