# 项目进度总览

> **维护人：只有 PO 修改这一页**，其他人只读。
> 最后更新：2026-12-09
> 各成员的细节在 `docs/progress/<GitHub用户名>.md`，本页只做汇总。如果用户还没告诉你他的 github 用户名，让他告诉你（强制他保证正确）。
> 规则见 `docs/progress/README.md`（你作为 AI 必须认真读）。

## 当前阶段

**第 6 批 · Sprint 5 · 🟡 排卡完成、未开工（15 张卡全部在 `Ready`，0 张完成）**

> 里程碑口径：`Sprint 1`–`Sprint 4` 已于 2026-12-04 全部关闭；**2026-12-09 新建 `Sprint 5`（due 2026-12-17，目标版本 v1.1.0）**，15 张卡见下方「Sprint 5 的 15 张卡」。批次 5 的 `#69` 已随 PR #108 合并关闭，`#70` / `#71` 已移入 `Sprint 5`。

- 批次 1/2/3/4 均已关闭（2026-11-09 / 2026-11-15 / 2026-11-18 / 2026-12-04）
- **四个限界上下文的 TODO 已全部归零**（`git grep 'Exception(.TODO' -- 'backend/*.java'` 返回空），含 Discovery 的 22 个方法（7 个 `DiscoveryQueryService`/`NotificationService` + 15 个空监听器）
- **CI 全量执行 346 个单元测试 + 3 个集成测试**，不再有模块白名单；`co-discovery-*` 与 `co-identity-application` 的测试首次进入 CI（**12-03 当时是 153 个；现在这四个模块已涨到 193 个**：63 + 80 + 28 + 22）
- **集成测试真的跑起来了**：Testcontainers 1.20.6 → 1.21.4 + `@MockitoBean SessionRevoker`（PR #102），artifact 为 `tests=3 errors=0 failures=0`
- 剩余工作不是「补实现」，而是交付物：`#69` 发布 v1.0.0（进行中）、`#71` 答辩物料、`#72` Scrum 记录（已完成）、`#75` ADR-011（已完成）
- **`#70` Grafana 建议砍掉**：属可选增强，截止前不排

## 2026-12-09 事件记录

- **v1.0.0 已发布**：tag `v1.0.0` → `21cebb2`，GitHub Release 上线（2026-12-09T01:01:16Z）。`origin/main` 与 `origin/develop` 内容完全一致（`git diff` 无输出），open PR = 0。
- **新建 Milestone `Sprint 5`**（due 2026-12-17，目标版本 v1.1.0），14 张新卡 `#110`–`#123` 全部挂入；`#70`（Grafana）与 `#71`（答辩物料）从 `Sprint 4` 移入并改标题。**当前 open Issue = 15 张，全部在 `Sprint 5`**；看板 15 张卡全部在 `Ready` 列。
- **每张卡都插了「开工前必做」段落**：13 张成员卡含 A 版拖卡规则 + 分支同步 + 放开用 AI；PO 自己的 `#71` / `#123` 只有分支同步 + 完成三步（不含拖卡段与 AI 段）。
- **拖卡规则已确认并写进卡里**：开工前 `Ready → 进行中`（手动）；PR 提交后 `进行中 → 待评审`（**必须手动，GitHub 不会自动做**）；PR 合并后 `→ 完成`（自动）。依据：看板的 `Pull request linked to issue` 自动化只会设成「进行中」。
- **测试与覆盖率基线**：346 单元测试 + 3 集成测试全绿；覆盖率 identity 77.86% / qa 88.26% / reputation 71.95% / discovery 95.88%。

### Sprint 5 的 15 张卡

