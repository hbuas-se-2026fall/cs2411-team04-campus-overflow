# 代一鸣（qwerbnmv）的进度

最后更新：2026-12-15
当前任务：`#148` S5-19 答辩物料 D4 测试报告 — 正文与 JaCoCo 归档已完成，待提 PR
状态：`docs/defense/D4-测试报告.md`（表 12–表 17 全填）+ `docs/defense/D4-coverage/`（4 个 domain 模块 JaCoCo HTML 归档），纯文档改动
卡在哪：无阻塞。
下一步：
- 已提 PR #153（正文 `Closes #148` + `Refs #71`），等待评审合并
- 已把看板卡片手动拖到「待评审」
- 测试基线未变（本次纯文档改动，未重跑后端测试；前端 `vitest run` 本地复核 88 passed）：后端 388 单元 + 3 集成，见 `docs/status.md`
- 评审通过后按意见修正：表 13 覆盖率统一 12-15 值；口径注补充 `-DskipITs` 与「63 份 surefire 不含 failsafe」

## 已完成

- **2026-12-15**：`#148` S5-19 答辩物料 D4「测试报告」（表 12–表 17 + JaCoCo 归档，纯文档 PR）
  - 交付：`docs/defense/D4-测试报告.md`（5.1 测试层次与工具 / 5.2 测试概况 / 5.3 单元测试用例 / 5.4 集成测试用例 / 5.5 端到端测试 / 5.6 缺陷统计 / 5.7 持续集成 / 5.8 已知质量问题 / 5.9 结论）+ `docs/defense/D4-coverage/`（4 个 domain 模块 JaCoCo HTML + 顶层 `index.html` 导航，共 174 个文件）
  - 单元测试 **388 例**（12 模块逐个列出，2026-12-14 CI run `49289338495` 口径，2026-12-15 本地 `mvn clean verify -DskipITs` 复算仍 388）；集成测试 3 例全列；覆盖率四模块按 2026-12-15 本地复跑口径（77.86 / 89.14 / 71.95 / 96.26，与 `D4-coverage/` 归档 HTML 一致；覆盖报告与任务卡 `#148` 上的 12-06 旧值 qa 88.26 / discovery 95.88 已在口径说明注明差异），**分支覆盖率如实写「未采集」**
  - 表 16 按任务卡**方式 A**如实写：未引入浏览器级 E2E（无 `e2e/` 目录、无「4 条旅程 × 10 次通过」记录），端到端由 `CampusOverflowFlowIT` 3 例 + `docs/demo.md` 手工脚本覆盖，并列入已知质量问题 G1，零伪造
  - 表 17 缺陷统计按实测仅 2 张 `type:bug` Issue（`#80`、`#42`），按 Issue 正文拆为 6 个问题分档（致命 1 / 严重 2 / 一般 3 / 轻微 0）；任务卡写 `#80`「6 个问题」与 Issue 正文「5 个问题」不符，已在「口径与核对说明」记录
  - 持续集成一节用 `docs/reports/ci-history.md` 的 198 次 run / 90.4%（179 成功、15 失败、4 取消）；结论区分硬门禁与软门禁（`ci.yml:70-74` protect-develop 无 `required_status_checks`，CI 红不阻止合并），并引用 `AGENTS.md` §7.7 门禁红线与 PR #88 假绿 7 天 / PR #103 收回的历史
  - JaCoCo HTML：CI 的 `backend-test-reports` 只归档测试 XML、不含 JaCoCo HTML，故从本地 `mvn -B -f backend/pom.xml clean verify -DskipITs -Djacoco.skip=false`（`BUILD SUCCESS`，32.628 s）生成的 4 个 domain 报告复制归档

- **2026-12-15**：`#146` S5-17 答辩物料 D2 第 4 章「系统设计」（4 张图 + 6 张表，纯文档 PR）
  - 交付：`docs/defense/D2-第4章-系统设计.md`（4.1 架构设计 / 4.2 技术选型 / 4.3 数据模型 / 4.4 接口设计 / 4.5 关键流程时序 / 4.6 架构决策记录），配图 4 张存 `docs/defense/D2-第4章-assets/`（`fig-4-1-architecture.png` / `fig-4-2-er.png` / `fig-4-3-outbox-sequence.png` / `fig-4-4-vote-reputation.png`）
  - 图 4-1 依据 `backend/` 下 **27 个 `pom.xml`** 与 `ArchitectureTest` 8 条规则绘制（4 上下文 × 6 模块 = 24，加 `co-shared-kernel`、`co-bootstrap`、`backend/pom.xml` = 27）
  - 图 4-2 依据 **5 个 init 迁移 SQL** 绘制，共 **19 张表**（platform 3 / identity 3 / qa 6 / reputation 4 / discovery 3）；实测全库 `FOREIGN KEY`/`REFERENCES` 出现 **0 次**，跨上下文全部为逻辑引用；3 个幂等唯一键已单独标红（`processed_event(event_id, consumer)`、`rep_ledger(event_id, user_id, reason)`、`dis_notification(source_event_id, recipient_id)`）
  - 图 4-3 / 图 4-4 依据真实代码绘制：`QuestionCommandService.post` → `OutboxIntegrationEventPublisher`（`@Transactional(MANDATORY)`，只 INSERT）→ `OutboxRelay`（500ms、`FOR UPDATE SKIP LOCKED`、100 条/批、30s 租约、指数退避、10 次死信、7 天清理）→ `SearchIndexProjector`；`VoteService.cast` → `ReputationEventHandlers` → `ReputationLedgerService.record`（`ledger.exists` 先查重 + 账本唯一键兜底）→ `LeaderboardService`（`processed.markProcessed(eventId, "LEADERBOARD")` + Redis ZSET `lb:week/month/term`）
  - 表 4-4 直接引用 `docs/错误码对照表.md` 未重扫；**该表表头现口径是 64 个唯一码 / 92 处抛出点（2026-12-10 扫描，基线 `develop@4b0fda4`）**，卡面写的 62 / 90 是 12-05 旧数字，正文按现行口径并注明差异；`QA-1018`（404 却用 `1xxx` 段）如实保留并标 ⚠️
  - 表 4-2 的 107 处待实现：`git grep -n "UnsupportedOperationException(.TODO" 0128278 -- "backend/*.java"` 实测 **107 行 / 32 文件**（`co-qa-domain` 18、`co-qa-application` 18、`co-reputation-domain` 21、`co-reputation-application` 18、`co-discovery-domain` 7、`co-discovery-application` 25）；当前 `develop` 上 0 处
  - 表 4-5 从 15 个 Controller 挑 10 个端点（跨 Identity / Q&A / Reputation / Discovery），逐个用 `@RequestMapping` + 方法注解核对；表 4-6 / 4-7 按「背景 / 决策 / 备选方案 / 后果」四段摘录 ADR-002 与 ADR-009，ADR-009 的「状态更新（2026-12-03）」并入决策与后果段
  - 一处如实披露的口径不一致：`ReputationEventHandlers` 的每日上限用 UTC 日界（`utcDayStart()`），而 `docs/ddd/统一语言.md` 写「按北京时间」，已在 4.5.2 的说明段注明
  - 未标注「推测」：章节内版本、数量、字段、路径、数值均核对到源码 / 迁移 SQL / 配置文件；口径与核对说明单列在正文末尾

- **2026-12-11**：`#70` T5-13 Grafana 运行健康看板（PB-42，Should）
  - **卡面给的配置写法在 Spring Boot 3.4.5 上根本不生效**，这是本卡最重要的发现。卡面要求开 `management.metrics.web.server.request.autotime.percentiles-histogram`，实测指标类型仍是 `# TYPE http_server_requests_seconds summary`、`_bucket` 行数 = 0，P95 面板永远 No data
  - **根因有三层证据**：① 从 `spring-boot-actuator-autoconfigure-3.4.5.jar` 的 `spring-configuration-metadata.json` 挖出该属性 `deprecation.level = error`，`reason` 明写「Should be configured globally via `management.metrics.distribution.percentiles-histogram`」；② `javap -p` 反编译 `MetricsProperties$Web$Server` 只有 `maxUriTags` 一个字段，**没有 `request` 字段**，而 `MetricsProperties$Distribution` 才有 `getPercentilesHistogram()`；③ 同一 jar 的 A/B 对照实验，卡面写法 `# TYPE ... summary` + `_bucket` 行数 0，`-D` 的 `distribution.percentiles-histogram` 写法 `histogram` + **69 个 `_bucket` 行**
  - **这个对照实验我第一版做错了，值得记下来**：最初直接用已提交的 jar 加 `-D` 参数跑，拿到 `histogram` + 69 桶，看上去像「卡面写法也能用」。实际是**那个 jar 里已经包含我改好的 yml**，实验组和对照组用的是同一个被污染的产物。重新把 yml 还原成卡面写法、`mvn package` 重新打包、确认 jar 内 `BOOT-INF/classes/application.yml` 确实是 `autotime.percentiles-histogram: true` 之后重跑，才得到干净结论。教训：**验证配置项是否生效时，必须先确认被测产物里没有别的来源把该配置打开**
  - **改为** `management.metrics.distribution.percentiles-histogram.http.server.requests: true`，配置块内写注释把这条证据链压成三行，避免后来者照着卡面改回去
  - **6 个面板全部实测有数据**（不是「配置了就算」）：积压 `co_outbox_backlog=0`、P95 `histogram_quantile(...)=0.128765`、发布速率 `rate(co_outbox_published_total[5m])=0.003919`、失败速率 `=0`、死信 `co_outbox_dead_letters=0`、对账不一致 `co_reputation_mismatches=0`
  - **发布速率的非零值来自真实业务动作**：`POST /api/v1/questions` 写入 `outbox_event`，中继投递后 `co_outbox_published_total` 从 0 → 1，速率面板随即出现台阶。不是造数据造的
  - **阈值验证不能靠「看着像」**：死信阈值是 `red@1`，正常运行时恒为 0，截图无法证明阈值有效。做法是直接往 `outbox_event` 插一条 `attempts=10`、`published_at=NULL` 的行（中继认领条件是 `attempts < maxAttempts`，所以它不会被消费，稳定停在死信状态），后端 `/actuator/prometheus` 立即返回 `1.0`，Prometheus 下一轮 15s 抓取后 `1`，截图确认面板背景由绿变红，然后 `DELETE` 掉这一行恢复。取证图 `docs/交付记录/qwerbnmv/T5-13-grafana/02-threshold.png`
  - **专门排除了一个「疑似阈值写错」的假警报**：首版截图里 P95 面板顶部有条绿色虚线，位置看着像 150ms 而非配置的 300ms。建临时看板把坐标轴上限钉死到 `max: 0.35`，阈值保持仓库原样，截图确认黄虚线**准确落在 300ms**。结论是 `green@null` 基线在轴顶被截断的正常渲染，不是配置错误。临时看板验证完立即 `DELETE /api/dashboards/uid/co-threshold-probe2`，`GET /api/search?query=probe` 返回 0 条，仓库 JSON 未被污染
  - **但上面那次核查只证明了「阈值数值没写错」，没解决「主截图会误导人」**（评审指出后重做的修正）：P95 实测只有十几毫秒，Grafana 自动缩放把纵轴顶压到 150ms 左右，`yellow@0.3` 的黄线被挤出画面，图顶那条绿虚线（`green@null` 基线，总是画在轴顶）看起来就像「阈值是 150ms」。答辩时老师看这张图会得到错误印象。**修法**是在 dashboard JSON 的 P95 面板 `fieldConfig.defaults` 加 `"max": 1.2`（`min` 原本就是 0），固定 0–1.2s 量程，让 300ms 黄线与 1s 红线始终可见。取 1.2 而不是 1 是为了让红线不贴轴顶、留可读余量。面板 description 里也写明「纵轴上限固定为 1.2s，不是自动缩放」，防止后来者改回自适应。已重截 `docs/交付记录/qwerbnmv/T5-13-grafana/01-dashboard.png`，图中 y 轴依次显示 0s / 250ms / 500ms / 750ms / 1s
  - **description 里的拼写错误 `Q_S-01` 改为 `QS-01`**（从卡面正文抄错，评审指出）。同一句还发现一处**更严重的事实错误**：原文写「`management.metrics.web.server.request.autotime.percentiles-histogram` 没开成 `true`」，照它去改会得到一个不生效的配置——本卡前半段已经证明该属性是 `level=error` 的废弃属性。已改为 `management.metrics.distribution.percentiles-histogram.http.server.requests`，并把「开关必须写在 `distribution.percentiles-histogram` 下」补成第三个易错点（原为两个）
  - **截图位置按团队惯例放在交付记录目录**（用户指出）：原先放在 `docs/reports/`，但那是 `#69` 用来放测试报告正文的目录，其他成员（`Bugmageddon`、`kl1h`、`Tourbillion-ANG`、以及我自己之前的 `T4-04` / `T4-05` / `T4-06` / `T5-06`）一律把证据图放在 `docs/交付记录/<成员>/<卡号>/` 下、用 `01-`、`02-` 前缀命名。已 `git mv` 改为 `docs/交付记录/qwerbnmv/T5-13-grafana/01-dashboard.png` 与 `02-threshold.png`（git 识别为重命名，历史保留），`docs/reports/README.md` 里两行索引改成一句指向新位置的说明，交付记录里的引用同步改为相对路径
  - **数据源 `uid` 必须显式声明**：dashboard JSON 里每个面板都写死 `{"type":"prometheus","uid":"prometheus"}`，不声明 `uid` 时 Grafana 会随机生成，6 个面板会集体报 `Datasource prometheus was not found`。已在 `GET /api/datasources` 确认生效
  - **数据源 url 用服务名 `prometheus` 而非容器名 `co-prometheus`**：同一 compose 默认网络内 DNS 只解析服务名
  - **命名卷 `grafana-data` 必须保留且排在最前**：它存 Grafana 自己的 SQLite（用户、设置、告警规则、admin 密码），被两条绑定挂载顶掉就会每次 `down` 都丢配置
  - **`allowUiUpdates: true` 是有意选择**：答辩演示可能要临时改查询，改坏了重启容器即恢复；设成只读会提示 `Cannot save provisioned dashboard`
  - **截图用 CDP 而非手工**：`Emulation.setDeviceMetricsOverride` 必须在 `Page.navigate` **之前**（第一版先导航后改尺寸，Grafana 重排导致面板重叠 + 大片空白）；登录走 API（`POST /login` 取 `grafana_session` 再 `Network.setCookie` 注入）比表单登录可靠；等待条件是「6 个 panel header + `No data` 计数为 0 + canvas ≥ 4」而非固定 sleep
  - **环境侧四个坑（与代码无关但影响复现，已写进交付记录）**：① Docker 引擎起不来，`HypervisorPresent: False`、WSL 报 `HCS_E_HYPERV_NOT_INSTALLED`，需管理员启用 Hyper-V 并重启；② `registry-1.docker.io` 不可达且本机所有代理端口未开放，用 `docker.m.daocloud.io` 拉取后 `docker tag` 回标准名；③ 容器内 Maven 构建报 `status code: 403, Forbidden`，改本地 `mvn -o package` + 只 `COPY` jar 的轻量 Dockerfile（**临时手段，未进仓库**）；④ Flyway 报 `Detected resolved migration not applied to database: 202609010201`，旧数据卷是空的，删卷重建全量建表
  - **产出**：`deploy/grafana/dashboards/campus-overflow.json`（15842 B，6 面板）、`deploy/grafana/provisioning/{datasources/prometheus.yml,dashboards/default.yml}`、`deploy/docker-compose.yml` 两条只读挂载、`application.yml` 指标开关、`docs/交付记录/qwerbnmv/T5-13-grafana/01-dashboard.png`（463 KB）+ `02-threshold.png`（154 KB）、交付记录 `docs/交付记录/qwerbnmv/T5-13-grafana/README.md`

