# D5 · Git 协作与贡献报告

> 对应《CampusOverflow 团队项目答辩资料模板》模板 E（表 18 ~ 表 20）。
> 仓库：`hbuas-se-2026fall/cs2411-team04-campus-overflow`
> 统计时点：2026-12-14，`develop` HEAD = `e41c1c6`。除特别注明外，所有数字均可用文中给出的命令复现。

## 1. 仓库基本信息

| 项 | 值 | 复现方式 |
| --- | --- | --- |
| 仓库 | `hbuas-se-2026fall/cs2411-team04-campus-overflow` | — |
| 协作周期 | 2026-11-05 → 2026-12-14，共 **39 天** | 首末提交日期之差 |
| 分支 | `main`（受保护，发布分支）/ `develop`（集成分支，默认分支）/ `feat/*` `fix/*` `docs/*` `ci/*` | `git branch -r` |
| 版本标签 | `v1.0.0` = `21cebb2`（2026-12-09） | `git ls-remote origin v1.0.0` |
| 已合并 PR | **75 个** | `gh pr list --state merged --limit 200` |
| 非合并提交 | **200 个**（口径见 §4） | `git shortlog -sne --no-merges origin/develop` |
| 已关闭 Issue | **63 个**（Issue 合计 **70** 个，其中 7 个仍开） | `gh issue list --state all --limit 300` |

**规则集（Rulesets）**：本仓库不用经典分支保护，用 Rulesets。经典接口
`/repos/{owner}/{repo}/branches/main/protection` 对本仓库返回 **404**，切勿按经典路径去找。

| 规则集 | 作用分支 | 规则 | 绕过者 |
| --- | --- | --- | --- |
| `protect-main` | `refs/heads/main` | 禁止删除分支、禁止强推（non-fast-forward）、必须走 PR 且 ≥ 1 个审批 | 0 |
| `protect-develop` | `refs/heads/develop` | 同上三项，配置完全一致 | 0 |

![Rulesets：protect-main 规则集详情](screens/01-rulesets.png)

![Rulesets：protect-develop 规则集详情](screens/01b-rulesets-develop.png)

> 截图位置：**管理员**在 `Settings → Rules → Rulesets`；**非管理员**（本组成员为 write 权限）设置页看不到这一项，
> 但规则页本身可直接访问：
> `https://github.com/hbuas-se-2026fall/cs2411-team04-campus-overflow/rules/26672993`（protect-main）与
> `.../rules/26672978`（protect-develop）。
> 以上规则内容取自 `gh api repos/{owner}/{repo}/rulesets/{id}`，非人工抄录。

## 2. 分支策略

采用「**受保护主干 + 短生命周期特性分支**」模型：

- **`main` 是受保护的发布分支**，只接受达到发布条件的合并，从不直接推送。
- **`develop` 是集成分支**，也是仓库默认分支。所有工作先汇入 `develop`，再择机发布到 `main`。
- **每项任务一个分支**，命名 `feat/xxx`、`fix/xxx`、`docs/xxx`、`ci/xxx`，生命周期 ≤ 3 天。例如本报告所在分支 `docs/s5-18-d5-git-report`。

**为什么不直接推 `main` / `develop`**（依据 `AGENTS.md` §8）：

1. 直推绕过评审与 CI 门禁，任何人都可能把未验证的代码送进主干；
2. 「分支 → PR → 评审 → 合并」保证每次合入都有第二双眼睛和一条 CI 记录，出现回归时可精确定位到某个 PR；
3. 规则集（Rulesets）从平台层面强制这一流程，不依赖自觉。

## 3. 提交规范

使用 **Conventional Commits**：`<type>(<scope>): 中文简述`，`type ∈ feat | fix | test | docs | ci | chore`（`AGENTS.md` §8）。

仓库中的真实示例：

| 提交 | 信息 | 说明 |
| --- | --- | --- |
| `6723653b` | `feat(frontend): 新增课程页浏览与加入课程 (#110)` | 新功能，带 scope 与 Issue 号 |
| `adb03bc` | `fix(frontend): 补 --space-5、welcome、hover/阴影状态` | 缺陷修复 |
| `20aa300` | `docs(status): 按 12-14 实测刷新 Sprint 5 收尾数据` | 纯文档 |
| `4e7a590` | `docs: 修正错误码表 DIS-3001/DIS-4001 过期行号（#117）` | 无 scope 的简式 |

## 4. 表 19 · 成员贡献统计