| Issue | 标题 | 负责人 | 依赖 |
| --- | --- | --- | --- |
| #110 | [S5-01] 课程页：浏览课程列表 + 加入课程（PB-05） | Tourbillion-ANG | 无（后端 `CourseController` 6 个端点已就绪，只差前端） |
| #111 | [S5-02] 前端补齐编辑入口：编辑问题 + 编辑回答（PB-12） | Tourbillion-ANG | 无 |
| #112 | [S5-03] 前端补齐删除入口：删除回答（PB-13） | Tourbillion-ANG | ⬅️ #120 |
| #113 | [S5-04] 通知页：单条标记已读 | Tourbillion-ANG | 无 |
| #114 | [S5-05] 搜索页：补「仅看悬赏」筛选（PB-31） | Tourbillion-ANG | 无 |
| #118 | [S5-09] 前端补齐删除入口：删除评论 | Tourbillion-ANG | ⬅️ #116 |
| #119 | [S5-10] 前端补齐删除入口：删除通知 | Tourbillion-ANG | ⬅️ #117 |
| #121 | [S5-12] 前端视觉体系升级：设计令牌 + 组件层 + 页面重排 + 响应式 | Tourbillion-ANG | 无 |
| #115 | [S5-06] 管理页：禁用违规账号（PB-40） | qwerbnmv | 无 |
| #116 | [S5-07] 评论软删除（后端全栈：迁移 + 领域 + 服务 + 接口 + 测试） | qwerbnmv | 无（#118 的前置） |
| #70 | [S5-13] Grafana 面板：发件箱积压 / 死信 / 对账不一致（PB-44） | qwerbnmv | 无 |
| #117 | [S5-08] 通知软删除（后端全栈：迁移 + 领域 + 服务 + 接口 + 测试） | kl1h | 无（#119 的前置） |
| #120 | [S5-11] `AnswerView` 增加 `canDelete` 字段 | kl1h | 无（#112 的前置） |
| #71 | [S5-15] 答辩物料：15 分钟 PPT + ≤5 分钟演示视频 | Bugmageddon | 无 |
| #123 | [S5-14] 个人总结 ×4 + sprint-4 补完 + sprint-5 记录 | Bugmageddon | 无 |

> **依赖链**：`#116 → #118`（先有后端评论删除，才做前端入口）、`#117 → #119`（同上，通知）、`#120 → #112`（先给 `AnswerView` 加 `canDelete`，前端才知道能不能显示删除按钮）。
> **风险**：`Tourbillion-ANG` 名下 8 张卡占一半以上。第一道线 12-11——`#110` 若无 PR 按 `AGENTS.local.md` 第 1 节关 Issue 并移出 Milestone。若 12-14 进度不足，`#121` 视觉升级（4 个 PR）可砍到只做首页 + 详情页。

## 2026-12-08 事件记录

