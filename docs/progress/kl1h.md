# 谢守航（kl1h）的进度

最后更新：2026-12-15
当前任务：`#147` S5-18 答辩物料 D5 Git 协作报告 + D7 部署验证
状态：D5 / D7 文稿已完成，D7 引用 PO 的 `#69` 实测证据
卡在哪：规则集截图与两张 Insights 截图需本人操作（AI 无法截图）
下一步：补 3 张截图后在 PR #150 保留 `Refs #71`

## 2026-12-14（#147）

- 认领 `#147`（S5-18，从 PO 的 `#71` 拆出的子卡）：负责 **D5 Git 协作报告 + D7 部署验证**，PR 描述用 `Refs #71` 而非 `Closes`（`#71` 归 PO）。
- 新建 `docs/defense/D5-Git协作报告.md`，7 节齐全：仓库基本信息（75 合并 PR / 63 关闭 Issue / v1.0.0=`21cebb2`，均用 `gh` / `git ls-remote` 实测复核一致）、分支策略、提交规范（4 条真实提交示例）、表 19 成员贡献、表 20 两个 Code Review 示例、提交时间分布、协作复盘 2 条。
  - 表 20 用 `gh pr view 125/128 --json reviews,commits` 拉取原文：`#125` 复审通过 + 作者补 tech-debt A13（修改提交 `642ed05a`）；`#128` 为 1219 字 Approve 评审、2 条非阻断问题、无后续提交（如实标注）。
  - 复盘：`#77` 手动关闭事故（2026-11-30 06:42 本人误关，PO 于 07:33 与 12-01 两次手动拖看板卡补救，timeline 可查）+ PR #93 `answer_count` 评审（4347 字，补 1 行实现 + 1 条测试）。
  - **口径勘误（评审第 ② 条）**：表 19 提交数改为实测值 **68 / 50 / 26 / 56 = 200**（`develop=e41c1c6`，`git shortlog -sne --no-merges`），建卡给的 165 为未 fetch 旧快照，已弃用并只留一句勘误 + 一条复现命令。
  - **§6 如实改写（评审第 ③ 条）**：按周统计改为与 Insights 截图同口径（周日起算，`gh api stats/commit_activity`）13 / 40 / 27 / 17 / 28 / **41** / 34，12-06 当周 41 个占 20.5%、11-29 起三周合计 103 个占 51.5%，明确写「分布不均衡、末段集中」，并说明主因是 `#121` 拆成 5 个堆叠 PR（`#139`–`#144`）。
- 新建 `docs/defense/D7-部署验证/部署记录.md`：按模板口径（只要求 `v1.0-final` 标签 + `docker compose up` 一键启动，不限 OS），**引用 PO 于 2026-12-07 在 `#69` 完成的实测**（证据 `docs/交付记录/Bugmageddon/T4-10-release-v1/`，4 张截图 + README 含 4 条 curl），不重复跑、不重复归档二进制。
  - 更正容器口径：`deploy/docker-compose.yml:76`/`:83` 挂了 `profiles: ["observability"]`，默认只起 **4 个**容器；6 容器需 `--profile observability`（compose 第 1 行注释即该命令）。原文「6 容器 + 不带 profile 命令」自相矛盾，已改。
  - 截图文件名改为真实存在的 `01-deploy.png` / `02-health.png` / `03-home.png` / `04-logged-in.png`（登录账号 `2023001`）。
  - 记录实测：首次构建 22 分 40 秒（backend `mvn package` 单步 1360.5s），二次 `up -d` 3 秒，无阻断性报错。
- 更正 `D5` §1：本仓库用 **Rulesets**（`protect-main` / `protect-develop`），截图路径为 `Settings → Rules → Rulesets`；经典分支保护 API 返回 404。图片改名 `screens/01-rulesets.png`。
- 待本人完成：Rulesets + Insights Contributors + Commit activity 共 3 张截图（D7 侧无需再截，引用 PO 证据）。`v1.0-final` 标签由 PO 在发布收尾打，不卡本卡。
- **第四轮数据修正（4 处，均实测）**：协作周期 38→**39 天**（11-05→12-14 日期差）；Issue 统计 65/2 →**合计 70、63 关、7 开**（`gh issue list --state all`）；`#128` 评审 1219 字 →**1350 字符 / 455 汉字**；`#93` 评审 4347 字 →**4796 字符 / 1188 汉字**（`gh pr view --json reviews` + `body.length`）。§4 同步把「字数」口径统一为字符。
- PR #150 已转正式评审（`draft=false`），reviewer 重新请求 Bugmageddon；`closingIssuesReferences=[147]`。
- 纯文档改动，未触碰 `.java` / `.yml` / `.sql`。

