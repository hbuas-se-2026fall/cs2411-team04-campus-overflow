# 谢守航（kl1h）的进度

最后更新：2026-11-29
当前任务：`#67` T4-08 通知投影 + 通知用例（Sprint 4）；`#77` T4-ENV 环境验证进行中
状态：`#67` 待评审；`#77` 安装 Docker / WSL2 中
卡在哪：`#77` 需重启电脑后完成 ngram 全文检索验证
下一步：`#67` 的 PR 由 PO / 技术负责人合并；`#77` 重启后跑 6 条 SQL 验收

## 2026-11-29

- 完成 #67（T4-08）通知闭环共 13 个方法：
  - `NotificationProjector` 6 个监听器：回答 → 问题作者、采纳 → 回答者、教师认证 → 回答者、@提及 → 被提及者、悬赏结算 → 获奖者、徽章 → 获得者。
  - 三条规则落地：自己操作自己不通知；@提醒只提醒被提及者且每条评论最多 5 人（`MentionParser.MAX_MENTIONS`）；昵称查不到时用「某同学」占位。
  - 幂等用 `notifications.exists(eventId, recipientId)` 判重，与表唯一键 `(source_event_id, recipient_id)` 对齐。
  - `notify` 统一封装「判重 + `Notification.create` + 落库」，6 个监听器共用。
  - `NotificationService` 5 个方法：分页列表映射视图、未读数、单条已读（非接收者 `DIS-3001`、不存在 `DIS-4001`）、全部已读返回条数、`toView` 复用。
- 新增 `NotificationProjectorTest` **11 个用例** + `NotificationServiceTest` **6 个用例** + `fake/NotificationTestFixtures`（内存仓储 + 固定身份目录），覆盖任务卡要求的 10 个必测场景。
- 验证：`co-discovery-application` **17/17**、`co-discovery-domain` **63/63**、`ArchitectureTest` **1/1**，均 `BUILD SUCCESS`。

## 2026-11-18

- 完成 #48（T3-04）7 个应用方法：
  - `ReputationQueryService` 实现声誉档案、徽章与流水查询，积分仅本人 / 管理员可见，流水仅本人 / 管理员可查并映射中文原因。
  - `ReputationApiImpl` 实现单人与批量声誉查询；无账户返回 0，批量结果省略缺失用户。
  - `LeaderboardService` 实现事件幂等与排行榜装配；周 / 月 / 学期榜走 Redis，`ALL` 总榜按既有设计读取账户表，昵称批量查询，排名从 1 开始。
  - `ReconciliationService` 实现账户声誉与流水总和的每日对账。
- 新增 `ReputationReadServicesTest` **8 个用例**，覆盖任务卡 7 项验收及 `ALL` 总榜回归；既有测试断言保持不变。
- 评审修正：流水越权错误码按指导书 §3.7 由 `REP-3001` 调整为 `REP-3002`，并同步本卡对应断言。
- 验证：合并含 #47 的最新 `develop` 后完整复验，`co-reputation-domain` **15/15**、`co-reputation-application` **27/27**（悬赏 5 + 事件处理 14 + 查询 8）、`ArchitectureTest` **1/1** 全部通过。
- 完成 #47（T3-03）悬赏闭环：
  - `Bounty` 实现发起、奖励、关闭退款、到期判断与终态保护，覆盖课程管理权限、积分 / 期限范围、问题状态及禁止自领等规则。
  - `BountyService` 实现发起冻结积分、采纳结算、到期退款与最新悬赏查询；保存聚合后在同一事务内发布事件，账本与悬赏终态共同保证幂等。
  - `ReputationEventHandlers` 接入 `AnswerAccepted` 悬赏结算；发起人自己的回答被采纳时关闭悬赏并退款。
- 新增 `BountyServiceTest` 5 个用例，覆盖发起冻结 / 事件 / 审计 / 查询、重复发起、采纳奖励、重复采纳幂等、到期退款；既有处理器测试仅改用无操作悬赏替身，未修改任何已有断言。
- 评审修正：按指导书 §3.7 对齐 6 个 `Bounty` 错误码；`open` 增加 `REP-2001` 重复悬赏检查，第二次发起在冻结积分前拒绝。
- 验证：`co-reputation-domain` **15/15**、`co-reputation-application` **19/19**、`ArchitectureTest` **1/1** 全部通过。

## 2026-11-14