- **全部代码卡已合并，代码 PR 归零**：54 个 PR 已合入 `develop`（`4ee55bd`，PR #107 于 12-08 合并），open Issue 只剩 `#71`（答辩物料）与 `#70`（Grafana）。PR #105（发布报告三份）、#106（README v1.0.0）于 12-07 合并。**当前 open 的 PR 有两个**：#108（`Release: v1.0.0`，`develop → main`）与 #109（本文档修正，`→ develop`），均 `mergeable=MERGEABLE`，各待 1 名非作者 approve。**合并顺序：#109 先合，再重新数一遍提交/文件/PR，用最终值刷新 #108 正文与 Release Notes，最后才合 #108**——否则 Release 页面会带着旧数字发布。
- **发布分支已就位**：`develop` 领先 `main` **199 个提交**、**261 个文件**（`+20038 / −484`）；`git merge-base --is-ancestor origin/main origin/develop` 为真，可无冲突快进合并。
- **CI 统计已全量重算**（`docs/reports/ci-history.md`）：198 次 run、179 成功 / 15 失败 / 4 取消 = **90.4%**；按 Sprint 为 S0 66.7% / S1 100% / S2 97.4% / S3 96.6% / S4 88.8%。**同时更正了旧版报告的两处错误**：①4 次取消全部发生在 `develop` 的 push 上（PR 合并触发），不是旧版写的「三个特性分支快速连续推送」；②`SPRINT_MODULES` 白名单最终只有 **6 个**模块，不是 7 个。
- **`AGENTS.md` 已按实测重写**：此前提交的版本（`f12cef2`，PR #88）已严重过期——仍写「剩 14 处 TODO」「5 个测试为红」「错误码表尚未建立」「144 个单元测试」「6 个前端页面」，**与实际全部不符**。本次改为实测口径：0 处 TODO / 346 单元测试 + 3 集成测试 / 62 个业务码 90 处抛出点 / **9 个页面** / 覆盖率门禁 0.70（实测 identity 77.86% / qa 88.26% / reputation 71.95% / discovery 95.88%）；§13 的「空监听器」段落改为历史说明；截止日由 `12-05` 更正为 **`12-17`**（`AGENTS.local.md` 记录的实际延期）。
- **新增 `docs/release-notes/v1.0.0.md`**：Release 正文源文件，含新功能 / 已知问题（14 条）/ 部署步骤 / 文档索引 / 测试与质量五节。已知问题里明确写了「合并门禁尚未启用」「`co-reputation-domain` 覆盖率只高 1.95 个百分点」「首次容器构建 22 分 40 秒」「后端版本号仍是 `0.1.0-SNAPSHOT`」等，不藏问题。
- **版本号不一致（待定）**：`backend/pom.xml:16` 是 `0.1.0-SNAPSHOT`（27 个子模块引用），`frontend/package.json` 是 `1.0.0`。`v1.0.0` 目前只是 Git tag 的规划，**不代表 Maven 构件版本**。

## 2026-12-04 事件记录

- **质量门禁收口（`#91`，取代 `#68`，PR #103）**：`#68` 于 2026-11-21 被 PR #81 误关（只做了六条验收里的第 5 条就写了 `Closes #68`），未完成的三步由 `#91` 承接，**本卡取代 `#68`**。`#68` 保持关闭状态，不再重开。
- **CI 白名单已删除（PR #99）**：`ci.yml` 里的 `SPRINT_MODULES` 移除，阶段 2/4 改全量 `mvn test`。此前 `co-discovery-application`（68 个）、`co-discovery-domain`（63 个）、`co-identity-application`（22 个）共 **153 个测试从未在 CI 上执行过**；改后 CI 实跑 **306 个单元测试**。同时 `DiscoveryQueryService` / `NotificationService` 落地，**全仓 TODO 归零**。
- **领域层覆盖率门禁启用（PR #103）**：`backend/pom.xml` 的 `domain.coverage.minimum` 由 `0` 提为 **`0.70`**，四个 `*-domain` 模块都引用该属性。实测行覆盖：`co-qa-domain` 0.8826、`co-discovery-domain` 0.9588、`co-identity-domain` 0.7786、`co-reputation-domain` 0.7195（余量最薄，见 `docs/tech-debt.md` A11）。
- **集成测试变「步骤级硬失败」（PR #103）**：`continue-on-error: true`、`if: github.event_name == 'push'`、无效的 `-Dsurefire.skip=true` 三处一并删除，改为完整 `mvn verify`。集成测试此前在 PR 阶段**根本不执行**，且在 `develop` 上一直是假绿（artifact 里 `tests=1 errors=1`，Testcontainers 从未起来）；根因由 PR #102 修掉，现在 PR 上真跑且 artifact 为 `tests=3 errors=0 failures=0`。
- **三次反向验证已完成（`#91` 验收第 4 条）**：单元测试（run `47315622452`）、覆盖率（`47316939231`）、集成测试（`47317963495`）逐个改坏 → 确认变红 → 还原 → 确认变绿，最终 run `47319150718` 五步全绿，`git diff` 为空。
- ⚠️ **口径说明**：`protect-develop` 规则集目前只有 `deletion` / `non_fast_forward` / `pull_request` 三条规则，`required_status_checks` 为空。所以上述门禁是「**CI 会红**」，**不是「红了就合不了」**——合并门禁尚未启用。答辩与文档里请按这个口径说。