- **2026-12-11（评审瑕疵）**：`#115` 处理 PO 提的两点不阻塞瑕疵
  - **`styles.css` 末尾缺换行**（成立，是我引入的）：`develop` 版末尾是 `0x0a`，我改成 `0x7d`（`}`）。补 `\r\n` 后 `git diff` 从「1 增 1 删 + `\ No newline at end of file`」变成干净的 1 增 1 删。全文 229 行都是 CRLF，无混用
  - **`AdminPage.tsx` / `ConfirmDialog.tsx` 无测试覆盖**（成立）：原有 3 个测试文件全是纯逻辑，没有组件测试基础设施。新增 **28 个用例**，前端 **56 → 84**
  - **先探明 jsdom 不支持 `<dialog>` 才动手**：实测 25.0.1 与 31.2.0 都一样，`showModal`/`close` 根本不存在（`HTMLDialogElement-impl.js` 整个文件体只有一行 `class HTMLDialogElementImpl extends HTMLElementImpl { }`）。所以先写 `src/test-setup.ts` 的桩，再写测试。**桩只模拟「`open` 属性跟着方法变」**，不假装模态——焦点陷阱 / `::backdrop` / Esc 分发补不出来，那类结论仍靠真实浏览器截图
  - **环境按文件声明**（`// @vitest-environment jsdom`），默认仍是 node：原有 56 个纯逻辑用例不白白多付 jsdom 启动开销，也保留了「这个模块不该碰 DOM」的约束
  - **`vitest.config.ts` 单独一个文件**，不塞进 `vite.config.ts`：后者的 `server.proxy` 只为开发期代理，测试不连网络，带上它只会让人误以为测试会打后端
  - **`useAuth` 与 `api` 都 `vi.mock`**，但 `ApiError`/`describeError` 用 `importActual` 保留真实实现——否则错误文案的分支测不准
  - **写了 4 个控制实验证明测试会红**：① `setActionError` 改回 `setListError`（还原第六节那个真实缺陷）→ 2 个用例红；② 删掉禁用成功后的 `load()` → 1 红；③ `switchTab` 删 `setPage(1)` → 1 红；④ `ConfirmDialog` 删两处 `disabled={busy}` → 1 红。每次都还原并 `git status` 确认
  - **测试自己也暴露了一个我造的假状态**：第一版「auth 加载中」用例只设 `loading=true` 却留着 `me=ADMIN`，而真实 `AuthProvider` 里 `loading===true` 只出现在首屏（`me` 初值就是 null）。断言立刻失败，改成同时置 `me=null`——否则测的是个不可能出现的状态，结论没意义
  - **新增依赖 2 个 devDependency**：`jsdom@^25.0.1`、`@testing-library/react@^16.3.3`（`package-lock.json` +934 行，jsdom 依赖树大）。不进 bundle
  - **验证**：`tsc --noEmit` exit=0；`vitest run` **84 passed**；`vite build` exit=0（`index-CUDccxvE.js 202.63 kB │ gzip 65.84`，与改动前一致，说明测试代码没进产物）

- **2026-12-11（评审后修正）**：`#116` T5-07 评论软删除按 PO 评审意见补两处
  - **P1 级联删除全表扫**（成立）：`qa_init` 建 `qa_comment` 时 `parent_id BIGINT NULL`（`V202609010200__qa_init.sql:58`）上没有任何索引，只有 `PRIMARY KEY (id)` 与 `KEY idx_comment_question (question_id)`。而级联软删走 Spring Data 派生查询 `CommentJpaRepository.findByParentId(long)`，`CommentService.delete` 每删一条评论调一次。**`V202609010201` 加的 `idx_comment_question_alive (question_id, deleted_at)` 覆盖不到**——联合索引最左前缀是 `question_id`，按 `parent_id` 等值查用不上。新建 `V202609010202__qa_comment_parent_index.sql`：`CREATE INDEX idx_comment_parent ON qa_comment (parent_id);`。两条索引服务两条不同路径，不能互相替代
  - **P2 已删评论仍能被回复**（成立，是真实可达的竞态）：`CommentService.post` 取父评论原本没有过滤 `deleted()`，而同类的 `delete`（`:85`）刻意加了 `.filter(c -> !c.deleted())`，两处不对称。后果是父评论软删后仍能发二级回复 → 回复的 `parent_id` 指向已删评论 → 读模型 `deleted_at IS NULL` 把父评论滤掉 → 回复变孤儿；而 `QuestionDetailPage.tsx:180` 是平铺 `comments.map()` 不分组的，孤儿会显示成无主的顶层评论。「页面加载后、提交前父评论被别人删掉」就是真实路径。修法与 `delete` 对称，错误码仍用 `QA-1018`（语义就是「父评论不存在」）
  - **补 `CommentServiceTest#postingReplyToDeletedParentIsNotFound`**（发评论 → 删它 → 再回复它 → 期望 `QA-1018`），并断言 `comments.all()` 只有 1 条（无新增孤儿）、`findByParentId(parentId)` 为空、事件数仍是 1（失败的发帖不发事件）
  - **做了对照实验证明用例有效**：临时去掉 `.filter(c -> !c.deleted())` → `postingReplyToDeletedParentIsNotFound:132` 立即变红（`Tests run: 12, Failures: 1, Errors: 0`）；还原后全绿。不是摆设
  - **用例数 18 → 19**（`CommentServiceTest` 11 → 12），全量 **364 → 365**；`co-qa-application` 44 → **45**
  - **未改已有断言、未删测试、未加 `@Disabled`**

- **2026-12-10**：`#116` T5-07 评论软删除（PB-15，Must）
  - **卡面 3 处描述不准，按正确做法实现并在 PR 里单列**：① 第 2 步漏列 `deletedAt()` 访问器，但第 3.5 步的适配器代码直接调用它——不加编译不过，`Question.java:165`/`Answer.java:112` 都有先例；② 第 3 步只说 `CommentRepository` 加 `findByParentId`，实际两个实现（`CommentJpaRepository` 派生查询 + `QaTestFixtures.InMemoryComments`）都得改；③ 迁移额外加了 `idx_comment_question_alive (question_id, deleted_at)`
  - **适配器 `save` 的更新分支必须改**：原来是「有 id 就早退」，而软删除是「改」不是「增」。早退的话 `softDelete` 只改内存里的 `deletedAt`，数据库永远 NULL，删除功能静默失效；而测试替身 `InMemoryComments.save` 是无条件 `store.put`，反而全绿。改成与 `AnswerRepositoryAdapter` 同形状，更新分支只回写 `deletedAt` 一个字段（其余字段都是 `final`）
  - **幂等只有一条路径**：领域层 `softDelete` 不写「已删除就幂等返回」的分支，重复删除由应用层 `.filter(c -> !c.deleted())` 过滤后抛 `QA-4003`。依据是 `QA-4003` 定义字面就含「已删除」。两处都判会让同一结果有两条代码路径。`CommentDeleteTest#domainDoesNotGuardAgainstRepeatedDelete` 专门钉住
  - **新开 `QA-3005` 而不是复用 `QA-3003`**：`QA-3003` 的文案已被问题和回答两处共用，再塞进评论会让「一码多义」从 2 处涨到 3 处，前端无法按码区分是哪类内容被拒
  - **`QA-4003` 落地后 `QA-1018` 语义收窄**：`QA-1018` 只管「回复时父评论查不到」，`QA-4003` 管「删除时目标评论查不到或已删」，错误码对照表里写明分工。同时把表头统计从 62 码/90 处更新为 **64 码/92 处**，基线改为 `develop@4b0fda4`
  - **级联软删二级回复**：`Comment.post` 限制「只能回复顶层评论」，最多两层，成本只有一次 `findByParentId`。**级联时对回复传 `actorManagesCourse = true`**——操作人已通过父评论的权限校验，不该因为回复是别人写的就删不掉。`findByParentId` 不过滤 `deleted_at IS NULL`，级联要看到已删的回复避免重复 `softDelete`
  - **读模型测试断言 SQL 文本而非查数据**：`co-qa-infrastructure` 无测试库（全仓无 H2、无 Testcontainers 的 test 依赖），起真库只验一条 `WHERE` 成本远超收益；而「删掉的评论还能查出来」的根因**只可能**是 SQL 少了 `deleted_at IS NULL`。用 Mockito mock `NamedParameterJdbcTemplate` + `ArgumentCaptor` 抓 SQL，同时断言过滤条件挂在 `question_id` 之后、无 `JOIN`（防止把 `qa_question` 的 `deleted_at` 条件抄过来——两张表都有这个列名，抄错不报错但语义完全不同）
  - **新增 18 个用例**：`CommentDeleteTest` 8（domain）、`CommentServiceTest` +6（application）、`JdbcQaReadModelTest` 4（infrastructure，该模块原本没有 `src/test`）。已有测试零改动，只做了两处编译必要的适配（`InMemoryComments` 加 `findByParentId` 实现、`CommentServiceTest` 构造加 `identity` 参数）
  - **验证**：`mvn -B -o -f backend/pom.xml test` 全量 **364 全绿**（`co-qa-domain` 53 → **61**、`co-qa-application` 38 → **44**、`co-qa-infrastructure` 0 → **4**，其余不变）；`ArchitectureTest` 1/1 通过，`Comment` 只 import `shared.domain` 与 `shared.security`，无 Spring 注解

