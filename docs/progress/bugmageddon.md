# PO（Bugmageddon）的进度

最后更新：2026-12-03
当前任务：`#91` 质量门禁收口（T4-09b）
状态：进行中（第 1 步已在 PR #99 完成，本 PR 做第 2、3 步）
卡在哪：无
下一步：
- 本 PR 合并后观察 develop 的 CI，确认「覆盖率门禁」与「集成测试」两个步骤都是硬门禁
- #70 Grafana：6 个面板，Docker 环境已通、5 个指标都能取到，无阻塞
- #69 发布 v1.0.0：等 `#91` 收口后做
- #71 答辩物料：可先攒素材，不必等代码

## 已完成

- **2026-12-03**：`#91` **质量门禁收口第 2、3 步**。`#91` 承接被 PR #81 误关的 `#68`，六条验收里第 1 步（删 `SPRINT_MODULES`）已随 PR #99 完成，本 PR 做剩下两步：①`backend/pom.xml` 的 `domain.coverage.minimum` 从 `0` 提到 `0.70`；②`.github/workflows/ci.yml` 集成测试步骤删掉 `continue-on-error: true` 并改名为「集成测试」。**改阈值前先实测了四个 domain 模块的真实行覆盖率**（本地 `mvn verify -pl <四个 domain> -DskipITs`，读 `target/site/jacoco/jacoco.csv`）：`co-identity-domain` 0.7786（109/140）、`co-qa-domain` 0.8826（188/213）、`co-reputation-domain` 0.7195（118/164）、`co-discovery-domain` 0.9588（93/97），全部 ≥ 0.70，没有用 `-Djacoco.skip` 绕过。`co-reputation-domain` 余量最薄（只高 0.0195），逐类看缺口在 `Bounty` 36/53、`LedgerEntry` 0/5、`ReputationReason` 0/10、`BadgeAward` 0/1。**反向验证**：把阈值临时改成 `0.99` 跑 `co-qa-domain`，报 `Rule violated for bundle co-qa-domain: lines covered ratio is 0.88, but expected minimum is 0.99`、BUILD FAILURE、exit=1，证明门禁真的会拦；改回 `0.70` 后四个模块 `All coverage checks have been met.`、BUILD SUCCESS、exit=0
- **2026-12-03**：`#101` **修复集成测试假绿**（PR #102）。`develop` 的 CI run `47073146896` 四 job 全 success，但下载 artifact 后发现 `TEST-com.campusoverflow.CampusOverflowFlowIT.xml` 是 `tests=1 errors=1`、`ContainerFetchException: Could not find a valid Docker environment`——「集成测试（S0-S2 允许失败）」步骤耗时仅 18 秒（真起 mysql 光启动就要 17–21 秒），失败被 `continue-on-error: true` 吞掉。**「端到端可跑」门禁一次都没真正通过过。** 根因是 Testcontainers 1.20.6（Spring Boot 3.4.5 BOM 默认）硬编码 Docker API 1.32，而 CI 的 Docker 29 最低要 1.40（日志原文 `client version 1.32 is too old. Minimum supported API version is 1.40`）。修法两处共 +12 行：`backend/pom.xml` 加 `<testcontainers.version>1.21.4</testcontainers.version>`；`CampusOverflowFlowIT.java` 加 `@MockitoBean SessionRevoker`（本 IT 排除了 `SessionAutoConfiguration`，`RedisIndexedSessionRepository` 不存在，`RedisSessionRevoker` 无法构造，光改 pom 会从 Docker 错误变成 `No qualifying bean` 错误）。本地实测：依赖树 `testcontainers:1.21.4` + `docker-java:3.4.2`（全 `test` scope）、`mvn test` **306 全绿**、`ArchitectureTest` 通过。本机无 Docker，集成测试无法本地复现，靠 CI 验证。合并后 run `47106082148` 的 artifact 显示 `tests=3 errors=0 failures=0`，三个用例逐条全过，**门禁第一次真正通过**