### 2026-11-18 事件记录

- **Reputation 上下文 4 张卡全部合并**：#45（`ReputationAccount` + `ReputationRulebook`，PR #52）、#46（徽章 + 5 个事件处理器真正记账，PR #53）、#47（`Bounty` + `BountyService` 悬赏闭环，PR #54）、#48（声誉查询 + 排行榜 + 对账，PR #55）
- **`REP-*` 错误码对齐指导书 §3.7**：`Bounty` 6 处改号（`REP-3002`→`REP-3001`、自造的 `REP-1007/1008/1009/1010`→`REP-1003/1004/1001/1005`、`REP-2001`→`REP-2002`），`ReputationQueryService` 的 `REP-3001`→`REP-3002`；`BountyService.open` 补「该问题已有进行中的悬赏」检查（`REP-2001`）
- **`co-reputation` 纳入 CI 门禁**（本卡）：`.github/workflows/ci.yml` 的 `SPRINT_MODULES` 追加 `co-reputation/co-reputation-domain` 与 `co-reputation/co-reputation-application`。此前这 42 个测试在 CI 里**一次都没跑过**
- **A8 技术债已关闭**：`VoteService.resolve` 补 `isDeleted()` 判断并抛 `QA-1021`，放行撤销减分路径（PR #53）
- **`co-qa-application` 测试从 35 涨到 37**：新增 `cannotVoteOnDeletedQuestion` / `canRevokeVoteOnDeletedQuestion`

### 2026-11-14 事件记录

- **Q&A 应用层 TODO 归零**：`QaQueryApiImpl.findQuestion` 与 `CommentService.post` 由 PR #39 落地（谢守航），合并提交 `650dd25`，Issue #29 自动关闭
- **批次 2 七张卡已合并**：#24（监听器空实现，PR #40）、#25（`QuestionCommandService`，PR #36）、#26（`VoteService`，PR #37）、#27（`AnswerCommandService`，PR #33）、#28（`QuestionQueryService`，PR #38）、#29（`CommentService` + `QaQueryApiImpl`，PR #39）、#30（CI 门禁，本卡）；`#31` 的 PR #41 待合并、`#32` 未开工
- **`co-qa-application` 纳入 CI 门禁**：`.github/workflows/ci.yml` 的 `SPRINT_MODULES` 追加 `co-qa/co-qa-application`，此前该模块 35 个测试 CI 根本不跑
- **谢守航自行合并 PR #43**（`QA-1010`/`QA-1011` 撞号修复）：技术上不违规（已有 1 名非作者批准），但惯例应由评审人合并；他在后续 PR #39 中主动注明「本人不自行合并」

### 2026-11-12 事件记录

- **CI 停摆已修复**：11-12 起所有 job 秒挂（`steps=0`，注释 `The job was not started because recent account payments have failed...`），原因是组织额度/账单，不是代码问题。仓库从 private 改为 **public** 后 CI 恢复（`run 43141289402` attempt 3：后端 58 秒 / 前端 20 秒 / 进度检查 6 秒，全部 success）
- **#27 已合并**：PR #33（谢守航）评审通过并合并，合并提交 `cdb2b2c`，Issue #27 由 PR 自动关闭。`AnswerCommandService` 7 个方法全部落地，Q&A 应用层剩余 11 个
- **Issue 事实性错误已修正**：#24（补充 23 处 = 20 个 `@EventListener` + 3 个私有辅助）、#28（`JdbcQaReadModel` 真实路径在 `infrastructure/query/` 而非 `persistence/`）、#31（discovery SQL 真实路径、`deleted_at` 只有 2 个字段而非 5 处、`@ArchTest` 是 8 个而非 10 个；ADR-006 标题改为「问题与回答软删除，投票撤销即删除」）

## 批次与门禁

