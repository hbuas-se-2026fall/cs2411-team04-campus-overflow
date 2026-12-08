# CI 历史与通过率报告（T4-10 / v1.0.0 发布）

> 本报告对应 Issue `#69`（T4-10 一键部署与 v1.0.0 发布）验收标准第 3 条。
> 采集时间：2026-12-06 首次采集，**2026-12-08 全量重算**（本版数字以此为准）
> 数据来源：`gh run list --limit 500 --json databaseId,conclusion,createdAt,headBranch,event`（`hbuas-se-2026fall/cs2411-team04-campus-overflow`），共 **198 次** workflow run，全部属于同一个 workflow `CI`
> 统计口径：按 `createdAt` 的 **UTC 日期**归入 Sprint（不做时区转换，与 `gh run list --json createdAt` 的原始值一致，任何人重跑都得到同一结果）；`cancelled` 单列，不计入失败
> 与 12-06 版的口径差异：旧版按本地时区归桶，导致 11-08/11-09、11-14/11-15 两个边界日的 run 归属不同。本次统一为 UTC 后，Sprint 0 由 19 次变 21 次、Sprint 1 由 20 次变 18 次（边界日挪动），**总数与通过率结论不变**。

## 一、结论速览

| 指标 | 数值 |
| --- | ---: |
| workflow run 总数 | **198** |
| 成功 | **179** |
| 失败 | **15** |
| 取消 | **4** |
| **整体通过率** | **90.4%** |

若只统计项目正式开发期（2026-11-05 及之后，排除 10-27 建仓探路的 2 次）：**196 次，成功 177，失败 15，取消 4，通过率 90.3%**。

Sprint 4 的通过率（88.8%）低于 Sprint 1–3，但**其中 3 次失败是 PR #103 故意改坏代码做的反向验证**，不是真实故障。剔除这 3 次后，Sprint 4 的真实通过率是 **91.9%**（79 / 86）。

## 二、按 Sprint 的通过率

| Sprint | 时间窗口 | 总数 | 成功 | 失败 | 取消 | 通过率 |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Sprint 0 | 11-05 → 11-08 | 21 | 14 | 7 | 0 | **66.7%** |
| Sprint 1 | 11-09 → 11-10 | 18 | 18 | 0 | 0 | **100%** |
| Sprint 2 | 11-11 → 11-14 | 39 | 38 | 1 | 0 | **97.4%** |
| Sprint 3 | 11-15 → 11-18 | 29 | 28 | 1 | 0 | **96.6%** |
| Sprint 4 | 11-19 → 12-08 | 89 | 79 | 6 | 4 | **88.8%** |
| **Sprint 0–4 合计** | 11-05 → 12-08 | **196** | **177** | **15** | **4** | **90.3%** |
| 建仓探路（10-27） | — | 2 | 2 | 0 | 0 | 100% |
| **全部** | 10-27 → 12-08 | **198** | **179** | **15** | **4** | **90.4%** |

### 怎么读这条曲线

**Sprint 0 的 66.7% 不是配置问题，是代码没写完。** 7 次失败里 6 次是同一个原因：起始代码（`0128278`）里有 107 处 `UnsupportedOperationException("TODO")`，CI 一跑到 `co-qa-domain` 就红（run `41997995940`：`Tests run: 18, Failures: 2, Errors: 13`）。剩下 1 次是进度文件检查脚本自身的调试。**这是 CI 最诚实的一段时间。**

**Sprint 1–3 的 96%–100% 不代表代码质量高，而是门禁范围窄。** 那三个 Sprint 的 `ci.yml` 里有 `SPRINT_MODULES` 白名单，Sprint 1 只跑 2 个模块、Sprint 2 跑到 4 个、Sprint 3 才到 6 个（见第五节逐提交明细）。`co-identity-application`、`co-discovery-application`、`co-discovery-domain` 的测试在这期间一次都没进过 CI。绿灯只覆盖了「白名单里的那部分」。

**Sprint 4 的 88.8% 反而更可信**，因为：

1. PR #99 删掉了白名单，改为全量运行——分母变大了，红灯的机会自然变多；
2. 集成测试从「假绿」变成真跑（见 `test-summary.md` 第三节），它一旦真跑就可能真红；
3. 6 次失败里有 3 次是 PR #103 的**故意改坏**，用于验证门禁真的会红。

## 三、15 次失败逐条归因

全部 15 次都实测过失败步骤（`gh run view <id> --json jobs`），归因如下：