- **2026-12-10**：`#115` S5-06 管理页禁用违规账号（PB-40）
  - **后端 3 处小改**（与卡面第 2 步的方案一致）：`UserView` 末尾加 `UserStatus status`（**必须加在末尾**——record 按位置解构，插中间会让所有按位置传参的调用点错位）、`AdminUserService.java:124` 唯一构造点行尾补 `u.status()`（`git grep "new UserView"` 全仓只有这 1 处）、新增 `AdminUserListViewTest` 5 个用例
  - **控制实验证明测试真的钉住了行为**：把 `u.status()` 换成常量 `UserStatus.ACTIVE` 后，`disabledUserIsStillListedWithDisabledStatus:120 expected: DISABLED but was: ACTIVE` 与 `listCarriesStatusOfEachUser:102` 同时失败（`Tests run: 27, Failures: 2`）；还原后全绿。没有这一步，无法区分「测试通过」和「测试根本没断言」
  - **前端**：`AdminUserRow.status`、`api.adminDisable`（第三个参数 `{}` 不能省，`request` 靠 `body !== undefined` 决定要不要带 `Content-Type`）、`AdminPage` 两个 tab + 6 列表格 + 每行禁用按钮、新建 `ConfirmDialog.tsx`
  - **没照卡面用 `window.confirm`**：原生 confirm 由浏览器进程绘制、不在 DOM 里，**截图工具拍不到**，验收第 7 条要的确认框截图无法取证。改用原生 `<dialog>` + `showModal()`，保留焦点陷阱 / Esc / `::backdrop`，同时是普通 DOM 节点可断言可截图。Esc 走 `cancel` 时先 `preventDefault()` 再自己调 `onDismiss`，保证关闭路径唯一
  - **截图环节暴露了一个真实缺陷**（卡面第 4 条按字面验收会漏掉）：管理员禁用自己时后端返回 `ID-1007`，但**整张用户表被错误提示顶掉**，管理员看不到刚点的是哪一行、也无法继续操作别人。根因是 `listError` 一个变量同时承担「列表拉取失败」和「单次操作失败」，而渲染层是 `listError ? <错误> : <表格>`——**一个提示把整页功能废掉了**。修法：拆成 `listError`（只有它能替换表格）与新增 `actionError`（只显示在表格上方，表格保留），两个变量的 javadoc 都写明了理由，防止以后有人合并回去。修复前后各截了一次图对照
  - **验收 8 条全部对照**（见 `docs/交付记录/qwerbnmv/T5-06-admin-disable-user/README.md` 第三节）。第 3 条「禁用后立即无法登录」是**实测**：脚本用被禁用账号走真实登录接口拿到 `{"status":401}`，前端提示「账号或密码错误」——这是 `AuthController.java:98-102` 把所有 `AuthenticationException` 统一转成 `BadCredentialsException` 的**有意行为**（防账号枚举），不是 bug
  - **第 5 条「刷新后标记依然在」用硬刷新取证**：`Network.setCacheDisabled` + 带 cache-busting 参数的 `Page.navigate`，断言 `hasOffBadge: true` / `rowDisabledClass: true` / `hasDisableButton: false`，证明标记来自服务端 `status` 而非本地状态
  - **截图 6 张**（卡面要求 3 张）：列表 / 确认框 / 禁用成功 / 硬刷新后持久化 / 被禁用账号登录被拒 / 禁用自己报错且表格保留
  - **脚本 5 个坑都记进了交付记录**：vite 只监听 IPv6 `[::1]`（`127.0.0.1` 拒连）；`Page.navigate` 后立刻点 tab 会点空（异步导航，第一轮还在旧文档，点 active 的按钮被 `switchTab` 的 `next === verifiedTab` return 掉）；`Page.reload` 紧跟 `Page.navigate` 互相打断；禁用是**单向门**（后端无 enable 端点，`UserStatus` 只有 `{ACTIVE, DISABLED}`，重跑前需手工 `UPDATE id_user SET status='ACTIVE'`）；`Set-Content -Encoding UTF8` 在 PS 5.1 会加 BOM 并把中文写坏
  - **验证**：`tsc --noEmit` exit=0、`vite build` exit=0（`index-D-gBnNnO.js 196.30 kB │ gzip 64.13`）、`mvn test -pl co-identity/co-identity-application -am` **27 全绿**、`ArchitectureTest` 1/1
  - **rebase 到 `#126` 合并后的 develop（`17b5aac`）**：`docs/progress/qwerbnmv.md` 与 `frontend/src/api.ts` 各有一处冲突。前者按「两条都保留、按日期倒序」合并；后者是 `#125`（课程页）也动了同一批接口，git 自动合并成功（新增的 `courses`/`myCourses`/`joinCourse`/`editQuestion`/`editAnswer` 与 `adminDisable` 分处不同行段，无重叠）

- **2026-12-06（复审后修正）**：`#65` 按复审意见（`D:\qq\PR104-复审意见.md`）补两个非阻塞的并发收尾
  - **复审结论**：上一轮 2 个 P1 都改到了根上，P2-3/P2-5/P3-2/P3-8 都能对上，P2-4/P2-6 的取舍被接受；剩两个非阻塞建议
  - **建议 1：绝对数刷新与 SSE 负增量仍可能乱序**（成立）。两个坏情况：① 绝对数先落地成 0、随后 `-2` 到达 → `0 + (-2) = -2`，徽章渲染条件是 `unread > 0`，负值让红点直接消失，后续 `+1` 从 -2 加到 -1 仍不显示；② 绝对数请求在途期间有增量到达时，这份绝对数是否已含那条增量不确定（服务端推增量在事务提交**之前**），覆盖会引入 ±1 误差且方向不定。**改法**：新建 `frontend/src/unreadCount.ts` 抽三个纯函数——`clampUnread`（非负有限数）、`applyDelta`（钳到 0）、`canAcceptAbsolute(seqAtRequest, seqNow)`（请求发出到响应落地之间有增量插进来就放弃这次覆盖）。`App.tsx` 里用 `deltaCount` 计数器实现，三条绝对数来源（初始 refresh / `unreadBus` / 120 秒对账）全部走 `applyAbsolute` 判干净后再写。**没选「读操作后推 baseline」那条**：要给 `NotificationPushPort` 加方法、改动面比当前方案大，而当前方案已经能保证不出现负值
  - **建议 2：`register` 的 `registeredAt.put` 与 `activeConnections.increment` 仍在 `compute` 外**（成立，与 P2-3 同类）。交错：`compute` 已把 emitter 放进 set，但这两步还没执行；此刻心跳或推送发现写失败调 `remove` → 从 map 看得到它 → 先 `decrement`、再 `registeredAt.remove`；`register` 随后才 `increment` 并 `put` → Gauge 停在 1 而 map 里没有连接，`registeredAt` 还留一条永不清理的映射。**改法**：把 `registeredAt.put` / `incrementAndGet` / 淘汰者的 `registeredAt.remove` + `decrementAndGet` 全部挪进 `compute` 回调；`remove` 的 `registeredAt.remove` 与 `decrementAndGet` 也挪进 `computeIfPresent`，两边对称。**只有淘汰者的 `complete()` 留在锁外**——那是 I/O，不该在 `ConcurrentHashMap` 的 key 锁里做
  - **新增 `trackedCount()`**（包级可见，只给测试）：返回 `registeredAt.size()`。它必须始终等于 `connectionCount()`，两者不等就是「计数对、序号表残留」——只看 `countFor` 发现不了这种残留（集合里确实没这条连接了）
  - **新增 4 个后端用例**（`SseNotificationPusherTest` 18 → **22**）：`registerKeepsCounterAndTrackingTableInSync`、`evictionShrinksTrackingTableToo`、`concurrentRegisterAndRemoveKeepAllThreeViewsConsistent`（200 轮 × 8 线程，断言集合/计数/序号表三视图全归零）、`concurrentRegisterAtLimitKeepsThreeViewsConsistent`（24 线程打向 10 条上限，三视图都停在 10）
  - **新增 12 个前端用例**（`unreadCount.test.ts`）：`clampUnread` 4 条（正常值/负数/非有限数/小数不取整）、`applyDelta` 5 条（正增/负增/减到 0 为止/钳住后能正常往上走/0 不变）、`canAcceptAbsolute` 3 条（无增量接受/有增量放弃/计数回退放弃）
  - **验证**：后端全量 **346 全绿**（`co-discovery-interfaces` **28**，其余不变）；前端 `tsc --noEmit` exit=0、`vitest run` **56 passed**、`vite build` exit=0（66 modules，`index-DUwbfD9O.js 194.30 kB │ gzip 63.35`）