- 修复 #42（#27 回归）：`AnswerCommandService.loadQuestion` 的 404 错误码由 `QA-1010` 改为 `QA-4001`，`loadAnswer` 由 `QA-1011` 改为 `QA-4002`，与问题 / 投票 / 查询 / 评论服务保持一致。
- 在 `AnswerAndVoteServiceTest` 新增 1 个回归用例，分别锁定问题不存在与回答不存在的错误码；未修改任何已有测试断言，领域层 `QA-1010/QA-1011` 的 422 业务语义保持不变。
- 验证：应用层 **18/18**、领域层 **53/53**、`AnswerAndVoteServiceTest` **5/5**、`ArchitectureTest` **1/1** 全部通过。

## 2026-11-13

- `#28` 实现 `QuestionQueryService` 三个查询方法：
  - `list`：Cache-Aside（命中即返回；空结果**不写缓存**），作者信息用 `identity.findUsers` 一次批量查避免 N+1，摘要走 `renderer.toPlainText(body, 160)`
  - `detail`：浏览量 +1、回答/评论/课程/权限一次性装配；`acceptedAnswerId` 与 `answer.id()` 用 `Objects.equals` 比较（避免 Long 拆箱 NPE）；匿名访问 `PermissionsView.NONE`
  - `popularTags`：`limit <= 0` 直接返回空列表，不透传 SQL
- `#29` 实现 `CommentService.post`（解析问题 id → 父评论 → 领域校验 → 落库 → 发 `CommentPostedEvent`）与 `QaQueryApiImpl.findQuestion`（6 字段映射，不存在返回 `empty` 而非抛异常）
  - 新增错误码 **`QA-1018`（父评论不存在，404）**，已 grep 确认未重号
- 新增测试 **17 个**：`QuestionQueryServiceTest` 9、`CommentServiceTest` 5、`QaQueryApiImplTest` 3
  - `QaTestFixtures` 增补 `InMemoryComments`；`CountingCache` 从"永远 miss"改成真缓存并记录 `gets` / `puts`（原有用例只断言 `invalidations`，行为不变）
- 验证：
  - `mvn -B test -pl co-qa/co-qa-application -am` → **29/29 绿**（需先合并 PR #37；在 develop 上跑还有 2 个红，都是 `VoteService.cast` 的 TODO，属 #26）
  - `co-qa-domain` 53/53、`ArchitectureTest` 通过
- 未修改任何已有测试的断言，未改 `Comment.java` / `VoteAndCommentTest.java` / 其他人的服务

## 2026-11-12

- 完成 #27 `AnswerCommandService` 全部 7 个方法（`submit`/`edit`/`delete`/`accept`/`endorse` + `loadQuestion`/`loadAnswer`）：计数器原子增量、缓存失效恰好 1 次、采纳与认证写审计、按任务卡发布 4 类集成事件（`ContentDeletedEvent.targetType` 实为 `String`，传 `TargetType.ANSWER.name()`）
- 验证：`AnswerAndVoteServiceTest` 中 `submitAnswerPublishesEventAndBumpsCounter` 与 `onlyAskerOrCourseManagerCanAccept` 变绿（另 2 个失败属 `VoteService` 卡，不在本卡范围）；领域测试 53/53 绿；`ArchitectureTest` 通过
- PR #33 已合并（`cdb2b2c`）✅

## 2026-11-09

- 完成 #7 `Answer` 聚合 5 个方法：`submit`（已删除问题拒绝回答 QA-1020）、`edit`（非作者/非课程管理者 403 QA-3002）、`endorse`（非课程管理者 403 QA-3004，重复认证 409 QA-2003）、`softDelete`（被采纳回答本人删除 422 QA-1012）、`ensureNotDeleted`
- 完成 #8 `Vote`（`cast` 禁止自投 QA-1015、`checkValue` 仅 ±1 QA-1014、`change` 返回旧值并更新 `updatedAt`）与 `Comment.post`（正文 2–600 字符 QA-1003、仅一层回复 QA-1016、回复须与父评论同目标 QA-1017）
- 验证：`AnswerTest` 3/3 绿、`VoteAndCommentTest` 3/3 绿、`ArchitectureTest` 通过；未修改任何已有断言
- 说明：本机无 `mvn` 命令，用临时下载的 Maven 3.9.9 + JDK 21 跑的测试
- 按 PO 评审修改：`endorse` 去掉多余的 `isTeacherOrAdmin()` 判断（课程内角色由 `actorManagesCourse` 表达，避免误伤全局 role 为 STUDENT 的课程助教）；`checkValue` 错误消息改为"撤销由应用层删除记录实现"以统一口径
- PR #18（#7、#8）已于 2026-11-09 合并 ✅