| 成员 | 提交数（不含合并） | 合并的 PR 数 | 参与 Review 的 PR 数 | 有实质意见的 Review 数 | 关闭的 Issue 数 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 王子昂 Tourbillion-ANG | 68 | 23 | 17 | 1 | 20 |
| 代一鸣 qwerbnmv | 50 | 18 | 5 | 0 | 18 |
| 谢守航 kl1h | 26 | 12 | 3 | 2 | 13 |
| PO Bugmageddon | 56 | 22 | 51 | 9 | 11 |
| **合计** | **200** | **75** | — | — | **63** |

**口径说明**：

- 「提交数」用 `git shortlog -sne --no-merges origin/develop` 统计，统计时点 `develop = e41c1c6`（2026-12-14 22:04）。仓库里共有 **8 个提交身份**（`universe` / `test@local` / `wza` / `dym` 是成员在本地使用的别名），已按人归并到 4 位成员名下，合计 **200**。原始数据：`universe` 41 / `qwerbnmv` 37 / `Tourbillion-ANG` 36 / `wza` 32 / `kl1h` 26 / `Bugmageddon` 15 / `test` 10 / `dym` 3；归并关系：
  - 王子昂 = `Tourbillion-ANG` 36 + `wza` 32 = **68**
  - 代一鸣 = `qwerbnmv` 37 + `test` 10 + `dym` 3 = **50**（`test@local` 的 10 条正是 `#24`/`#25`/`#26` 的 Q&A 实现）
  - 谢守航 = `kl1h` **26**
  - PO = `universe` 41 + `Bugmageddon` 15 = **56**
- 「有实质意见的 Review」定义为**评审正文 > 200 字符**（本报告所有「字符数」均按 `body.length` 计，汉字与标点各计 1）。
- 「参与 Review 的 PR 数」按 PR 去重：同一人在同一 PR 上多次评审只计 1 个。

> **口径勘误**：任务卡初始给定的合计 165 是建卡时未 `git fetch` 的旧快照，已弃用；本表全部采用 `e41c1c6` 上的实测值 200。复现：`git shortlog -sne --no-merges origin/develop`。

## 5. 表 20 · Code Review 示例

两个示例的评审人均为 **谢守航（kl1h）**，分别覆盖「评审后作者修改再复审通过」与「Approve 附非阻断建议」两种形态。