- **2026-12-05（评审后修正）**：`#65` 按评审意见补齐（PR #104）
  - **P1-1 红点只涨不降**（评审的必改项，属实）：`NotificationsPage` 调 `api.readAll()` 只刷新列表，`Header` 的红点除了建连基线与 SSE 增量之外没有任何刷新入口，SSE 正常时红点只能加不能减。**服务端补负数增量**：`NotificationService.markRead` 在 `wasUnread` 为真时推 `-1`、`markAllRead` 在 `affected > 0` 时推 `-affected`；**前端补信号**：`NotificationsPage` 动作成功后经新建的 `unreadBus` 发一次「变了」，`Header` 收到后重新取绝对数。**发信号而不自己算减法**——页面只知道「动作发生了」，不知道服务端实际影响几条（可能 affected=0），自己减会和 SSE 推来的负数叠加减两次。两个「只在真变化时推」的判断也是必须的：重复点「标为已读」若每次都推 `-1`，红点会越减越小甚至变负
  - **P1-2 nginx 没适配 SSE**（必改项，属实）：`deploy/nginx.conf` 的 `location /api/` 只有 `proxy_read_timeout 30s`，心跳 20 秒只差 10 秒余量，且没有关缓冲。新增 `location = /api/v1/notifications/stream`（精确匹配，优先级高于前缀匹配），四条差异各有理由：`proxy_buffering off`（nginx 默认攒满缓冲区才发，SSE 每条几十字节，攒满 4k 要等很久，红点看起来是死的）、`proxy_cache off`、`proxy_read_timeout 1h`、`proxy_http_version 1.1` + `proxy_set_header Connection ""`（1.0 不支持 chunked），外加 `gzip off`（gzip 会攒数据等压缩比）。**做了对照实验**：临时删掉 SSE 段重建容器 → 40 秒内**一个事件都收不到**（连响应头都没返回）；恢复后 baseline 16 ms、两次心跳 4.5 s / 24.5 s、存活 40 s 全通过
  - **P2-3 丢连接竞态**（属实）：原 `remove` 是「`emitters.remove(emitter)` → `decrementAndGet` → 判空 → `connections.remove(userId, emitters)`」四步非原子。交错：摘除线程判空为真之后、真正执行 `remove` 之前，注册线程往**同一个 set** 里 add 了新连接，随后整个 set 被删掉 → 新连接收不到推送、Gauge 已 +1 且永不 -1。两参 `remove(key, value)` 只能防「值被换成另一个 set」，防不住「往同一个 set 里 add」。改法是把整个摘除塞进 `computeIfPresent`、把注册塞进 `compute`，两个写操作抢同一把 key 锁；用 `boolean[] removed` 带出「是否真删掉」再决定要不要动计数。新增 `concurrentRegisterAndRemoveEndsAtZero`（200 轮 × 8 线程）与 `newConnectionSurvivesConcurrentCleanupOfOldOne`（`CountDownLatch` 对齐两线程）两个用例钉住
  - **P2-5 只 catch 两种异常**（属实）：原 catch 是 `IOException | IllegalStateException`，而调用点在 `NotificationProjector` 的事务里，漏一种就会冒泡 → 通知事务回滚 → OutboxRelay 重试 → 同一异常再抛一次形成循环。改为 `IOException | RuntimeException`，心跳同样改（任何未预期异常都不该让整个心跳循环中断）
  - **P2-6 登出/禁用不关其他标签页 SSE**：**决定不修**，写进 `NotificationSseController` 的「已知限制」。三条理由：① 红点推的是「你有几条未读」，数据在账号被禁用前本就属于该用户，泄露面为零；② 真要做需把 `SessionRevoker` 与 `SseNotificationPusher` 串起来，而 `co-identity` 不应依赖 `co-discovery`（`ArchitectureTest` FF 规则也不允许），正确位置是共享内核发 `SessionRevokedEvent`、两模块各自订阅——那是跨模块重构；③ 心跳会持续探测，会话失效后下一次写若被容器拒绝，连接会被正常清理
  - **P2-4 基线重复计数窗口**：不修，但在 `NotificationPushPort` 的 javadoc 写清「已知限制」与三个收敛点（重连必得新基线、标记已读推负数顺手拉回累计误差、刷新页面重新取绝对数），误差幅度个位数、只影响红点显示。彻底消除需 `TransactionSynchronization.afterCommit` + 事件序号
  - **P3-2 每用户连接数无上限**：加 `MAX_CONNECTIONS_PER_USER = 10`，超限**淘汰最旧一条**而不是拒绝——不让「开第 11 个标签页」变成打不开页面。**最旧判定不能靠 `Set` 迭代顺序**：`ConcurrentHashMap.newKeySet()` 的顺序取决于 hash，按 `iterator().next()` 会淘汰掉刚建的那条而留下僵尸（`registerBeyondLimitEvictsOldest` 第一次跑就是这么失败的），改为维护 `registeredAt` + `AtomicLong sequence` 按序号取最小
  - **P3-1 Controller 无测试**：新增 `NotificationSseControllerTest` 6 用例（`streamRegistersConnection` 走 MockMvc `request().asyncStarted()`、`streamPushesBaseline`、`streamPushesZeroBaseline`、`streamKeepsConnectionWhenUnreadCountFails`、`baselineFailureCleansUpThroughDeliver`、`baselinePayloadFieldName`）
  - **P3-3 初始 HTTP 与 SSE 覆盖竞态**：`Header` 里加 `baselineReceived` 标志，SSE 已给过基线后早先发出的 `unreadCount` 响应不得覆盖它
  - **P3-4 `JSON.parse` 无兜底**：`unreadStream.ts` 抽出 `readNumber(event, field)`，`try/catch` + `Number.isFinite` 双重校验。反代注入 HTML 错误页时 `JSON.parse` 会抛异常打断回调，`count` 为 `undefined` 会让红点显示 `NaN`。**坏载荷不能当基线用**：0 会抹掉红点。新增 4 个用例
  - **P3-7 注释「四条路」**：实际五条，`NotificationSseController.java:34` 改「五条路径（完成/超时/错误/写失败/心跳探测失败）」
  - **P3-8 体积数字错**：评审发现 `frontend/src/unreadStream.test.ts` 197 行被算进了「生产代码」。按 `git diff --numstat` 重新分类
  - **顺手修的一处真实缺陷**：基线推送原来直接 `emitter.send(...)`，绕过了 `deliver` 里的清理逻辑（摘连接 + `completeWithError` + 记 failed 计数），写失败会留下计数对不上的幽灵连接。改为走 `pusher.deliver`
  - **`deliver` / `probe` 拆分**：`send(event, true)` 计入 `pushed_total`，`send(event, false)` 不计。心跳用 `probe`——该指标的语义是「用户可见的推送条数」，心跳只是探活，计入会随在线时长线性膨胀把真实推送量淹掉。这个拆分是 `streamPushesBaseline` 断言 `pushed_total == 1.0` 失败后才想明白的
  - **另加常驻对账**：`Header` 每 120 秒拉一次绝对数。两个原因——反代若吞掉 SSE 事件，连接看起来是好的也不报错，红点会永久停住；P2-4 的事务前推送误差不会自己消失。间隔取 120 秒而非 30 秒：这是纠偏不是主通路
  - **端到端复验**（`verify-65-fixes.mjs`，走真实 nginx + backend 而非 dev server）：`baseline {"count":1}` → `{"delta":1}` → `read-all {"updated":2}` → `{"delta":-2}`，流上收支 `1 + 1 - 2 = 0` 且实际未读数 0；5 条并发连接 gauge 峰值 5、断开后收敛 0
  - **这个脚本前后错了四次，都记进了交付记录**：① 指标打 nginx 的 `/actuator/prometheus` 404（nginx 只暴露 `/actuator/health`，有意如此），改直连 8080；② `destroy()` 后立刻读 gauge 误判 FAIL（容器要等心跳才发现），改轮询等收敛；③ 复用登录时的 CSRF cookie 间歇性 403，改成每次写前重新 `GET /auth/csrf`（与前端 `api.ts` 一致）；④ 断言依赖「读 `before` 快照的时机」，而 outbox relay 异步投递会让快照为 0，改成断言「流上收支平衡」与投递时序解耦
  - **验证**：后端全量 **342 全绿**（`co-discovery-application` **80**、`co-discovery-interfaces` **24**，其余不变）；前端 `tsc --noEmit` exit=0、`vitest run` **44 passed**（`unreadStream.test.ts` 15 + `markdown.test.ts` 29）、`vite build` exit=0

- **2026-12-05**：`#65` T4-06 通知红点 SSE + 问题列表压测（PB-43 + PB-45）
  - **SSE 用端口隔离框架类型**：新建 `NotificationPushPort`（`@FunctionalInterface`，`pushUnreadDelta(long, int)`），应用层只认这个抽象。`SseEmitter` 是 `spring-webmvc` 的类型，`co-discovery-application` 的 pom 里根本没有 spring-web，硬塞会破坏「应用层能脱容器单测」这条架构约束。具体用 SSE、WebSocket 还是长轮询由接口层决定
  - **只推增量不推绝对数**，三个理由：① 推送发生在事务内，此时查 `countUnread` 会读到未提交行；② 多标签页各推绝对数会互相覆盖，晚到的旧值让红点倒着走，推 +1 让各标签页本地累加天然一致；③ 建连时单独推一条 `baseline` 把计数摆正
  - **保留 `NotificationProjector` 的二参构造**（`this(notifications, identity, NotificationPushPort.NOOP)`），否则 `NotificationProjectorTest` 与 `ProjectorIdempotencyTest` 的现有调用全部编译失败——违反「不改已有测试」规约。三参构造加 `@Autowired`，因为 Spring 遇多构造器必须显式指定
  - **心跳是实测发现必须加的**：最初的清理路径只有 `onCompletion`/`onTimeout`/`onError`/写失败四条。诊断脚本记录到浏览器 `Page.navigate` 会直接丢弃 `EventSource`，但容器**不会**因此回调 `onCompletion`——它要等这条异步请求真正要写数据时才察觉。结果每跳一次页面就留一条要等 30 分钟超时才回收的死连接。加 `@Scheduled(fixedDelay = 20_000)` 心跳后，僵尸存活时间从 30 分钟压到一个心跳周期（诊断记录：修复前 +5s/+20s/+91s 恒为 3 条；修复后 3 → 1 并长期稳定）。第二个好处是避免反代掐掉空闲连接
  - **`remove` 必须幂等且用两参重载**：`Set.remove(emitter)` 的返回值判断是否真删掉，只在真删掉时 `decrementAndGet`，重复回调不会把 Gauge 减成负数；`connections.remove(userId, emitters)` 若写成单参，期间刚建立的新连接会被一起抹掉，那条连接从此收不到推送
  - **`useEffect` 依赖 `me?.id` 而非整个 `me` 对象**：`AuthProvider.refresh()` 每次都 `setMe(await api.me())`，即使内容一样也是新引用，依赖对象会让 effect 每次刷新后重跑、SSE 断开重连一次。这个 bug 在开发模式下被 StrictMode 的双挂载掩盖，是靠服务端连接数日志才发现的
  - **前端处理「基线与增量乱序」**：`unreadStream.ts` 用 `pendingDelta` 缓冲，基线未到时先攒着，基线落地时一次性补加（用例断言 5 + 2 = 7）。`close()` 后仍可能有排队事件送达，三个 handler 开头都加 `if (closed) return` 守卫
  - **`EventSource` 能直接用**：会话凭证是 HttpOnly `SESSION` Cookie，同源自动携带。但若将来改 Bearer 头就走不通，需换 `fetch` + `ReadableStream`，已写进注释。`/stream` **不加进 permitAll**，未登录返回 401 而非空流
  - **压测**：三档（10/50/100 并发 × 60 秒）共 202,878 次请求 **0 失败**，QPS 593.3 / 1,401.2 / 1,454.5，P99 31.1 / 69.9 / 145.3 ms。50 并发后吞吐饱和（并发翻倍 QPS 只涨 3.8%、延迟翻倍），瓶颈定位为本机单实例 + 压测脚本同机抢 CPU，**报告里明确不外推到生产容量**
  - **缓存命中率 99.99%**（202,848 命中 / 30 回源）直接回答验收第 6 条。`RedisQuestionListCache` 新增 `co_qa_list_cache_total{result}` 计数器；踩坑：三个 Counter 各写不同 `description`，而 Micrometer 同名指标只有一条 HELP，导致 hit/miss 也显示成「读写异常次数」，改为共用同一句
  - **SSE 验收三项实跑取证**：红点延迟 **309 ms**（要求 ≤1000）、断网 10 秒后连接数 1 → 1（增量 0，无重复连接）且推送仍生效、登出后 1 → 0 回到基线。取证脚本两个坑：① 两个标签页共享 Cookie 罐，登录 B 会覆盖 A，改用「浏览器页面收通知 + Node 独立 Cookie 罐发动作」；② 必须挑 A **本人提的**问题作答，第一次随手取列表第一条（王老师提的）出现「接口 200 但红点不动」的假阴性。登出必须点真实「退出」按钮，直接 `fetch('/auth/logout')` 不走 `setMe(null)`，effect 不清理
  - **`load-test.ps1` 必须 UTF-8 with BOM**：PS 5.1 读无 BOM 脚本按 GBK 解码，中文注释被拆坏后报一连串假语法错误
  - **验证**：后端 `mvn -B -o -f backend/pom.xml test` 全量 **325 全绿** —— `co-discovery-application` **73**（含新增 `NotificationProjectorPushTest` 5）、`co-discovery-interfaces` **14**（新增 `SseNotificationPusherTest` 14）、其余模块数字不变；前端 `tsc --noEmit` exit=0、`vitest run` **40 passed**（`unreadStream.test.ts` 11 + `markdown.test.ts` 29）