| # | run id | 时间 | 分支 | 失败 job | 失败步骤 | 归因 |
| ---: | --- | --- | --- | --- | --- | --- |
| 1 | `41997995940` | 11-05 08:53 | `main` | 后端构建与验证 | 单元测试 | **起始代码本来就有红测试**：`Tests run: 18, Failures: 2, Errors: 13`，17 处 `UnsupportedOperationException`（Q&A 未实现） |
| 2 | `41999314728` | 11-05 09:03 | `develop` | 后端构建与验证 | 单元测试 | 同上 |
| 3 | `42003372269` | 11-05 09:33 | `main` | 后端构建与验证 | 单元测试 | 同上 |
| 4 | `42162202196` | 11-06 04:23 | `develop` | 后端构建与验证 | 单元测试 | 同上 |
| 5 | `42171847645` | 11-06 06:01 | `docs/status` | 后端构建与验证 | 单元测试 | 同上 |
| 6 | `42205697613` | 11-06 10:50 | `develop` | 后端构建与验证 | 单元测试 | 同上 |
| 7 | `42216105201` | 11-06 12:14 | `test/ci-progress-check` | 进度文件检查 | 检查是否更新了本人的进度文件 | 在测试进度检查脚本本身 |
| 8 | `43610742933` | 11-14 15:32 | `ci/t2-06-qa-application-gate` | 后端构建与验证 | 单元测试（Sprint 范围） | 该分支刚把 `co-qa-application` 纳入门禁，`AnswerAndVoteServiceTest.submitAnswerPublishesEventAndBumpsCounter` 失败（35 例 1 失败） |
| 9 | `44285412435` | 11-18 10:26 | `ci/t3-05-reputation-gate` | 后端构建与验证 | 单元测试（Sprint 范围） | 该分支刚把 `co-reputation` 纳入门禁，`ReputationRulebookTest.voteDeltaIsNewEffectMinusOldEffect(int,int,int)[1]` 失败（15 例 1 失败） |
| 10 | `44894929034` | 11-21 10:33 | `fix/t4-deploy-pipeline` | 进度文件检查 | 检查是否更新了本人的进度文件 | 改了代码没更新 `docs/progress/` |
| 11 | `45379268538` | 11-24 10:55 | `docs/t4-card-folders` | 进度文件检查 | 检查是否更新了本人的进度文件 | 同上 |
| 12 | `45637027813` | 11-25 14:42 | `docs/t4-env-screenshots` | 进度文件检查 | 检查是否更新了本人的进度文件 | 同上 |
| 13 | `47315622452` | 12-04 10:24 | `ci/t4-09b-quality-gate` | 后端构建与验证 | 单元测试 | **故意改坏**：`AnswerTest` 断言 9L → 999L |
| 14 | `47316939231` | 12-04 10:32 | `ci/t4-09b-quality-gate` | 后端构建与验证 | 覆盖率门禁 | **故意改坏**：覆盖率阈值 0.70 → 0.99 |
| 15 | `47317963495` | 12-04 10:39 | `ci/t4-09b-quality-gate` | 后端构建与验证 | 集成测试 | **故意改坏**：FlowIT 断言 15 → 999 |

### 三个值得注意的事实

**第 1–6 次失败不是「改坏了」，而是「本来就没实现」。** 起始代码（`0128278`）里有 **107 处** `UnsupportedOperationException("TODO")`，分布在 32 个文件——Q&A 的 `Question` 6 处、`Answer` 5 处，Reputation 的 `ReputationAccount` 7 处、`Bounty` 5 处，Discovery 的 `SearchIndexProjector` 10 处。CI 从建仓第一天就在如实报告红测试：**它一开始是对的，后来才被 `continue-on-error` 与白名单糊上**。

**第 10–12 次全是进度文件检查**，占全部失败的 20%。这说明那条 CI 规则确实在工作，而且抓到的是真实遗漏（三个人各犯一次）。

**第 13–15 次是项目里唯一有完整证据链的门禁验证**，见 `coverage.md` 第四节。

## 四、4 次取消

全部 4 次都是 `develop` 分支的 `push` 事件，触发者是 PR 合并（合并到 `develop` 会以 push 形式再跑一次 CI）。**原因全部相同**：`ci.yml` 里的 `concurrency: { group: ci-${{ github.ref }}, cancel-in-progress: true }`——同一分支的新 run 会取消仍在运行的旧 run。两次 PR 合并在几十秒内接连发生时，前一次的 run 就会被后一次取消。