## 2026-12-11（#117）

- 完成 `#117`（S5-08）通知软删除全栈：
  - 迁移 `V202612110900__notification_soft_delete.sql`：`dis_notification` 加 `deleted_at`，并补 `(recipient_id, is_read, deleted_at)` 索引（贴合 countUnread 三列过滤，不回表判 is_read）。
  - 领域层 `Notification`：加 `deletedAt` 字段与 `softDelete(actorId, now)`（非接收者 `DIS-3002`、重复删除幂等且保留首次时间）；`reconstitute` 保留 8 参重载并新增 9 参重载，不改任何已有测试。
  - 仓储：`save` 持久化 `deletedAt`；列表与未读数、全部已读 SQL 全部加 `deleted_at IS NULL`；`exists` 故意不过滤已删除行——投影器先查后插，事件重投只会跳过，不撞 `uk_notification_event`，也不会让用户删掉的通知复活。
  - 应用层 `NotificationService.delete`：删除未读通知推 `-1` 且只推一次；同时修正 `markRead` 的 `wasUnread` 判定排除已删除，避免「删除未读后再标记已读」把红点减两次。
  - 接口层 `DELETE /api/v1/notifications/{id}` 返回 204。
- 新增测试 **12 个**：领域 `NotificationSoftDeleteTest` 5 个、应用 `NotificationServiceDeleteTest` 7 个（含推送 -1 只推一次、删已读不推、删后标记已读不推、删除时间取自注入 Clock）。
- 错误码 `DIS-3002` 已登记进 `docs/错误码对照表.md`（先 grep 确认未占用）。
- 验证：`mvn -B -f backend/pom.xml test -pl co-discovery/co-discovery-application,co-discovery/co-discovery-domain -am` → **BUILD SUCCESS**；`ArchitectureTest` 通过。未修改任何已有测试断言。

## 2026-12-11（#120）

- 完成 `#120`（S5-11）`AnswerView` 增加 `canDelete`：
  - `QuestionQueryService.detail` 的回答映射从单表达式 lambda 改为块 lambda，先算 `accepted` / `byAuthor` 局部变量再构造，避免重复计算 `Objects.equals`。
  - `canDelete` 不与 `canEdit` 复用：领域层 `Answer.softDelete` 多一条「已采纳回答作者本人不能删」（`QA-1012`），`canEdit` 没有这条；因此 `canDelete = canManage || (byAuthor && !accepted)`，课程管理者仍可删已采纳回答，与领域规则一致。
- 新增测试 **6 个**（`QuestionQueryServiceTest`）：作者删自己未采纳回答、非作者不可删、课程管理者可删他人回答、**作者不可删已被采纳的自己的回答**（本卡核心）、课程管理者可删已采纳回答、匿名 `canDelete` 为假。
- 前端 `types.ts` 的 `Answer` 接口加 `canDelete: boolean`。`#112`（S5-03 删除回答入口）尚未合并，仓库里暂无「用 canEdit 近似判断删除」的位置，待 `#112` 实现时直接读 `canDelete`。
- 验证：`mvn -B -f backend/pom.xml test -pl co-qa/co-qa-application -am` → **BUILD SUCCESS**（application 51/51、domain 61/61，`QuestionQueryServiceTest` 16/16）；`npm run typecheck` 通过。未修改任何已有测试断言。

## 2026-12-01

- 按 PO 评审修正 `#66`（PR #93）：`SearchIndexProjector.on(ContentDeletedEvent)` 在 `targetType != QUESTION` 时不再直接返回，改为 `index.adjustAnswerCount(e.questionId(), -1, e.occurredAt())`。
  - 原因：`answer_count` 参与「未回答」筛选（`answer_count = 0`）与 `HOT` 排序（第二关键字 `answer_count DESC`），只增不减会让筛选失效、排序失真；Q&A 侧 `AnswerCommandService.delete` 已经减过，搜索投影这份副本必须同步，否则是同一份数据两处不一致。
  - 注意用 `e.questionId()`（被删回答所属问题）而非 `e.targetId()`（被删回答本身）。