- **2026-12-03**：删除 CI 的 `SPRINT_MODULES` 白名单，阶段 2 / 阶段 4 改全量（tech-debt A9 收口，PO 批准方案 D）
  - **问题**：`ci.yml` 顶部的 `SPRINT_MODULES` 是「当前 Sprint 必须全绿的模块」白名单，阶段 2（单元测试）与阶段 4（覆盖率门禁）都写 `-pl "$SPRINT_MODULES" -am`。白名单外的模块**测试在 CI 上一条都不执行**
  - **实际盲区是 3 个模块 / 153 个测试**：`co-discovery-application` 68 + `co-discovery-domain` 63 + `co-identity-application` 22。`co-bootstrap` 的 `ArchitectureTest` 不在此列——阶段 3 用 `-pl co-bootstrap -am -Dtest=ArchitectureTest` 单独跑，一直在拦
  - **为什么选删变量而不是加模块**：`#91` 的第 1 步与验收第 1 条写的就是「删掉该变量、`ci.yml` 里搜不到 `SPRINT_MODULES`」。按「往白名单加模块」的方向走，明天做 `#91` 还要再删一次，同一个文件改两遍。而且 `docs/team-agreement.md:30` 的 400 行约定并非门禁，`#91` 才是这条债的正式归宿，提前走到终态不浪费
  - **改法**（`.github/workflows/ci.yml`）：删掉 `env.SPRINT_MODULES` 整块（含 4 行历史注释）；阶段 2 改 `mvn -B -f backend/pom.xml test`，步骤名从「单元测试（Sprint 范围）」改「单元测试」；阶段 4 去掉 `-pl "$SPRINT_MODULES" -am`，步骤名从「覆盖率门禁（Sprint 范围）」改「覆盖率门禁」。注释里也清掉这个变量名，保证 `git grep SPRINT_MODULES -- .github` 无命中
  - **不改的**：阶段 3 架构检查（本来就是全量）、阶段 5 集成测试（Testcontainers 修复与门禁收紧属另一张卡 PR-B，不夹带）
  - **验证**：`mvn -B -o -f backend/pom.xml test` 全量 27 模块 **306 全绿**、BUILD SUCCESS；`mvn -B -o -f backend/pom.xml verify -DskipITs -Djacoco.skip=false` 全量 BUILD SUCCESS 且 `All coverage checks have been met.`（阈值仍是 0，覆盖率数字见 PR 里的实测表）
  - **同步更新的文档**：`docs/tech-debt.md` 的 A2 与 A9 标为完成并写明结论；`README.md` 的「质量门禁」代码块改成全量命令；`docs/adr/009-渐进式质量门禁.md` 顶部加状态更新块，说明该 ADR 的终态已到达、第 1/2 条与「演进计划」表是历史决策记录而第 3/4/5 条与红线仍然有效

- **2026-12-02**：修复分页 `total` 被归零的读路径缺陷（Discovery + Q&A 同一缺陷两个实例）
  - **缺陷**：`DiscoveryQueryService.search` 与 `QuestionQueryService.list` 都在「本页为空」时返回 `PageResult.empty(page, size)`，而 `PageResult.empty` 的 `total` 恒为 0（`PageResult.java:13-15`）。但端口的 `COUNT(*)` 与当页查询是**两条独立 SQL**（`AbstractJdbcSearchAdapter.java:61` 与 `:63-67`、`JdbcQaReadModel.java:45` 与 `:46-48`），所以「本页为空、总数 57」是完全合法的状态——翻到超出范围的页、或筛选后行数变少时就会出现
  - **为什么必须修而不是「无害」**：前端 `QuestionListPage.tsx:82-88` 靠 `result.total > 0` 决定要不要纠正页码。`total` 变 0 → 不纠正 → 用户手改 URL 到第 10 页（实际只有 6 页）时显示「没有匹配的问题，换个关键词试试」，而实际有 57 条。演示被问「搜索怎么坏了」就是这个
  - **改法是「本页为空就跳过 Identity」这个优化与「total 归零」解耦**：改成 `return new PageResult<>(List.of(), hits.total(), hits.page(), hits.size());`（Q&A 侧用 `rows.total()`）。原意「没有命中就不必再查 Identity」保留——测试断言 `identity.findUsersCalls` 仍为空
  - **两个实例一起修**：只修 Discovery 会让 Q&A 问题列表页留着同样的坑，答辩换个页面就被问到。两处各一行 + 各一条测试
  - **测试是新增，不是改旧用例**：`searchReturnsEmptyPageWhenNoHit` 与 `listDoesNotCacheEmptyResult` 的断言 `total().isZero()` **本身是对的**——它们用的夹具 `withHits()`（`QueryTestFixtures.java:38-42` 把 `total` 设成 `items.length`）与 stub 的 `filtered.size()` 都产生**合法 0**（真的没有命中），不是被压成 0。所以不能也不该改这两条断言（改了违反「不改已有断言」规约），只新增 `searchKeepsTotalWhenPageIsBeyondRange`（`total = 57`）与 `listKeepsTotalWhenPageIsBeyondRange`（`total = 1`）
  - **先复现再修**：两个新用例在修复前分别报 `expected: 57L but was: 0L` 与 `expected: 1L but was: 0L`，修复后全绿。不留「改了但没证明原来真的错」的空白
  - 验证：`mvn -B -o -f backend/pom.xml test` 全量 **306**（`co-shared-kernel` 2 / `co-identity-domain` 17 / `co-identity-application` 22 / `co-qa-domain` 53 / `co-qa-application` **38** / `co-reputation-domain` 15 / `co-reputation-application` 27 / `co-discovery-domain` 63 / `co-discovery-application` **68** / `ArchitectureTest` 1），全 0 Failures 0 Errors，BUILD SUCCESS

- **2026-12-01**：`#61` T4-02 Discovery 查询用例：搜索与相关问题推荐（PB-39）
  - **作者信息用 `findUsers` 批量取，不用 `findUser` 逐条查**：一页 20 条命中就是 20 次查询，是教科书级的 N+1。`authorIds()` 用 `LinkedHashSet` 而不是 `HashSet` 去重——去重是为了让 `IN (...)` 的参数列表不重复，用 `LinkedHashSet` 是为了让生成的 SQL 参数顺序稳定，出问题时能对着日志复现。测试里用 `findUsersCalls` 记录每次批量查询收到的 id 集合，直接断言「3 条命中只查 1 次、且 id 是去重后的 `[10, 11]`」
  - **作者不存在时给「已注销用户」占位，不让整条搜索结果消失**：`SearchResultView.Author.of(id, null)` 返回 `(id, "已注销用户", "STUDENT", false)`。文案刻意与 `co-qa` 的 `AuthorView.of` 完全一致——两个上下文各写一份映射，若各自演化，同一个已注销用户会在「问题详情」和「搜索结果」里显示成两种说法。这条约定单独用 `SearchResultViewTest` 钉住，改文案时至少有一处会红。注意占位仍保留真实 id（不是 0），前端可能用它做跳转
  - **`related` 的候选放大倍数 `CANDIDATE_MULTIPLIER = 2`**：端口 `findCandidatesSharingTags` 返回的是数据库能算的粗略序（共享标签数降序），而 `RelatedQuestionPolicy.rank` 还要按 Jaccard、得分、已采纳三级排序。若端口只给 `limit` 条，排序阶段没有换手余量——一个标签高度重合但得分低的问题会把真正该推荐的挤出候选集
  - **`limit * 2` 必须防溢出**：`limit` 接近 `Integer.MAX_VALUE` 时直接相乘会溢出成负数，端口层拿到负数很可能拼出 `LIMIT -2` 这类非法 SQL。`candidateLimit()` 在乘法前先判 `limit > Integer.MAX_VALUE / CANDIDATE_MULTIPLIER`，溢出时夹到 `Integer.MAX_VALUE`。有专门用例 `relatedDoesNotOverflowCandidateLimit`
  - **`limit <= 0` 返回空列表而不是抛异常**：REST 层的 `limit` 查询参数传 0 或负数属于「不要结果」，不是参数错误。同时这个短路发生在查端口之前——`relatedRespectsNonPositiveLimit` 断言 `tagQueries` 与 `candidateLimits` 都是空的，即一次查询都没发
  - **标签为空时短路**：没有标签的问题谈不上「标签相似度」，直接返回空列表，不继续查候选（`relatedReturnsEmptyForUnknownQuestion` 断言 `candidateLimits` 为空）
  - **空命中时不查 Identity**：`search` 在 `hits.items().isEmpty()` 时直接 `PageResult.empty(page, size)`，省一次无意义的 `findUsers` 往返
  - **`total` 透传端口值而不是用本页条数**：`searchKeepsTotalFromPort` 用「本页 2 条、总数 57」验证 `total` 与 `totalPages()`（29）不被本页长度覆盖，否则前端分页条会以为只有 1 页
  - **测试替身文件命名为 `QueryTestFixtures` 而不是 `DiscoveryTestFixtures`**：`#93` 已经新建了同路径的 `fake/DiscoveryTestFixtures.java`（内含 `RecordingIndex` 与 `InMemoryProcessed`），同包同名类无法共存。改名后两个 PR 互不冲突，且我的替身专注读路径（`StubSearchPort` / `StubSearchIndex` / `StubIdentity`），职责也不重叠
  - **替身里写方法记成列表而不是抛异常**：`StubSearchIndex` 的 7 个写方法一律往 `unexpectedWrites` 里追加方法名。抛异常会掩盖「到底调了几次」这个信息，记成列表则能在断言里同时看清「调了没有」和「调了几次」
  - **第 3 部分（投影幂等测试）当时为什么没做**：卡面要求「若 `T4-07`/`T4-08` 尚未合并，这部分测试可先写骨架并标注依赖，但不能删掉或跳过」。但 `#93`/`#94` 各自已经写了 `SearchIndexProjectorTest`（11 个用例，含 `duplicateEventIsIgnored`）与 `NotificationProjectorTest`（11 个），且它们修改的正是 `SearchIndexProjector`/`NotificationProjector` 与各自的 fake。我再写一份只能造出文件级冲突，合并顺序会变成「谁的 fake 覆盖谁」。因此本卡先只做第 1、2 部分，第 3 部分等 `#93`/`#94` 合并后单独补（已在 PR 描述与本文件「卡在哪」写明）
  - 验证：`mvn -B -o -f backend/pom.xml test -pl co-discovery/co-discovery-application -am` → `co-shared-kernel` 2 / `co-discovery-domain` 63 / `co-discovery-application` **22**（7 + 10 + 5），全 0 Failures 0 Errors，BUILD SUCCESS；`ArchitectureTest` 1/1（`Time elapsed: 4.118 s`）

- **2026-12-02**：`#61` 第 3 部分补齐：投影幂等测试（`ProjectorIdempotencyTest`，16 个用例）
  - **两个投影器用的是两套不同的幂等机制，不能写成同一句话**：`SearchIndexProjector` 走 `ProcessedEventStore.markProcessed(eventId, consumer)`，键是 `(eventId, consumer)`，与收件人无关；`NotificationProjector` 走 `notifications.exists(eventId, recipientId)`，键是 `(sourceEventId, recipientId)`。对前者「重复投递只生效一次」意味着只写一次投影，对后者意味着「每个收件人各收到一条、且都不重复」。测试分成两个 `@Nested` 类分别钉住，若合并成一句断言就会掩盖真实差异
  - **去重不能过度：内容相同但 eventId 不同的事件必须都生效**：用户发帖、删掉、再发一帖，正文一模一样但是两条真实业务事件。若实现按内容去重，第二帖永远不会进搜索索引。`dedupKeyIsPerEventNotPerPayload` 在搜索侧断言 `inserts` 有 2 条，在通知侧断言收到 2 条通知
  - **去重键必须带 consumer**：搜索投影与通知投影会收到同一批事件，若去重键只有 eventId，先跑的消费者会把事件「吃掉」，后跑的永远收不到。`dedupKeyIsScopedToThisConsumer` 先手动 `processed.markProcessed("e-post", "some.other.consumer")` 再投递，断言本消费者仍然处理
  - **`markProcessed` 的参数顺序单独钉一条**：`SearchIndexProjector` 原始 TODO 注释写的是 `markIfAbsent(CONSUMER, e.eventId())`，方法名和参数顺序都不对。照着抄写反后，去重仍然「看起来能用」（同一事件仍被折叠），只是不同消费者之间会互相吃掉对方的事件——这类 bug 只在多消费者场景暴露。`markProcessedTakesEventIdThenConsumer` 用四个方向的组合（同消费者同事件、同消费者异事件、异消费者同事件）把契约钉死
  - **计数器的幂等比插入的幂等更值得单独钉**：`duplicateVoteIsIgnored` 单独测 score 不重复累加。score 是计数器，重复累加会让排序结果一路偏移且**无法回滚**；而 insert 重复顶多是多一条能被删掉的记录。`duplicateDeleteIsIgnored`、`duplicateAcceptanceIsIgnored`、`duplicateBountyEventsAreIgnored` 同理
  - **九类事件全量重复投递一遍**：`everyEventTypeIsProcessedExactlyOnce` 用 `List<Runnable>` 把九个处理器各投两次，逐项断言「每类只生效一次」。单条用例只能证明某一条路径，这条能证明「所有处理器都记得加 `firstTime()` 守卫」——漏掉任何一处的 `if (!firstTime(e)) return;` 都会在这里红
  - **通知侧：一个事件可以合法地通知多人**：`dedupKeyIncludesRecipientSoDistinctRecipientsAreKept` 用一条 @ 了两个人的评论投两次，断言结果仍是「两个人各一条」（既不能塌成 1 条，也不能涨成 4 条）。若去重键只有 eventId，第二个人就收不到通知
  - **重放不能改动已读状态**：`replayDoesNotTouchExistingRow` 先投递、把通知标已读、再重放同一事件，断言 id 不变且 `read()` 仍为 `true`。实现里 `notify()` 是先 `exists()` 再 `save()`，这条钉住「命中已存在时直接 return 而不是覆盖」
  - 验证：`mvn -B -o -f backend/pom.xml test -pl co-discovery/co-discovery-application -am` → `co-discovery-application` **67**（`DiscoveryQueryServiceTest` 7 + `RelatedQuestionServiceTest` 10 + `SearchResultViewTest` 5 + `SearchIndexProjectorTest` 12 + `NotificationProjectorTest` 11 + `NotificationServiceTest` 6 + `ProjectorIdempotencyTest` 16），全 0 Failures 0 Errors，BUILD SUCCESS；`ArchitectureTest` 1/1（`Time elapsed: 3.944 s`）；`git grep 'TODO.S3' -- backend` → **none（归零）**

