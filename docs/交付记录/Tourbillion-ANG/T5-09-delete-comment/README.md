# T5-09 前端删除评论（#118）

对应 Issue：`#118`　验证日期：2026-12-12

## 验收场景

| 文件 | 场景 |
| --- | --- |
| `01-before.png` | 小刚登录 Q1，自己写的评论右侧出现「删除」；小红回复仍是普通评论 |
| `02-after.png` | 删除父评论后，父评论与其 1 条回复一起从页面消失 |

## 级联语义

后端 `CommentService.delete` 对父评论做级联软删：`findByParentId` 会把二级回复一起删除。
前端确认框在检测到 `comments.some(c => c.parentId === id)` 时显示：

> 该评论有 N 条回复，删除后会一并隐藏（软删除），确定吗？

刷新详情后父评论与回复都不再返回。

## 实现说明

- `api.ts` 增加 `deleteComment(id)`，调用已有的 `DELETE /api/v1/comments/{id}`；
- `CommentView` 没有 `canDelete`，按卡面用 `me.id === comment.author.id` 判断作者；
- `CommentList` 接收 `currentUserId`、`onError`，删除成功后调用 `onDone` 重新拉取详情；
- 未改后端。