| 批次 | 解锁条件 | 状态 |
| --- | --- | --- |
| 1 | 无（现在就能开） | ✅ 已完成（2026-11-09） |
| 2 | Q&A 领域测试全绿 | ✅ 已完成（2026-11-15，9/9 张卡） |
| 3 | 应用层测试绿 | ✅ 已完成（2026-11-18）：#45–#51 与 #32 全部合并 |
| 4 | Q&A 闭环可演示 | ✅ 已完成（2026-12-04）：Discovery 22 个方法落地，全仓 TODO 归零，CI 全量 346 测试 + 3 集成测试全绿 |
| 5 | 端到端可跑 | 🟡 进行中：门禁已达成，剩交付物（`#69` 发布 / `#71` 答辩物料） |

## 成员进度

| 成员 | 当前任务 | 状态 | 详见 |
| --- | --- | --- | --- |
| PO（Bugmageddon） | `#69` v1.0.0 发布 | 🟡 进行中：验收 1/2/3 已完成，发布 PR #108 已开，待 approve 后合并打 tag | `docs/progress/bugmageddon.md` |
| 代一鸣（qwerbnmv） | 技术兜底 / 评审 | ✅ 核心领域全部合并（PR #52 / #53 / #99 / #102 / #104） | `docs/progress/qwerbnmv.md` |
| 谢守航（kl1h） | Discovery 应用层 | ✅ 全部合并（PR #93 / #94 / #95） | `docs/progress/kl1h.md` |
| 王子昂（Tourbillion-ANG） | `#72` Scrum 记录 / `#75` ADR-011 | ✅ 两张均已合并（PR #100 / #98） | `docs/progress/tourbillion-ang.md` |

> **每人同时只做 1 张**，做完自己从 `Ready` 拉下一张。开工前必须把卡片拖到 `进行中`。

### Sprint 3 的 8 张卡

| Issue | 标题 | 负责人 | 状态 |
| --- | --- | --- | --- |
| #45 | [T3-01] `ReputationAccount` 7 个方法 + `ReputationRulebook` 4 个方法 | qwerbnmv | ✅ PR #52 |
| #46 | [T3-02] 徽章与学期键 5 个方法 + 5 个事件处理器真正记账 | qwerbnmv | ✅ PR #53 |
| #47 | [T3-03] `Bounty` 5 个方法 + `BountyService` 5 个方法（悬赏闭环） | kl1h | ✅ PR #54 |
| #48 | [T3-04] 声誉查询 4 个 + 排行榜 2 个 + 每日对账 1 个 | kl1h | ✅ PR #55 |
| #49 | [T3-05] CI 纳入 `co-reputation` 门禁 + 领域覆盖率试点 | Bugmageddon | ✅ 已合并（PR #103 覆盖率 0.70） |
| #50 | [T3-06] 前端联调验收：排行榜 / 悬赏对话框 + 补齐声誉页 | Bugmageddon | ✅ 已合并（PR #50） |
| #51 | [T3-08] 声誉演示脚本 + ADR-010（悬赏积分与声誉分离） | Tourbillion-ANG | ✅ 已合并 |
| #32 | [T3-07] 错误码中文对照表（60 条） | Tourbillion-ANG | ✅ 已合并（实际 62 个业务码） |

### Sprint 2 的 9 张卡（已归档）