- **2026-11-30**：`#63` 前端体验升级：分页 / 骨架屏 / 错误重试 / Markdown 预览（PB-42）
  - **分页的 `page`/`size` 放 URL 而不是组件 state**：卡面要求「刷新不丢」，state 做不到；顺带解决分享链接与浏览器前进后退。`positiveInt()` 把 URL 值夹到合法范围（`?page=abc`、`?page=-3`、`?size=9999` 都要夹住，否则要么 400 要么一次拉几百条），上限 `MAX_SIZE = 50` 与后端 `PageRequest` 对齐；`page` 另有 `MAX_PAGE = 10_000` 的上界，否则 `?page=999999999` 会先原样打到后端算一次巨大 offset 再被越界纠正，那一次请求白花
  - **页码越界要主动纠正**：用户在 `?page=3` 时勾选「仅看未回答」结果只剩 1 页，停在 3 会看到空白。加载完成后 `page > totalPages` 就用 `setSearchParams(..., { replace: true })` 回退到最后一页；用 `replace` 是为了不把纠正动作塞进历史记录，否则按返回键会在两个页码间来回弹
  - **改筛选条件时回第 1 页**（`changeFilter`）：不重置的话，停在第 3 页改筛选很可能直接落到空列表，看起来像筛选没生效
  - **`ErrorState` 与 `ErrorBoundary` 分成两个组件**而不是一个：前者接请求失败，后者接渲染期异常。两者的兜底界面**都提供重试**，区别在语义——前者重试「再发一次请求」，后者重试「再渲染一次」（脏数据引起的渲染异常重渲染即可恢复，真正的代码 bug 会立刻再崩，界面提示用户换页面）。**自我修正**：第一版 `ErrorBoundary` 里其实渲染了重试按钮，但 PR 描述、交付记录 README、`ErrorState` 注释三处都写着「不提供重试」，属于文档与实现的直接矛盾，评审指出后统一为「都提供、语义不同」
  - **重试必须先清 `error` 再递增 `reloadKey`**：渲染分支是 `error ? <ErrorState/> : ...`，只递增 key 不清 error 的话点完按钮画面毫无变化，用户会以为按钮失灵。**自我修正**：第一版三处（列表/详情/声誉）都只递增了 key
  - **`ErrorBoundary` 的 `resetKey` 用 `location.pathname`**：用户从出错页面点到别的路由时自动复位，否则错误状态会一直粘着，看起来像整个站点都坏了
  - **marked 18 已移除 `sanitize` 选项**（`sanitize`/`mangle`/`headerIds`/`baseUrl` 全删了），卡面建议的「用 marked 的 sanitize」在这个版本不可用。实测默认 renderer 有三个穿透：`<script>` 原样输出、`[x](javascript:...)` 原样成 href、`[x](JaVaScRiPt:...)` 大小写混写同样穿透。必须自己覆盖 `renderer.html`（转义原始 HTML）、`renderer.link` 与 `renderer.image`（协议白名单）
  - **`safeUrl()` 用 `new URL()` 解析而不是正则匹配协议前缀**：`java\tscript:`、`jav&#x61;script:` 这类变体用正则很难穷举，WHATWG 解析器会先剥离 tab/换行再规范化，这类变体因此统一收敛成 `javascript:` 被拦下。白名单 `http:`/`https:`/`mailto:`。**自我修正**：第一版对 `/` 与 `#` 开头的地址直接放行，把协议相对地址 `//evil.com/x` 一起放了（浏览器会补上当前协议指向外部主机）。改为解析后比对 origin，`RESOLVE_BASE` 用固定的站内占位地址而不是 `window.location.href`，顺带让这段逻辑能脱离浏览器测
  - **`renderer.link` 输出带 `rel="nofollow noopener ugc"`**：`nofollow` 别把 UGC 链接当推荐、`noopener` 防 `window.opener` 劫持、`ugc` 是用户生成内容标记
  - **`highlightCodeBlocks()` 先查 `dataset.highlighted` 再动手**：`main.tsx` 开着 `React.StrictMode`，effect 会双跑。hljs 自己也会拦，但它只打一行 `console.log`，自己判更干净
  - **详情页的 `bodyHtml` 不重复渲染**（后端 commonmark + OWASP Sanitizer 已渲染过），只用 `useEffect` 给 `pre code` 补前端着色；本卡只处理「用户输入时的预览」
  - **`highlight.js` 用 `lib/core` + 按需注册 8 种语言**，而不是 `lib/index.js` 全量（190+ 语言），主题复用包内自带的 `github.css`（不算新增依赖）
  - **首屏体积必须靠动态 import 才拆得动**：`lazy(AskPage)` 只让主 chunk 从 303.70 kB 降到 303.66 kB，因为详情页仍静态 `import { highlightCodeBlocks } from '../markdown'`，模块图的静态边还在。改成详情页里 `import('../markdown')` 后主 chunk 落到 **192.45 kB / gzip 62.63 kB**（本卡开始前是 188.13 kB），`markdown-*.js` 111.29 kB 只在真需要时下载。**这是评审指出的问题**，第一版只做了 `lazy()`
  - **搜索输入加 300ms 防抖，骨架屏开关是 `loading && data === null`**：不防抖的话打「红黑树」三个字连发三次请求，中间结果还可能盖掉最终结果；骨架屏若只看 `loading`，每敲一个字符列表都会消失再出现一次，比没有反馈更打扰。**这两条都是评审指出的问题**
  - **依赖恰好 2 个运行时依赖**：`marked ^18.3.0` + `highlight.js ^11.12.0`；`vitest ^2.1.9` 是 devDependency、不进 bundle（选 2.x 是因为 5.x 的 peer 要求 `vite@^6`，本项目在 5.4.21）。`package-lock.json` 同步提交
  - **安全边界补了自动化回归测试**：`frontend/src/markdown.test.ts` 29 个用例，`npm test` 已接进 `.github/workflows/ci.yml` 的前端 job。**这是评审指出的最重要一条**——第一版的 17 个用例只在本地脚本 `md-check.mjs` 里跑过，脚本没进仓库、CI 也不跑，谁改一行 `SAFE_PROTOCOLS` 都没人拦
  - 自查：29 个 Markdown 净化用例全部通过（含 `javascript:`、大小写混写、`java\t` 变体、`data:`、`vbscript:`、`//evil.com`、`<script>`、`<img onerror>`、未知语言代码块转义），并在浏览器里端到端确认三个 XSS payload 均未执行、DOM 无危险节点
  - **骨架屏三处都补了真实截图**：列表 5 张卡（`01`）、详情 `.skeleton-page` 5 组（`08`，无 `article`）、声誉 `.form-page.skeleton-page` 3 组（`09`，无 `.board`），三处都以「拦截真实数据请求 + 断言骨架节点数 + 断言无真实数据节点」的方式取证，不是口头声称
  - 验证：`tsc --noEmit` exit=0；`vitest run` 29 passed；`vite build` exit=0（63 modules，`index-CklnXZ_h.js` 192.45 kB │ gzip 62.63 kB，`markdown-Cd3f-8he.js` 111.29 kB，`built in 888ms`）

- **2026-11-28**：`#64` 前端页面补齐：管理页 + 个人资料页（PB-47 / PB-41）
  - **后端 `PUT /api/v1/auth/me` 的路径选 `/auth/me` 而非 `/users/{id}`**：URL 里不带用户 id，方法签名也就没有「改谁」这个参数，从接口层面杜绝越权改他人资料，不需要再写一遍「id 是不是你自己」的校验
  - **`PUT /auth/me` 采用部分更新语义**：`null` = 本次不改这一项，空串 = 清空。最初的实现把 `null` 同时当成「清空」（学院/班级）和「不能为空」（昵称），导致「只传学院」既会 422 又会把学院/班级清空——评审指出文档与实现矛盾后改为部分更新，`UserCommandService.keepIfAbsent` 负责把 `null` 换成库里现值。选部分更新而非整表替换的理由：调用方（移动端/脚本/第三方集成）很难保证每次都带全三个字段，「缺省即清空」下少传一个字段就等于静默删掉用户资料
  - `AuthController.updateProfile` 返 **204 而不是新的 `MeView`**：前端提交成功后本来就要重新拉 `/auth/me` 刷新 `auth.tsx` 里的全局状态（否则顶栏还显示旧昵称），返回体用不上；少一处数据契约也少一处与 `MeView` 同步的负担
  - `User.updateProfile` 只改昵称 / 学院 / 班级三个字段，`username` / `role` / `verified` / `email` 仍是 `final` 或不在方法内——**改不了的字段在领域对象上就没有赋值路径**，比在应用层做白名单更可靠
  - **昵称唯一性放应用层而不是领域层**：领域对象看不到仓储。`UserCommandService.updateProfile` 用 `findByDisplayName` 再比 id，而**不是** `existsByDisplayName`——后者分不清「被别人占了」和「就是我自己」，用户只改学院、昵称原样提交也会被判成重名（`ID-2002`）
  - `User.updateProfile` 复用 `checkDisplayName`，所以长度（2–20）与字符（不含 `@`/空格）规则、错误码 `ID-1002` 与注册时**完全一致**；学院/班级复用 `optional(value, 50)`，空白字符串归一成 `null`，否则「未填写」会有 `''` 和 `NULL` 两种表示
  - **`ProfileUpdateRequest.displayName` 故意不加 `@Size`**：加了会让「昵称太短」出现两种失败方式——空串被 Bean Validation 拦成 400 `SYS-400-VALIDATION`、过短值走领域层得到 422 `ID-1002`，前端得为同一个问题处理两套码。去掉后领域层是唯一出口。`college`/`className` 的 `@Size(max = 50)` 反而保留：领域层 `User.optional` 对超长值是**静默截断**而非报错，没有错误码可统一，留在这里报 400 比悄悄截掉用户输入要好
  - **只写审计 `PROFILE_UPDATED`、不发领域事件**：昵称变更不影响任何聚合的一致性，检索与通知都在读取时实时联表取 `displayName`，没有需要同步的物化副本
  - 管理页 `frontend/src/pages/AdminPage.tsx`：三个区块对应 `AdminUserController` 的端点（待认证列表 / 认证 / 创建教职工）。认证成功后**重新拉一次列表**而不是本地删行——本地删行会掩盖「其实没保存成功」这类问题
  - **前端的 `me.role === 'ADMIN'` 判断不是安全边界**，真正的授权在 `SecurityConfig.java:73` 的 `hasRole("ADMIN")`，后端每次都会再校验；前端这层只为不把必然 403 的页面摆到学生面前。非管理员访问 `/admin` 显示「无权访问」而非白屏
  - 个人资料页 `frontend/src/pages/ProfilePage.tsx`：学号/角色/认证状态/邮箱只展示不可编辑；保存成功后 `await refresh()` 刷新全局 `me`，否则顶栏昵称不更新、用户会以为没保存成功；`dirty` 判断让「没有任何改动」时保存按钮禁用。表单 `useEffect` 依赖故意只写 `[me]` 而非三个字段——`AuthProvider` 每次 refresh 都换新对象，只在「拉到新数据」时触发；若拆成三个字段，用户正在输入时恰好有一次 refresh 把值改回旧值，依赖判定「没变」不重跑，输入框会停在旧值上
  - `api.ts` 新增 `describeError(e)`：`ApiError` 自带中文 `detail` 直接用；网络中断拿到的是 `TypeError("Failed to fetch")`，英文且面向开发者，统一换成中文兜底
  - 导航：`/profile` 所有登录用户可见，`/admin` 仅 `me.role === 'ADMIN'` 可见
  - `api.ts` 的管理端方法只保留本页实际调用的三个（`adminUsers` / `adminVerify` / `adminCreateStaff`）：`#62` 的禁用端点暂无 UI 入口，对应方法不提前定义，等做禁用按钮那张卡时再加，避免出现定义了却没人调用的死代码
  - 验证：`tsc --noEmit` exit=0、`tsc -b && vite build` exit=0（45 modules，dist 188.07 kB / gzip 60.85 kB）；`co-identity-application` **Tests run: 22, Failures: 0, Errors: 0**；`co-identity-domain` 17 全绿；`ArchitectureTest` 1/1
  - 新增 `UserCommandServiceUpdateProfileTest` **13 个用例**（成功更新三字段 / 审计内容 / 昵称原样提交不算重名 / **昵称传 null 保留现值** / **学院班级传 null 保留现值** / **三字段全 null 不改值但仍写审计** / **同请求内 null 保留与空串清空并存** / **昵称空串走 `ID-1002` 而非 400 且整笔不落地** / 昵称被他人占用被拒 / 昵称过短走 `ID-1002` / 空白学院班级变 null / 陌生 actor 被拒 / 不动 username·role·verified），手写 Fake 未引入 Mockito，**既有测试一个断言都没改**
  - `docs/错误码对照表.md`：`User.java` 加方法后行号位移，`ID-1001` `:127`→`:145`、`ID-1002` `:133`/`:135`→`:151`/`:153`、`ID-1003` `:142`→`:160`、`ID-3001` `:121`→`:139`；`ID-2002` 与 `ID-4001` 各增一处抛出位置（`UserCommandService.java:58` / `:52`），相关批次列改为「批次 1、批次 4」并在备注里写清哪处属哪批次

