# 测试汇总报告（T4-10 / v1.0.0 发布）

> 本报告对应 Issue `#69`（T4-10 一键部署与 v1.0.0 发布）验收标准第 3 条。
> 采集时间：2026-12-06
> 采集时的 `develop` 提交：`e2bc981 Merge pull request #104`
> 数据来源：GitHub Actions run [`47636614700`](https://github.com/hbuas-se-2026fall/cs2411-team04-campus-overflow/actions/runs/47636614700) 的构件 `backend-test-reports`（59 个 surefire/failsafe XML，逐份解析汇总）

## 一、结论速览

| 指标 | 数值 |
| --- | ---: |
| 单元测试（surefire） | **346** |
| 集成测试（failsafe，Testcontainers） | **3** |
| **合计** | **349** |
| 失败 | **0** |
| 错误 | **0** |
| 跳过 | **0** |
| 测试类（有用例的） | **54** |
| 测试执行总耗时 | **53.58 s** |

全部 349 个用例**一次通过，零失败零跳过**。`skipped=0` 这一项值得单独看：仓库里没有任何 `@Disabled`，也没有用跳过标记把红测试藏起来。

## 二、逐模块明细

| 模块 | 测试类 | 用例 | 耗时 | 说明 |
| --- | ---: | ---: | ---: | --- |
| `co-shared-kernel` | 1 | 2 | 0.14 s | 脱敏工具 |
| `co-identity-domain` | 4 | 17 | 0.41 s | 用户与课程聚合、禁用状态迁移 |
| `co-identity-application` | 2 | 22 | 0.23 s | 禁用账号 + 清会话、改个人资料 |
| `co-qa-domain` | 9 | 53 | 0.52 s | 问题/回答/投票/评论聚合与边界 |
| `co-qa-application` | 6 | 38 | 0.36 s | 命令服务、查询服务、跨上下文 API |
| `co-reputation-domain` | 2 | 15 | 0.34 s | 声誉账本、悬赏、徽章规则 |
| `co-reputation-application` | 3 | 27 | 0.29 s | 事件处理、悬赏闭环、读模型 |
| `co-discovery-domain` | 13 | 63 | 0.55 s | 搜索查询、相关推荐、@解析、通知 |
| `co-discovery-application` | 10 | 80 | 0.47 s | 投影器、查询用例、幂等 |
| `co-discovery-interfaces` | 2 | 28 | 3.07 s | SSE 推送与控制器 |
| `co-bootstrap` | 2 | 4 | 47.22 s | 架构约束 1 + 集成测试 3 |
| **合计** | **54** | **349** | **53.58 s** | |

> `co-bootstrap` 的 47.22 s 中，44.69 s 花在集成测试上——要真实启动 MySQL 8.0.39 与 Redis 7 容器。

## 三、集成测试明细

`CampusOverflowFlowIT` 3 个用例全部通过（`tests=3 errors=0 failures=0 skipped=0`）：

| 用例 | 耗时 |
| --- | ---: |
| `不能给自己的内容投票` | 0.758 s |
| `未登录不能提问且缺少CSRF令牌会被拒绝` | 0.016 s |
| `提问到采纳的完整链路会异步结算声誉并更新搜索与通知` | 0.951 s |

第三个是**端到端主链路**：提问 → 回答 → 投票 → 教师认证 → 悬赏 → 采纳 → 声誉结算 → 搜索索引更新 → 通知投递。它同时验证了事务性发件箱、事件幂等与四个上下文的协作。

### 这 3 个测试曾经是「假绿」

这里必须写清楚，因为它直接影响对本报告的信任度：

`ci.yml` 里这一步原名「集成测试（S0-S2 允许失败）」，带 `continue-on-error: true` 与 `if: github.event_name == 'push'`。结果是：

- 失败被 `continue-on-error` 吞掉，步骤显示 **success**；
- PR 阶段这步**根本不跑**（`push` 只监听 `main` / `develop` / `sprint/**`）；
- 实测耗时只有 **18 秒**，而真正启动 MySQL 容器至少要 17–21 秒——**从未真正跑过**。

同一时期的 failsafe 报告是 `tests=1 errors=1 failures=0`，错误是 `ContainerFetchException: Could not find a valid Docker environment`，被一路掩盖到 PR #103。

PR #103 把这三处一起修掉（删 `continue-on-error`、删 `if` 条件、改用完整 `verify`），并用三次反向验证证明门禁真的会红——见 `coverage.md` 第四节。

## 四、与历史基线的对比

| 时点 | 单元测试 | 集成测试 | 说明 |
| --- | ---: | ---: | --- |
| 起始代码（`0128278`） | 14 绿 / 15 红 | 不可用 | 首次 CI 跑到 `co-qa-domain` 即失败；全仓 107 处 `TODO` |
| 2026-11-27 | 207 全绿 | 假绿 | Q&A / Reputation 已完成 |
| 2026-12-03（PR #99 合并后） | 306 全绿 | 3 绿（首次真跑） | Discovery 全部实现 |
| **2026-12-06（本报告）** | **346 全绿** | **3 全绿** | #104 SSE 与压测补测 |

> 「14 绿 / 15 红」是起始代码第一次 CI（run `41997995940`）的实测值，逐模块拆解如下。Maven 跑到 `co-qa-domain` 就中断，**后面的模块还没轮到**，所以这不是全仓总数：
>
> | 模块 | `Tests run` | 失败 | 错误 | 跳过 | 绿 |
> | --- | ---: | ---: | ---: | ---: | ---: |
> | `co-shared-kernel` | 2 | 0 | 0 | 0 | **2** |
> | `co-identity-domain` | 9 | 0 | 0 | 0 | **9** |
> | `co-qa-domain` | 18 | 2 | 13 | 0 | **3** |
> | 合计（已执行的三个模块） | 29 | 2 | 13 | 0 | **14** |
>
> 原始汇总行：`[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0`（shared-kernel）、`[INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`（identity）、`[ERROR] Tests run: 18, Failures: 2, Errors: 13, Skipped: 0`（qa）。18 − 2 − 13 = 3 个通过，不是 0 个，也不是跳过。

从 207 → 346 的 **+139** 例，按模块拆开是：

| 模块 | 11-27 | 12-06 | 增量 | 来自 |
| --- | ---: | ---: | ---: | --- |
| `co-discovery-application` | 0 | 80 | **+80** | PR #99（68）+ PR #104（12） |
| `co-discovery-interfaces` | 0 | 28 | **+28** | PR #104 |
| `co-identity-application` | 0 | 22 | **+22** | PR #90 / #92 |
| `co-identity-domain` | 9 | 17 | **+8** | PR #90 |
| `co-qa-application` | 37 | 38 | **+1** | — |
| 其余 5 个模块 | 161 | 161 | 0 | 未变动 |

前四行的 0 起点值得注意：`co-identity-application` 与 `co-discovery-application` 在 11-27 时**一个测试文件都没有**，而且不在 CI 的 `SPRINT_MODULES` 白名单里——写了也不跑。PR #99 删掉白名单、改为全量运行之后，这两处的测试才第一次进入门禁。

## 五、这份报告没覆盖什么

如实说明三个缺口：

1. **`co-bootstrap` 与 `co-shared-kernel` 的覆盖率是 0% / 10%**，但它们不在覆盖率门禁范围内（门禁只卡四个 domain 模块），原因见 `coverage.md` 第五节。
2. **集成测试只有 3 个**，覆盖的是主链路与两条权限规则；分页边界、并发投票、SSE 断线重连这些场景没有端到端覆盖。
3. **压测不是测试**：`docs/reports/load-test.md` 里的 1,454 QPS 是性能数据，不构成功能正确性的证据。

## 六、怎么复现

```bash
# 全量单元测试 + 覆盖率门禁（约 1 分钟，不需要 Docker）
mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false

# 加上集成测试（需要 Docker，额外约 45 秒）
mvn -B -f backend/pom.xml verify
```

CI 上每次 push 到 `develop` 与每次 PR 都会跑完整的两步，构件 `backend-test-reports` 保留 7 天。