| Issue | 标题 | 负责人 | 状态 |
| --- | --- | --- | --- |
| #24 | [T2-00] 三个下游监听器改空实现（23 个方法） | qwerbnmv | ✅ PR #40 |
| #25 | [T2-01] QuestionCommandService：4 个方法 + 新增测试 | qwerbnmv | ✅ PR #36 |
| #26 | [T2-02] VoteService：投票 / 改投 / 撤销 | qwerbnmv | ✅ PR #37 |
| #27 | [T2-03] AnswerCommandService：7 个方法 | kl1h | ✅ PR #33 |
| #28 | [T2-04] QuestionQueryService：3 个查询方法 + 新增测试 | kl1h | ✅ PR #38 |
| #29 | [T2-05] CommentService + QaQueryApiImpl：2 个方法 + 新增测试 | kl1h | ✅ PR #39 |
| #30 | [T2-06] CI 纳入 co-qa-application 门禁 + 更新进度 | Bugmageddon | ✅ PR #44 |
| #31 | [T2-07] 补写 4 篇缺失 ADR（001/003/005/006） | Tourbillion-ANG | ✅ PR #41 |
| #32 | [T2-08] 错误码中文对照表 → 已挪到 Sprint 3 | Tourbillion-ANG | ➡️ #T3-07 |

## 已完成

### 批次 1（2026-11-09 关闭）

- 仓库初始化，`main` / `develop` 就位，历史清理完毕
- 默认分支改为 `develop`；`main` / `develop` 分支保护已开（禁直推、禁强推）
- 进度看板建立（本页 + 各成员页）
- CI 改为渐进式质量门禁（ADR-009）
- 项目看板：https://github.com/orgs/hbuas-se-2026fall/projects/23
- 批次 1 的 10 张任务卡已建（#4–#13）
- **Q&A 领域层 6 个类全部实现**，`co-qa-domain` **53/53** 测试全绿（#4–#8 已合并）
- **CI 覆盖范围加入 `co-qa/co-qa-domain`**：领域层改坏会立刻红灯
- 统一语言词汇表（23 个术语，#22）
- 领域层边界测试 7 类边界钉死（#23）

### 批次 2（2026-11-15 关闭）

- **Q&A 应用层 18 个方法全部实现**：`QuestionCommandService`(4) / `VoteService`(2) / `AnswerCommandService`(7) / `QuestionQueryService`(3) / `CommentService`(1) / `QaQueryApiImpl`(1)
- **`co-qa-application` 测试从 4 个涨到 35 个，全绿**：`AnswerAndVoteServiceTest`(5) / `CommentServiceTest`(5) / `QuestionCommandServiceTest`(8) / `VoteServiceTest`(5) / `QaQueryApiImplTest`(3) / `QuestionQueryServiceTest`(9)
- **三个下游监听器改空实现**（`ReputationEventHandlers` / `NotificationProjector` / `SearchIndexProjector`，23 处），解除事件链阻塞
- **CI 门禁扩大到 `co-qa-application`**
- **4 篇缺失 ADR 补齐**（001 模块化单体 / 003 服务端会话 / 005 中文全文检索 / 006 软删除），`docs/adr/` 9 条索引不再有死链
- **统一错误码**：`AnswerCommandService` 的 `QA-1010`/`QA-1011` 撞号改为 `QA-4001`/`QA-4002`（PR #43）

### 批次 3（2026-11-18 主体完成）

- **Reputation 上下文 34 个 TODO 全部清零**：`ReputationAccount`(7) / `ReputationRulebook`(4) / `BadgePolicy`(2) / `AcademicTerm`(3) / `Bounty`(5) / `BadgeService`(1) / `BountyService`(5) / `LeaderboardService`(2) / `ReconciliationService`(1) / `ReputationApiImpl`(2) / `ReputationQueryService`(2) / `ReputationEventHandlers`(5 个监听器从空实现改为真正记账)
- **`co-reputation` 测试从 0 涨到 42 个，全绿**：`ReputationRulebookTest`(9) / `BountyAndAccountTest`(6) / `BountyServiceTest`(5) / `ReputationEventHandlersTest`(14) / `ReputationReadServicesTest`(8)
- **悬赏闭环打通**：发起冻结积分 → 采纳结算 → 到期退款，事件与账本唯一键共同保证幂等
- **`REP-*` 错误码 11 个全部对齐指导书 §3.7**
- **CI 门禁扩大到 `co-reputation-domain` + `co-reputation-application`**
- **A8 技术债关闭**：已删除内容拒绝新投票（`QA-1021`），放行撤销减分路径