- **2026-11-27**：`#62` 管理员禁用账号与会话清理（PB-40）
  - **会话清理选方案 A（`FindByIndexNameSessionRepository`）**，理由是重启后仍然有效：`SessionRegistryImpl` 是纯内存注册表，应用一重启就空，重启前登录的会话不在表里，禁用时一个都清不掉；而 `findByPrincipalName` 直接查 Redis 索引，重启后照样查得到
  - 只需在 `application.yml` 加 **一行** `spring.session.redis.repository-type: indexed`，不用改 `SecurityConfig`、不用加 `@EnableRedisIndexedHttpSession`。反编译 `spring-boot-autoconfigure-3.4.5.jar` 的 `RedisSessionConfiguration$IndexedRedisSessionConfiguration` 确认它带 `@ConditionalOnProperty(prefix="spring.session.redis", name="repository-type", havingValue="indexed")` + `@Import(RedisIndexedHttpSessionConfiguration)`，配了这个属性就会装配
  - **索引的 principal 是学号/工号不是昵称**：`PrincipalNameIndexResolver` 取 `authentication.getName()`，即 `SecurityUser.getUsername()` 返回的 `username` 字段（`2023001`），而 `toActor()` 用的是 `displayName`。写成 `findByPrincipalName(displayName())` 不会报错，只会永远返回空集合、禁用「看起来成功」但会话没清掉
  - **不绕道 `SpringSessionBackedSessionRegistry`**：它的 `getAllPrincipals()` 直接 `throw new UnsupportedOperationException`（反编译 `spring-session-core-3.4.3.jar` 确认），拿不到全量 principal
  - `AdminUserService.disable(Actor, long)`：`load`（不存在抛 `ID-4001`）→ `user.disable(actor)`（领域层已校验管理员身份 `ID-3001` 与「不能禁用自己」`ID-1007`，应用层**不重复校验**）→ `users.save` → `sessions.revokeAll(user.username())` → `audit.record("USER_DISABLED", ...)`
  - **顺序是「先落库、后清会话」，且清会话失败要抛出去让事务回滚**：会话在 Redis、事务在 MySQL，两者无法真正原子。反过来（先清后落库）一旦落库失败，用户明明还是正常状态却被踢下线；而落库成功、清会话静默失败，则用户已被停用却还能拿旧 Cookie 继续操作，正是本卡要堵的漏洞。选择「宁可禁用失败，也不留下未清理的会话」
  - `POST /api/v1/admin/users/{userId}/disable` 返 204；`SecurityConfig.java:73` 的 `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")` 已覆盖，无需改安全配置
  - 新增领域层 `UserDisableTest` **8 个用例**（权限 4 / 状态迁移 4），覆盖「自禁失败后状态不变」「重复禁用幂等」「非管理员对已禁用用户仍被拒」；新增应用层 `AdminUserServiceDisableTest` **9 个用例**（含「先 save 后清会话」的调用顺序断言、「按 username 不按 displayName 清」、清会话异常必须冒泡），全部手写 Fake、未引入 Mockito，**既有 `UserTest` 6 个用例一个字没改**
  - 验证：`co-identity-domain` `Tests run: 17, Failures: 0, Errors: 0`；`co-identity-application` `Tests run: 9, Failures: 0, Errors: 0`；`ArchitectureTest` 1/1
  - 端到端实测（容器环境）：学生 2023002 登录 → 管理员 `POST /admin/users/5/disable` 返回 204 → 学生用原 Cookie 调 `/api/v1/auth/me` 返回 **401** → 学生重新登录也返回 **401**；Redis 里 `co:session:index:...PRINCIPAL_NAME_INDEX_NAME:2023002` 及对应会话键全部消失
  - `docs/错误码对照表.md`：`AdminUserService` 加方法后行号位移，`ID-3001` 的 `:88` → `:111`、`ID-4001` 的 `:83` → `:106`


- **2026-11-26**：`#60` Discovery 领域层 7 个方法
  - `SearchQuery.terms()` / `terms(String)`：按 `\s+` 切分、去空串、**先去重再 `limit(MAX_TERMS)`**（若先限流再去重，`@张三 @张三 @李四 @王五 @赵六 @钱七` 会把第 5 个人挤掉）；`keyword == null || isBlank()` 返回 `List.of()`
  - `RelatedQuestionPolicy.jaccard`：`shared / (sizeA + sizeB - shared)`，分母 `<= 0` 返回 `0.0`
  - `RelatedQuestionPolicy.rank`：**四级排序** —— Jaccard 降序 → 得分降序 → 已采纳优先 → `questionId` 升序。第四级是稳定性兜底：前三项全并列时 `List.sort` 不保证稳定，分页会重复返回同一条。`candidates == null || isEmpty() || limit <= 0` 返回空
  - `MentionParser.extract`：`LinkedHashSet` 去重保序，**「满 5 个就停」写在 `while (matcher.find() && mentions.size() < MAX_MENTIONS)` 里**，长评论不必扫到底；`text == null` 返回 `Set.of()`
  - `Notification.create`：标题 `strip()` 后为空抛 `IllegalArgumentException`（**不是** `BusinessRuleException`）—— 标题由系统拼装、不来自用户输入，为空说明代码缺陷；用业务异常会被 `OutboxRelay` 当可重试错误退避十次进死信，把编码错误伪装成环境问题。超 200 码点**截断而非拒绝**（`dis_notification.title` 是 `VARCHAR(200)`，抛异常会让整条通知丢失、用户收不到提醒）
  - `Notification.markRead`：**先判权限再判是否已读**。若反过来（已读直接 return），非接收者标记已读通知会「成功」返回，等于泄露「这条通知已读」
  - 新增 4 个边界测试文件共 **58 个用例**（`SearchQueryBoundaryTest` 17 / `RelatedQuestionPolicyBoundaryTest` 13 / `MentionParserBoundaryTest` 13 / `NotificationBoundaryTest` 15），**原有 `DiscoveryDomainTest` 的 5 个用例一个字没改**
  - 验证：`co-discovery-domain` `Tests run: 63, Failures: 0, Errors: 0`（58 + 5）；`ArchitectureTest` 1/1；本卡范围 TODO 归零（application 层 7 处不归本卡）
  - `docs/错误码对照表.md`：`DIS-3001` 从「尚未定义的码」移入主表（`DIS-4001` 仍属 application 层的 `NotificationService`，留在未定义表）；唯一码总数 60 → **61**


- **2026-11-24**：`#76` Docker 环境统一与基线报告
  - 装 **Docker Desktop 4.100.0** + **WSL2 3.0.1.0**（内核 6.18.40.1-1）：`wsl --install --no-distribution`，重启后 `winget install Docker.DockerDesktop`
  - **磁盘镜像搬出 C 盘**：Settings → VM resources → Disk image location → `D:\DockerData\DockerDesktopWSL`（`disk\docker_data.vhdx` 1.46 GB + `main\ext4.vhdx` 0.09 GB）；程序本体仍在 `C:\Program Files\Docker`（3.91 GB，搬不了）
  - **本机 MySQL 改手动启动**（原 `StartType=Automatic` 会抢 3306）：cmd 里 `sc config MySQL start= demand`，验证 `START_TYPE : 3 DEMAND_START`
  - 新增 `docs/reports/docker-baseline.md`（368 行）：环境版本、143 个测试结果、15 项扩展检测逐项结论、容器 vs 本地差异、复现步骤，引用 3 张截图
  - 截图按团队惯例放在交付记录目录：`docs/交付记录/qwerbnmv/T4-ENV-docker-env/`（3 张，共 0.94 MB）：`01-docker-version.png`、`02-hello-world.png`、`03-compose-ps.png`（一开始放在 `docs/reports/screenshots/`，与团队里其他成员的放法不一致，已迁走）
  - 新增 `http/docker-check.ps1`（UTF-8 with BOM，**17/17 全过 exit 0**）：12 个检查项，含 docker 命令、daemon、WSL2、端口、compose 可解析、三容器 healthy、MySQL 参数与四上下文表、Redis、全文索引、readiness 与 5 个业务指标、前端 200、时区一致性
  - `docs/开发者须知.md` 新增第 6 节「Docker 环境」（8 个小节：装什么、安装步骤、磁盘迁移、本机 MySQL 处理、常用命令、一键自检、清库重建、8 条报错对照）
  - `docs/tech-debt.md`：A5（安装 Docker）标 ✅ 已完成；B1（Flyway 兼容性）标 ✅ 已验证——容器 MySQL **8.0.39** 上 5 个迁移全部 `Successfully applied`（2.629 秒），建出 20 张表
  - **关键结论**：`mvn verify` 的失败原因是**测试断言**而非连接失败——`co-discovery-domain` 的 5 个红全是 `AssertionError: Expecting ... BusinessRuleException but was UnsupportedOperationException: TODO(S3)：SearchQuery.terms 尚未实现`；对全部 surefire 报告扫 `Connection refused|Communications link failure|Unable to acquire JDBC|CannotGetJdbcConnection|ConnectException` **零命中**
  - **发件箱投递验证**：26 条事件全部 `published`、`pending=0`、`attempts=0`、`last_error=NULL`，覆盖 10 种事件类型（含下游产生的 `BadgeAwardedEvent` 4 条与 `ReputationChangedEvent` 4 条，证明「Q&A 发事件 → 消费 → 记账 → 发新事件」链条通）；端到端实测发问题后 **29.7 毫秒**内投递
  - **时区一致性**：宿主 UTC / 容器 `date -u` / 容器 `date` / MySQL `NOW()` / MySQL `UTC_TIMESTAMP()` 全部 `2026-11-24 08:06:27~28`，`@@time_zone=+00:00`、`@@system_time_zone=UTC`，`outbox_event.occurred_at` 存 UTC，后端日志带 `Z` → **全链路统一 UTC，无时区错乱**
  - 踩坑：Docker Hub 的 IPv6 不可达导致拉镜像随机超时（`dial tcp [2a03:...]:443`），必须**先 `docker pull` 预拉再 `build`**，backend 首次 4.1 分钟、web 0.6 分钟
  - 踩坑：`mysql -p密码` 的 stderr 警告会混进 PowerShell 输出把行解析全打乱（曾误判「共 4 张表」），改用 `docker exec -e MYSQL_PWD=xxx co-mysql mysql -uxxx`
  - 踩坑：PS 5.1 的 `Invoke-WebRequest.Content` 是 `Byte[]`，`.Trim()` 报 `[System.Byte] does not contain a method named 'Trim'`；已在脚本里加 `Get-ResponseText` 统一解码（同时修好了 prometheus 指标那处的同类隐患）

