# 测试与质量报告

本目录是 `#69` 发布 v1.0.0 时要求的报告集合。所有数字都是**跑出来的**，不是估的；每份报告都写明了数据来源（哪次 CI run、哪个构件、哪条命令），可以复现。

| 报告 | 内容 | 数据来源 |
| --- | --- | --- |
| [`test-summary.md`](test-summary.md) | 各模块测试数、通过率、207 → 346 的增长拆解、起始代码基线 | CI run `47636614700` 的构件 `backend-test-reports`（59 个 surefire/failsafe XML 逐份解析）；2026-12-08 用 run `48018960333` 的构件复核，用例数一致 |
| [`coverage.md`](coverage.md) | 11 个模块行覆盖率、四个 domain 模块与 0.70 门禁的差距、三次反向验证证据 | 本地 `mvn verify -DskipITs -Djacoco.skip=false` 后读 `target/site/jacoco/jacoco.csv` |
| [`ci-history.md`](ci-history.md) | 198 次 workflow run 的通过率、逐 Sprint 变化、15 次失败逐条归因、门禁演进史 | `gh run list --limit 500` + `gh run view --json jobs`（2026-12-08 全量重算） |
| [`docker-baseline.md`](docker-baseline.md) | Docker 环境版本基线、四个容器自检 | `#76`（T4-ENV） |
| [`load-test.md`](load-test.md) | 问题列表接口压测 | `#65`（PR #104），脚本见 `http/load-test.ps1` |

> 本目录只放报告正文。所有证据图按团队惯例放在 `docs/交付记录/<成员>/<卡号>/` 下，与交付记录 README 同目录、用 `01-`、`02-` 前缀命名：
>
> - `#76`（T4-ENV Docker 环境基线）的三张 → `docs/交付记录/qwerbnmv/T4-ENV-docker-env/01-docker-version.png`、`02-hello-world.png`、`03-compose-ps.png`
> - `#70`（T5-13 Grafana 看板）的两张 → `docs/交付记录/qwerbnmv/T5-13-grafana/01-dashboard.png`、`02-threshold.png`
>
> 报告正文里仍用相对路径引用这些图（如 `docker-baseline.md` 里的 `../交付记录/qwerbnmv/T4-ENV-docker-env/…`），点开就能看。

## 一页结论

| 指标 | 数值 |
| --- | --- |
| 单元测试 | **346 例，全绿**（54 个测试类，53.58 s 含集成测试） |
| 集成测试 | **3 例，全绿**（Testcontainers 起真实 MySQL 8.0.39 + Redis 7） |
| 合计 | **349 例，失败 0 / 错误 0 / 跳过 0** |
| 四个 domain 模块行覆盖率 | identity **77.86%** / qa **88.26%** / reputation **71.95%** / discovery **95.88%**，门禁 **0.70** |
| CI 整体通过率 | **90.4%**（179 成功 / 15 失败 / 4 取消，共 198 次；其中正式开发期 196 次为 90.3%） |
| 剩余 TODO | **0**（起始代码 107 处，32 个文件） |
| 业务错误码 | **62 个**，抛出点 **90 处** |

## 一句话风险提示

`co-reputation-domain` 覆盖率 **71.95%**，距门禁只高 **1.95 个百分点**。它是全项目最薄的一环——任何删测试、改领域代码、或改 `Bounty` 分支逻辑都可能让门禁变红。缺口集中在 `Bounty` 36/53 与三个零覆盖的数据载体（`LedgerEntry` 0/5、`ReputationReason` 0/10、`BadgeAward` 0/1），详见 [`coverage.md`](coverage.md) 与 `docs/tech-debt.md` 的 A11。

## 相关文档

- 测试怎么写、跑哪些：`docs/开发者须知.md`
- 门禁的演进与踩坑：本目录 [`ci-history.md`](ci-history.md)
- 当前批次与门禁状态：`docs/status.md`