### 批次 4（2026-12-04 关闭）

- **Discovery 22 个方法全部落地**：`DiscoveryQueryService.search` / `related`（PR #61）、`NotificationService` 5 个方法（PR #94）、`SearchIndexProjector` 9 个监听器（PR #93）、`NotificationProjector` 6 个监听器（PR #94），**全仓 TODO 归零**
- **`co-discovery-application` 从 0 个测试涨到 80 个**，`co-discovery-interfaces` 28 个；两个模块首次进入 CI
- **CI 白名单删除**（PR #99）：`SPRINT_MODULES` 移除，改全量 `mvn test`，306 → **346 个单元测试**
- **集成测试从假绿变真跑**（PR #102 + #103）：Testcontainers 1.20.6 → 1.21.4、`@MockitoBean SessionRevoker`、删 `continue-on-error`，artifact `tests=3 errors=0 failures=0`
- **领域覆盖率门禁 0.70 启用**（PR #103）：identity 77.86% / qa 88.26% / reputation 71.95% / discovery 95.88%
- **三次反向验证**：单元测试、覆盖率、集成测试逐个改坏确认变红再还原，run `47319150718` 五步全绿
- **前端体验升级与管理页**：#63 分页/骨架屏/错误重试/Markdown 预览、#64 管理页 + 个人资料页
- **ADR-011（禁用账号会话清理）与 Scrum 记录五份**：#75、#72

### 仓库与流程

- 看板 3 个视图：`Sprint 1`（已归档）、`Sprint 2`（已归档）、`全部任务`。**Sprint 3 视图尚未创建**（API 不支持设置视图过滤器，需在网页 UI 手动新建并填 `milestone:"Sprint 3"`）
- 看板自动化已启用：新建 Issue 自动进项目 → `Ready`；Issue 关闭 → `完成`；PR 关联 → `待评审`
- 团队约定（DoR / DoD / 评审归属）已就位：`docs/team-agreement.md`

## 进行中

- **`#69` v1.0.0 发布（PO）**：六条验收里 **1/2/3/6 已完成**（`package-lock.json` 已提交、**3 个容器 `(healthy)` + `co-web` Up**（compose 未给 web 定义 healthcheck）、`docs/reports/` 三份报告、发布 PR #108 正文已写 `Closes #69`），**5 待 #108 合并后达成**，4（tag + Release）在合并后立即执行
- **`#71` 答辩物料（未开工）**：15 分钟 PPT + ≤5 分钟演示视频，截止约 12-17
- **`#70` Grafana（未开工，建议砍）**：`observability` profile 已能起 Prometheus + Grafana，仅差仪表盘配置

## 卡住的

（暂无）

## 下一步

1. **PR #108（`Release: v1.0.0`）找 1 名非作者 approve 后合并**——`mergeable=MERGEABLE`，`develop → main`，正文已写 `Closes #69`
2. **合并后打 tag** `v1.0.0` 并建 GitHub Release（正文用 `docs/release-notes/v1.0.0.md`，附 `01-deploy.png`）——这一步同时完成 `#69` 的第 4、5 条验收
3. **`#71` 答辩物料**——硬截止 12-17，需倒排（15 分钟 PPT + ≤5 分钟演示视频）
4. ~~`#69` 的第 2 条：Reopen Issue~~ → **不需要**：`#69` 当前已是 open 状态，`Closes #69` 会在 #108 合并时正常关闭它
5. ~~`#65`（SSE + 压测）建议砍掉~~ → **已完成**：PR #104 于 12-06 合并（通知红点改 SSE 实时推送 + 问题列表压测），Issue #65 已自动关闭

> ⚠️ **口径提醒**：门禁目前是「CI 会红」，不是「红了就合不了」——`protect-develop` 没有 `required_status_checks`，详见上方 2026-12-04 事件记录最后一条。