| 时间（UTC） | run id | 触发 | 被谁取代 |
| --- | --- | --- | --- |
| 11-30 06:44:02 | `46442244355` | `Merge pull request #97`（`feat/t4-04-frontend-ux`） | 06:44:54 的 `Merge pull request #96`（`docs/t4-14-ddd`），success |
| 12-01 02:44:54 | `46629650930` | `Merge pull request #93`（`feat/t4-07-search-index-projector`） | 02:45:29 的 `Merge pull request #94`，而后者又被 02:45:45 的 `Merge pull request #95` 取代 |
| 12-01 02:45:29 | `46629755862` | `Merge pull request #94`（`feat/t4-08-notification-projector`） | 02:45:45 的 `Merge pull request #95`（`docs/t4-env-kl1h`），success |
| 12-07 06:56:30 | `47847894760` | `Merge pull request #105`（`docs/t4-10-release-reports`） | 06:56:48 的 `Merge pull request #106`（`docs/t4-10-release-readme`），success |

**12-01 那两次是连锁的**：`#93`、`#94`、`#95` 三个 PR 在 51 秒内接连合并，每次合并都触发一次 `develop` 的 push run，于是前两次被后一次取消，只有最后一次（`#95`）跑完。这三次合并在内容上互不冲突，被取消的两次没有丢失任何验证——因为最终的 `#95` run 是在包含前两次改动的代码上跑的。

> **旧版报告（12-06）在这里写错了**：它把 3 次取消记成「`feat/t4-02-discovery-query` / `docs/t4-env-kl1h` / `feat/t4-08-notification-projector` 三个特性分支上快速连续推送」。实际查 `gh run view <id> --json headBranch,event` 显示四次全部是 `develop` + `push`，没有一次发生在特性分支上。**特性分支上的连续推送不会互相取消**——`concurrency.group` 用的是 `github.ref`，PR 的 ref 是 `refs/pull/N/merge`，每条 PR 各自一个组。本版已按实测更正。

## 五、CI 结构的变化（这才是关键）

比通过率更重要的是**门禁本身变了什么**。四个 Sprint 的门禁演进：

| 时点 | `SPRINT_MODULES` 白名单 | 覆盖率门禁 | 集成测试 | 白名单里的模块数 |
| --- | --- | --- | --- | ---: |
| 起始（`0128278`） | **无**（`mvn test` 全量） | 无 | **硬门禁**（无 `continue-on-error`） | 全部 27 |
| `9782d88`（`ci: 改为渐进式质量门禁并新增 ADR-009`） | 加入 `co-shared-kernel` + `co-identity/co-identity-domain` | 无 | 硬门禁 | **2** |
| `bb8f953`（`ci: 覆盖范围加入 co-qa-domain`） | 追加 `co-qa/co-qa-domain` | 无 | 硬门禁 | **3** |
| `4391537`（PR #30，`ci: 将 co-qa-application 纳入 Sprint 门禁`） | 追加 `co-qa/co-qa-application` | 无 | 硬门禁 | **4** |
| `663fc54`（PR #49，`ci: 将 co-reputation 纳入 Sprint 门禁`） | 追加 `co-reputation-domain` + `co-reputation-application` | 无 | 硬门禁 | **6** |
| **11-26（PR #88，`f12cef2`）** | 不变 | 无 | **变成假绿**：加 `continue-on-error: true` + `if: github.event_name == 'push'` | 6 |
| 12-03（PR #99，`1e851df`，`ci(backend): 删除 SPRINT_MODULES 白名单`） | **删除，改全量** | 无 | 仍假绿 | 全部 27 |
| 12-03（PR #103，`16c5b7b` / `9535900`，`ci(gate): 覆盖率门禁提到 0.70`） | 已删除 | **0.70 硬门禁** | **恢复硬门禁** | 全部 27 |

> 「白名单里的模块数」是直接从各提交的 `SPRINT_MODULES:` 那一行数出来的（`git show <sha>:.github/workflows/ci.yml`），可以复现。注意 `-am` 会额外构建被依赖的模块，所以**实际编译的模块多于这个数**，但有测试的模块数就是这个数——`co-discovery` 三个模块与 `co-identity-application` 在 12-03 之前从未被包含。

后端共 **27 个 Maven 模块**。白名单最终只列了 **6 个**（`co-shared-kernel`、`co-identity/co-identity-domain`、`co-qa/co-qa-domain`、`co-qa/co-qa-application`、`co-reputation/co-reputation-domain`、`co-reputation/co-reputation-application`，加 `-am` 带出的依赖模块），**`co-discovery` 全部三个模块与 `co-identity-application` 一次都没进过 CI**。