| PR | 作者 | 评审人 | 评审意见摘要 | 作者的修改 | 修改提交 |
| --- | --- | --- | --- | --- | --- |
| [#125](https://github.com/hbuas-se-2026fall/cs2411-team04-campus-overflow/pull/125) 课程页浏览与加入课程（#110） | 王子昂 | kl1h | 复审时逐项核对：卡面第 3 条已改为「前端兜底后端 409 ID-2005；后端幂等改造见 tech-debt A13」；`docs/tech-debt.md` 新增 A13，描述与后端实际行为一致；PR Labels（`ctx:frontend`、`ctx:identity`）与 Milestone（Sprint 5）补齐；CI 全绿（后端 2m5s、前端 19s、进度检查 5s）。另留 3 条非阻断项：`api.myCourses` 未使用、成员数 N+1 请求、tab 缺 `aria-controls` | 按评审补齐 Labels / Milestone，改写卡面第 3 条，并在 `docs/tech-debt.md` 新增 A13「课程 join 非幂等」技术债 | `642ed05a` `docs: 记录课程 join 非幂等技术债 (#110)` |
| [#128](https://github.com/hbuas-se-2026fall/cs2411-team04-campus-overflow/pull/128) 编辑问题与回答（#111） | 王子昂 | kl1h | 评审正文 **1350 字符（455 个汉字）**，结论 Approve。核对通过：`api.editQuestion` / `api.editAnswer` 对接 `PUT /v1/questions/{id}`、`PUT /v1/answers/{id}`；权限直接用后端 `permissions.canEdit` 而非前端自判；PUT 整体替换且编辑态预填原始 Markdown；保存后重新 `load()`；Markdown 预览用 `React.lazy` 避免主 chunk 膨胀。提出 2 条非阻断问题：① 问题与回答两种编辑态可同时打开且共享 `saving` / `editError`；② 保存成功但刷新失败时错误不可见（`error` 仅在 `!q` 分支渲染）。另建议前端提前拦截空标题 / 空标签 | 评审结论为 Approve，两条问题均为非阻断、留待后续处理，本 PR 无后续修改提交 | —（无后续提交，建议项转入后续迭代） |

评审原文可用以下命令复核：

```bash
gh pr view 125 --repo hbuas-se-2026fall/cs2411-team04-campus-overflow --json reviews,commits
gh pr view 128 --repo hbuas-se-2026fall/cs2411-team04-campus-overflow --json reviews,commits
```

## 6. 提交时间分布

![Insights · Contributors](screens/02-insights-contributors.png)

![Insights · Commits（提交频次）](screens/03-insights-commit-activity.png)

（GitHub `Insights → Contributors` 与 `Insights → Commits`（提交频次，原 Commit activity）两张截图。）

> **图与表 19 的口径差异**：Contributors 图里代一鸣显示 **40**，与表 19 的 **50** 并存是两条统计口径不同、非数据错误。图按 GitHub 账号归因，只计入「提交 author 邮箱 == 账号已验证邮箱」的提交；代一鸣名下 `test@local`（占位邮箱，未绑定任何账号）的 10 条在图里不计入，故图为 `qwerbnmv 37 + dym 3 = 40`，表为 `37 + 10 + 3 = 50`。复现：`git log origin/develop --no-merges --format='%ae %an' | sort | uniq -c`。

**按周统计**（与上图同一口径：GitHub Insights 按**周日**为周首，合计 200）：

| 周（起，周日） | 11-01 | 11-08 | 11-15 | 11-22 | 11-29 | 12-06 | 12-13 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 提交数 | 13 | 40 | 27 | 17 | 28 | **41** | 34 |

复现：`gh api repos/hbuas-se-2026fall/cs2411-team04-campus-overflow/stats/commit_activity`（返回每周 `total`，合计 200）。

> 若用 `git log` 按周一为周首重算，各周数字会不同（同一批提交被切到不同桶），属分桶边界差异，**总量恒为 200**；对外统一采用与截图一致的 GitHub 口径。

**提交是否均衡**（如实描述，不美化）：

- 分布**不均衡，且末段集中**：**12-06 当周 41 个为全程单周最高峰，占全部 20.5%**；11-29 起的三周合计 103 个，占 **51.5%**。
- 峰值主要来自 `#121` 前端视觉体系升级拆出的 5 个顺序 PR（`#139`–`#144`），在 12-12 前后集中提交；`#112`–`#119` 等前端补全卡同期落地，叠加放大了该周提交量。
- 前半程（11-08 至 11-22）呈递减趋势（40 → 27 → 17），对应后端四个限界上下文实现收尾、转入集成测试与文档阶段；11-29 起回升，进入 Sprint 5 交付期。
- 末段集中的结构性原因：`#121` 被拆成 5 个**堆叠** PR（PR1 设计令牌 → PR5 最终树同步），后者必须等前者合并后才能提交，客观上把工作量压到最后两周。

## 7. 协作问题复盘

### 7.1 `#77` 被手动关闭，看板卡片卡在「待评审」（流程事故，责任人：kl1h）

- **事实**：2026-11-30 06:42，我在 PR #95 尚未合并时**手动关闭了 Issue `#77`**（Docker 环境统一）。这违反了 `AGENTS.md` §8「Issue 只能由 PR 合并自动关闭」。
- **后果**：手动关闭提前消耗了看板的 `Item closed → 完成` 自动化事件，PR #95 之后合并时不会再触发状态流转，卡片永远卡在「待评审」，需要人工介入才能纠正。
- **补救**：PO（Bugmageddon）于 2026-11-30 07:33 与 2026-12-01 10:49 两次手动调整看板卡片状态，把卡片归位（证据：`#77` 的 timeline 中 `project_v2_item_status_changed` 事件）。
- **教训**：Issue 的生命周期必须交给 `Closes #N` + PR 合并驱动，任何人不手动关 Issue；确需关闭的例外（范围裁剪 / 重复 / 超时）必须先写明原因。此后团队未再发生同类问题。

### 7.2 PR #93 评审发现搜索投影计数缺陷（评审创造价值的正面案例）

- **事实**：`#66`（PR #93）中 `SearchIndexProjector.on(ContentDeletedEvent)` 在 `targetType != QUESTION` 时直接返回，导致**回答被删除时搜索索引的 `answer_count` 只增不减**。
- **影响**：`answer_count` 同时参与「未回答」筛选（`answer_count = 0`）与热度排序（第二关键字 `answer_count DESC`），计数失真会同时让筛选失效、排序失真；而 Q&A 侧 `AnswerCommandService.delete` 已经减过计数，搜索投影这份副本不同步就造成同一份数据两处不一致。
- **评审与修改**：PO 给出 **4796 字符（1188 个汉字）** 的评审意见（`CHANGES_REQUESTED`）；作者（kl1h）补了 1 行实现（改为 `index.adjustAnswerCount(e.questionId(), -1, e.occurredAt())`）+ 1 条测试 `deletedAnswerDecrementsAnswerCount`，并刻意让 `deleted()` 构造器中 `targetId` 与 `questionId` 取不同值，防止「误用 targetId」测不出来。
- **教训**：跨上下文的冗余副本必须成对维护；测试夹具要让关键字段取值可区分，否则断言会通过而缺陷仍在。