- 新增测试 `deletedAnswerDecrementsAnswerCount`：先投递回答事件、再投递删除回答事件，断言 `countAdjusts` 的 delta 序列为 `[1, -1]` 且都落在问题 id 上；同时把 `deleted()` 构造器改为 ANSWER 场景 `targetId` 与 `questionId` 取不同值，避免「误用 targetId」测不出来。
- 验证：`SearchIndexProjectorTest` **12/12**、`ArchitectureTest` **1/1**，均 `BUILD SUCCESS`。
- 合并最新 `develop`（含 #96、#97）到三张分支；他人改动集中在前端、`docs/ddd`、`docs/tech-debt.md` 与他人进度文件，与三张卡无代码冲突。
- 把 `#66` / `#67` / `#77` 三张分支的进度段落合并为同一份内容，避免按任意顺序合并时在 `docs/progress/kl1h.md` 上反复冲突。

## 2026-11-30

- 完成 #77 本机环境验收：修复 WSL 安装，使用 Docker Desktop 4.100.1 / Engine 29.9.3（WSL2）启动 MySQL 8.0.39 与 Redis 7-alpine。
- 从干净 Compose 数据卷复验：`hello-world` 成功，MySQL / Redis 均 healthy；`ngram_token_size=2`、`innodb_ft_enable_stopword=OFF`，`ft_doc(title, body_text)` 为 FULLTEXT。
- 中文全文检索实测：双字“跳表”命中 `question_id=999999`，单字“表”和不存在关键词“量子计算”均零行；测试数据清理成功，relevance 为 **0.1812381148338318**。
- 任务卡示例字段 `tags/updated_at` 与真实表结构不一致，测试数据改用迁移中的 `tag_count/last_activity_at`，检索语义不变；relevance 阶段增加一条不相关对照文档并在查询后删除。
- 证据保存至 `docs/交付记录/kl1h/T4-ENV-docker-env/`：4 张真实 PowerShell 窗口 PNG 与完整终端输出；未修改任何 `.java`、既有测试或断言。
- 验收后已执行 `docker compose -f deploy/docker-compose.yml down -v` 重置命名卷，并复查确认卷与容器均为空，避免手工建表与 Flyway 的 schema history 冲突。

## 2026-11-29

- 完成 #66（T4-07）`SearchIndexProjector` 全部 10 个方法：
  - `firstTime` 改为真实幂等语义：`processed.markProcessed(e.eventId(), CONSUMER)`，首次返回 `true`。
  - 9 个监听器逐个实现：提问 `insert`、编辑 `updateText`、回答 `adjustAnswerCount(+1)`、采纳 `markAccepted`、删除问题 `markDeleted`、问题投票 `adjustScore(newValue - oldValue)`、悬赏开启 / 结算 / 关闭 `setBountyOpen`。
  - 回答的投票不影响问题排序；回答删除只减回答计数、不标记删除问题。
- 新增 `SearchIndexProjectorTest` **11 个用例** + `fake/DiscoveryTestFixtures`（`RecordingIndex` / `InMemoryProcessed`），覆盖 6 个必测场景与投票 / 悬赏 / 幂等扩展。
- 验证：`co-discovery-application` **11/11**、`ArchitectureTest` **1/1**，均 `BUILD SUCCESS`。
- 完成 #67（T4-08）通知闭环共 13 个方法：
  - `NotificationProjector` 6 个监听器：回答 → 问题作者、采纳 → 回答者、教师认证 → 回答者、@提及 → 被提及者、悬赏结算 → 获奖者、徽章 → 获得者。
  - 三条规则落地：自己操作自己不通知；@提醒只提醒被提及者且每条评论最多 5 人（`MentionParser.MAX_MENTIONS`）；昵称查不到时用「某同学」占位。
  - 幂等用 `notifications.exists(eventId, recipientId)` 判重，与表唯一键 `(source_event_id, recipient_id)` 对齐。
  - `notify` 统一封装「判重 + `Notification.create` + 落库」，6 个监听器共用；另有 `name` / `questionLink` 两个私有辅助，合计 3 个。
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