- **2026-11-17**：`#46` 实现徽章与学期键 5 个方法 + 5 个事件处理器真正记账
  - `AcademicTerm`：`termKey`（2–7 月春季、8–12 月秋季，**次年 1 月仍属上一年秋季**，所以 `2027-01` → `2026-FALL`）、`weekKey`（用 `IsoFields.WEEK_BASED_YEAR` 而非日历年，否则跨年那一周会出错；补零到两位）、`monthKey`（补零）
  - `BadgePolicy`：`forAcceptedCount`（≥1 授 `FIRST_ACCEPTED`、≥10 授 `HELPER_10`）、`forReputation`（≥100 授 `REPUTATION_100`、≥1000 授 `REPUTATION_1000`）；返回的是「此刻应持有的全部徽章」而非增量，配合 `grant` 幂等
  - `BadgeService.grant`：`badges.has(userId, type)` 为真直接返回（不重复发事件）→ `badges.award(new BadgeAward(...))` → 发 `BadgeAwardedEvent(type.name(), type.displayName())`
  - `ReputationEventHandlers` 5 个处理器：**开户**（账户已存在则忽略；初始积分是悬赏积分不进账本，否则破坏「声誉 = 流水之和」FF-8）、**采纳**（`acceptedDelta` → `record` → 用 `countByUserAndReason` 算采纳数 → `BadgePolicy.forAcceptedCount` 授徽章）、**投票**（`voteDelta(old, new)` → `delta > 0` 时用 `sumPositiveVoteDeltaSince(作者, UTC 当日零点)` 套每日上限 → 记账；reason 按 `targetType` 取 `QUESTION_VOTE` / `ANSWER_VOTE`）、**首个回答**、**教师认证**
  - `VoteCastEvent.targetType` 用字面量 `"QUESTION"` / `"ANSWER"` 判断而非 import qa 的 `TargetType` 枚举——跨上下文只能走 `*-api`，而 `TargetType` 在 `co-qa-domain` 里
  - 每日上限按 **UTC** 自然日（`ReputationRulebook` 类注释明确写「每人每个自然日（UTC）」），用 `LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).atStartOfDay()`
  - **采纳结算的最后一步「悬赏结算」故意未调用**：`BountyService.settleOnAccept` 仍是 `TODO(S3)`（属 `#47`），现在调用会让每个 `AnswerAccepted` 事件抛异常、被 OutboxRelay 指数退避、十次后进死信，把整条声誉链堵死。已在方法内留 `// TODO(#47)` 标记，`bounties` 字段保持注入
  - 新增 `ReputationEventHandlersTest`（14 个用例，全手写替身不启 Spring）：开户积分按角色、开户幂等不重置余额、采纳 +15、采纳幂等、自问自答 0 分不写流水、首个采纳授徽章、被赞 +10、问题维度用 `QUESTION_VOTE`、赞改踩 −12、每日上限削到 0、上限不影响踩、投票幂等、`FIRST_ANSWER` 不重复、`TEACHER_ENDORSED` 不重复
  - 新增 `ReputationTestFixtures`（`InMemoryAccounts` / `InMemoryLedger` / `InMemoryBadges` / `RecordingEvents`）
  - 测试：`co-reputation-application` **14 tests, 0F, 0E**（该模块此前一个测试都没有）；`BountyAndAccountTest` 的 `badgePolicyThresholds` 与 `academicTermKeysFollowCampusCalendar` 转绿；`ArchitectureTest` 1/1
  - `co-reputation-domain` 从 5 红降到 **3 红**，剩余的 `onlyCourseManagerCanOpenBountyWithinLimits` / `bountyCanBeSettledOnlyOnce` / `sponsorCannotWinOwnBountyAndDueDetectionWorks` 全部卡在 `Bounty.open`，属 `#47`

- **2026-11-17**：`#45` 实现 `ReputationAccount` 7 个方法 + `ReputationRulebook` 4 个方法
  - `ReputationAccount`：`open`（声誉 0、可用 = 开户积分、冻结 0、version 0，负数抛 `REP-1006`）、`applyReputation`（直接 `reputation += delta`，**故意不设下限截断**，否则破坏「余额 = 流水之和」的对账不变量 FF-8）、`freezePoints`（`requirePositive` → 余额不足抛 `REP-1002` → `available -= p; frozen += p`）、`spendFrozen`（`ensureFrozen` 后 `frozen -= p`）、`refundFrozen`（`ensureFrozen` 后 `frozen -= p; available += p`）、`ensureFrozen`、`requirePositive`
  - `ReputationRulebook`：`voteEffect`（1→+10、-1→-2、其余 0）、`voteDelta`（= `voteEffect(new) - voteEffect(old)`，改投撤销统一按差值算，避免历史票值被重复累加）、`applyDailyCap`（`delta <= 0` 原样返回，否则 `max(0, min(delta, 200 - gainedToday))`）、`initialPoints`（教师/管理员 1000、助教 500、学生 0）
  - 两个钱包彼此独立：声誉只能通过账本流水变化，悬赏积分是另一套货币；不变量 `availablePoints >= 0` 且 `frozenPoints >= 0`
  - `initialPoints(TA)` = 500 是**自选值**：指导书把 TA / ADMIN 的额度留给 PO 决定（建议 TA 500、ADMIN 1000），此处取建议值，待 PO 确认后可能需要落到 ADR
  - 测试：`ReputationRulebookTest` **9 tests, 0F, 0E**（含 6 组参数化 `voteDelta`），`BountyAndAccountTest.freezeSpendAndRefundKeepPointsConsistent` 通过
  - `co-reputation-domain` 整体从 14 红降到 **1F / 4E**，剩余 5 个全部属于 #46（徽章 / 学期键）与 #47（悬赏），不是本卡范围
  - `ArchitectureTest` 通过（1/1）

- **2026-11-13**：`#26` 按 PO 评审意见补强（已合并，PR #37）
  - 修正 `VoteService.java:95` 与本文档中的红线编号：「第 4 条」→「第 6 条」（计数器只用 `adjustXxx` 原子更新）
  - 新增 `VoteServiceTest`（5 个用例）：撤销空操作、撤销赞、撤销踩、撤销后再投、问题维度撤销
    - 踩让分值 0 → -1，撤销增量 `-(-1) = +1`，所以用例名是 `revokingDownvoteRevertsScoreByPlusOne`（一开始误写 ByPlusTwo，PO 指出后改正）
    - 问题维度用例必须由另一人投票，否则撞 `Vote.cast` 的自投校验 `QA-1015`
  - `docs/tech-debt.md` 新增 A8（已删除内容仍可投票），建议错误码用 `QA-1021`（`QA-1020` 已被 `Answer.java:89` / `Question.java:134` 占用）

- **2026-11-13**：`#24` 把三个下游监听器改为空实现（23 个方法）
  - `ReputationEventHandlers`（5 个 `on(...)`）、`NotificationProjector`（6 个 `on(...)` + `notify` + `name`）、`SearchIndexProjector`（9 个 `on(...)` + `firstTime`）
  - 每个方法体由 `throw new UnsupportedOperationException("TODO(S3)")` 改为一行 `log.debug(...)`，`@EventListener` / `@Transactional` / 方法签名全部保留，`// TODO(S3)` 注释改成具体实现要点方便 Sprint 3 找回
  - 动机：`OutboxRelay.dispatch()` 捕获异常后 `failed.increment()` 并按指数退避推后 `locked_until`，超 10 次进死信。`#25` 的 `QuestionCommandService.post` 已经在发 `QuestionPostedEvent`，任何一次提问都会撞上这三个监听器然后阻塞整条事件链
  - 两个模块的 `pom.xml` 各补一条 `slf4j-api`（版本由 Spring Boot 父 POM 管理），否则编译报「程序包 org.slf4j 不存在」
  - 三个文件 `UnsupportedOperationException` 归零；`mvn -B -o -f backend/pom.xml compile -DskipTests` BUILD SUCCESS（27 模块）
  - `ArchitectureTest` 通过（1/1）
  - 说明：Issue 验收标准写的「`grep backend/co-reputation backend/co-discovery` 输出为空」在当前 develop 上不可达成，除本卡三个文件外还有 26 处其他类的 Sprint 3 TODO，需 Sprint 3 全部实现后才清零

- **2026-11-12**：`#26` 实现 `VoteService.cast` / `resolve`（已合并，PR #37）
  - `cast` 五分支：撤销（`value == 0`，无旧票则空操作、有则 `votes.delete` + `adjustScore(-oldValue)`）、新增投票、幂等（`oldValue == value` 时不写库不发事件）、改投（`change` + `adjustScore(value - oldValue)`）、自投由 `Vote.cast` 抛 `QA-1015`
  - `resolve`：`QUESTION` → 查 `questions`，`ANSWER` → 查 `answers`；不存在分别抛 `QA-4001` / `QA-4002`
  - `applyScore` 私有方法：`delta == 0` 直接返回，其余走 `questions.adjustScore` / `answers.adjustScore` 原子增量（AGENTS.md 技术红线第 6 条）
  - `publish` 私有方法：统一发 `VoteCastEvent`（携带 `oldValue` / `newValue`，下游据此算声誉增量）

- **2026-11-12**：`#25` 实现 `QuestionCommandService` 的 `post` / `edit` / `delete` / `load`（已合并，PR #36）
  - `post`：`Question.post` → `questions.save`（仓储内部 assignId）→ 发 `QuestionPostedEvent` → `tags.adjustUsage(+1)` → `listCache.invalidateAll()` → 审计 `QUESTION_POSTED`
  - `edit`：先记旧标签集合，`question.edit` 后按差集调整（移除 -1、新增 +1、两边都有不动），避免未变标签重复计数
  - `delete`：`question.softDelete` → 发 `ContentDeletedEvent`（`targetType = QUESTION`）→ `tags.adjustUsage(-1)` → 审计 `QUESTION_DELETED`
  - `load`：`questions.findById().orElseThrow(new NotFoundException("QA-4001", ...))`
  - 新增 `QuestionCommandServiceTest`（8 个用例）：事件字段、缓存失效次数、标签增量（含编辑差集）、审计动作、`QA-3002` 陌生人编辑、`QA-1013` 有回答删除、`QA-4001` 不存在、摘要截断长度
  - 错误码说明：`QA-4001`（问题不存在，NotFound 404）而非 `QA-1010`——后者已被领域层 `Question.java:102` 占用为「答案不属于该问题」（BusinessRule 422），同一个码不能有两种语义

- **2026-11-09**：`#6` 实现 `Question.accept`
  - 错误码：`QA-3001`（非提问者且非课程管理者采纳）、`QA-2002`（重复采纳）、`QA-1010`（答案不属于本题）、`QA-1011`（已删除的回答）
  - 按 PO 评审意见，`edit()` 里的 3 处 `Objects.requireNonNull` 改为 `Guard.requireNonNull`，映射 `QA-1001` / `QA-1002` / `QA-1005`；构造函数中的 3 处属起始代码，本 PR 未改动
  - `mvn test -pl co-qa/co-qa-domain -am`：**21 tests, 0 Failures, 0 Errors**（改动前 3F/2E）
  - `ArchitectureTest` 通过

- **2026-11-07**：`#5` 实现 `Question.post` / `edit` / `softDelete` / `ensureOpenForAnswers` / `ensureNotDeleted`（已合并，PR #16）
  - 错误码：`QA-3002`（无权编辑）、`QA-3003`（无权删除）、`QA-1013`（有回答不能删）、`QA-1020`（已删除）
  - 未回写 `score` / `answerCount` / `viewCount`（final，由仓储 `adjustXxx` 原子维护）