> **旧版报告（12-06）在这里写错了两处**：①说「白名单最终包含 7 个」，实际 `SPRINT_MODULES` 那行只有 **6 个**；②说「这正好是 153 个测试」——153 是 **12-03 当时**的口径（`co-discovery-domain` 63 + `co-discovery-application` 68 + `co-identity-application` 22，那时 `co-discovery-interfaces` 还没有测试）。到 12-06 之后 `co-discovery-application` 涨到 80、`co-discovery-interfaces` 补了 28，**现在这四个模块是 193 个**（63 + 80 + 28 + 22）。引用「153」时必须注明是 12-03 的口径。

### 一个必须写清楚的事实：门禁先被放宽，后来才收回

起始代码的 `ci.yml` 里，集成测试**本来就是硬门禁**：

```yaml
- name: 集成测试
  run: mvn -B -f backend/pom.xml verify -Dsurefire.skip=true
```

11-26 的 PR #88（`feat/t4-01-discovery-domain`）把它改成了：

```yaml
# S0~S2 允许失败（业务尚未实现完）；S3 起删除 continue-on-error 改为硬门禁
- name: 集成测试（S0-S2 允许失败）
  if: github.event_name == 'push'
  continue-on-error: true
  run: mvn -B -f backend/pom.xml verify -Dsurefire.skip=true
```

注释里写着「S3 起删除」，但 S3 结束时（11-19）并没有删——一直拖到 12-03 的 PR #103 才恢复。**中间这 7 天，集成测试显示绿色，实际从未跑过。**

按 AGENTS.md §7 第 7 条，**渐进门禁只能缩小运行范围**——白名单部分遵守了（#44 加一个模块、#56 加两个，从未减少），但集成测试这一步是**反例**：从硬门禁放宽成 `continue-on-error`，属于「让门禁变绿」而不是「缩小运行范围」。这是项目里唯一一次踩到这条红线。

## 六、Sprint 4 的 6 次失败，没有一次是「代码写错」

| 失败 | 原因 | 性质 |
| --- | --- | --- |
| 11-21 / 11-24 / 11-25 三次 | 进度文件检查：改了代码没更新 `docs/progress/<用户名>.md` | **流程问题**，三个人各犯一次 |
| 12-04 三次 | PR #103 故意改坏代码，验证三个门禁都会红 | **计划内** |

也就是说，Sprint 4 的 **89 次 run 里没有一次是因为「代码本身错了」而失败**。这与 Sprint 0 的 6 次 `UnsupportedOperationException` 形成对照——那时失败是常态，现在失败需要故意制造。

## 七、这份报告没覆盖什么

1. **没有按 job 维度统计**。一次 run 有 4 个 job（后端 / 前端 / 进度检查 / 镜像构建），本报告统计的是 run 级结论——只要有一个 job 失败就算失败。想按 job 看，需要额外拉 198 次 run 的 job 明细，成本高于收益。
2. **11-05 之前的 2 次 run 未计入**，属于建仓探路。
3. **`main` 分支的 CI 记录只有 2 次**：`on.push.branches` 监听 `main` / `develop` / `sprint/**`，但 `main` 至今只有 1 个提交（起始代码 `0128278`），唯一两次 `main` 上的 run（`41997995940`、`42003372269`）都是 11-05 起始代码那两次红。发布 PR 合并后 `main` 才会有第一次绿灯。

## 八、怎么复现

```powershell
# 全部 run（--limit 500 足够，当前共 198 次）
gh run list --limit 500 --json databaseId,conclusion,headBranch,event,createdAt

# 某个 run 的详情（看分支与触发事件，判断是不是合并触发的）
gh run view <run-id> --json databaseId,headBranch,event,displayTitle,conclusion,createdAt

# 失败 run 的日志（只取最后一列）
gh run view <run-id> --log | ForEach-Object { ($_ -split "`t")[-1] }
```

本报告的数字用下面这段 PowerShell 复现（按 UTC 日期归桶，与上表一致）：

```powershell
$raw = gh run list --limit 500 --json databaseId,conclusion,createdAt | Out-String
$r = $raw | ConvertFrom-Json
$wins = @(@('S0','2026-11-05','2026-11-08'),@('S1','2026-11-09','2026-11-10'),
          @('S2','2026-11-11','2026-11-14'),@('S3','2026-11-15','2026-11-18'),
          @('S4','2026-11-19','2026-12-08'))
foreach($w in $wins){
  $a=[datetime]$w[1]; $b=[datetime]$w[2]
  $sub = $r | Where-Object {
    $d=[datetime]::Parse($_.createdAt).ToUniversalTime()
    $d -ge $a -and $d -lt $b.AddDays(1)
  }
  $s=($sub|Where-Object{$_.conclusion -eq 'success'}).Count
  "$($w[0]) 总 $($sub.Count) 成功 $s 通过率 $([math]::Round($s/$sub.Count*100,1))%"
}
```
