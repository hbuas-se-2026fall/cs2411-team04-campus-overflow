# 覆盖率报告（T4-10 / v1.0.0 发布）

> 本报告对应 Issue `#69`（T4-10 一键部署与 v1.0.0 发布）验收标准第 3 条。
> 采集时间：2026-12-06
> 采集时的 `develop` 提交：`e2bc981 Merge pull request #104`
> 采集方式：本地 `mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false`，读取各模块 `target/site/jacoco/jacoco.csv` 的 `LINE_COVERED / (LINE_COVERED + LINE_MISSED)`

## 一、结论速览

覆盖率门禁从本批次起**只卡四个 domain 模块**，阈值 **0.70**（`backend/pom.xml:46` 的 `domain.coverage.minimum`）。

| 模块 | 行覆盖 | 阈值 0.70 | 结果 |
| --- | ---: | --- | --- |
| `co-identity-domain` | **77.86%** (109/140) | 0.70 | ✅ 通过 |
| `co-qa-domain` | **88.26%** (188/213) | 0.70 | ✅ 通过 |
| `co-reputation-domain` | **71.95%** (118/164) | 0.70 | ✅ 通过（贴线） |
| `co-discovery-domain` | **95.88%** (93/97) | 0.70 | ✅ 通过 |

四个模块全部通过，最低的 `co-reputation-domain` 只比阈值高 **1.95 个百分点**。

## 二、全部 11 个模块的覆盖率

| 模块 | 行覆盖 | 是否受门禁 |
| --- | ---: | --- |
| `co-shared-kernel` | 10.00% (6/60) | ❌ 不卡 |
| `co-identity-domain` | 77.86% (109/140) | ✅ **卡** |
| `co-identity-application` | 20.11% (37/184) | ❌ 不卡 |
| `co-qa-domain` | 88.26% (188/213) | ✅ **卡** |
| `co-qa-application` | 89.58% (258/288) | ❌ 不卡 |
| `co-reputation-domain` | 71.95% (118/164) | ✅ **卡** |
| `co-reputation-application` | 98.58% (209/212) | ❌ 不卡 |
| `co-discovery-domain` | 95.88% (93/97) | ✅ **卡** |
| `co-discovery-application` | 98.80% (165/167) | ❌ 不卡 |
| `co-discovery-interfaces` | 87.77% (122/139) | ❌ 不卡 |
| `co-bootstrap` | 0.00% (0/257) ⚠️ 见 5.4 | ❌ 不卡 |

> 这张表**统一取自 `mvn verify -DskipITs=true -Djacoco.skip=false`**（不需要 Docker，任何人 1 分钟可复现），11 个模块同一口径可比。`co-bootstrap` 的 0% 是这个命令的产物——它唯一的单测 `ArchitectureTest` 不碰生产类，装配类要等 Spring 上下文启动才被执行，详见 5.4。

## 三、为什么只卡 domain 层

`domain.coverage.minimum` 是 JaCoCo `check` 规则里的 `minimum`，作用范围是**单个 bundle**（单个 Maven 模块）。在四个 domain 模块的 `pom.xml` 里各挂一次 `jacoco:check`，就形成了「只有这四个模块会被卡」的效果。

选择 domain 层作为门禁对象，有三个理由：

1. **它是纯 Java，无框架、无 IO、无数据库**——覆盖率高低完全由测试写得够不够决定，不受环境干扰，结果稳定可复现。
2. **它是业务规则的唯一落点**。ArchUnit 已经保证了领域层零框架依赖（FF-1~FF-6），所以「领域层被覆盖 = 业务规则被验证」这个推理成立。
3. **应用层与接口层的覆盖率天然受框架影响**：Spring 的代理、`@Transactional` 生成的字节码、控制器里的参数绑定，都会产生大量无法用单测覆盖的行。拿这些模块卡门禁，逼出来的往往是「为了覆盖率而写的假测试」。

反过来说，**不卡不等于不管**：`co-reputation-application` 98.58%、`co-discovery-application` 98.80% 都是团队自发的，没有门禁要求。

## 四、门禁真的会红吗（三次反向验证）

设一个门禁最怕的是「它其实从来没红过」。为此在 PR #103 里做了三次**故意改坏**的验证，每次都确认 CI 会失败、再还原：

| 门禁 | 怎么改坏 | CI run | 失败步骤 | CI 输出的原文 |
| --- | --- | --- | --- | --- |
| 单元测试 | `AnswerTest.java:24` 的 `isEqualTo(9L)` → `isEqualTo(999L)` | `47315622452` | 单元测试 | `AnswerTest.onlyCourseManagerCanEndorseAndOnlyOnce:24` → `expected: 999L / but was: 9L` |
| **覆盖率** | `domain.coverage.minimum` 0.70 → **0.99** | `47316939231` | 覆盖率门禁 | `Rule violated for bundle co-identity-domain: lines covered ratio is 0.77, but expected minimum is 0.99` |
| 集成测试 | `CampusOverflowFlowIT.java:101` 的 `.value(15)` → `.value(999)` | `47317963495` | 集成测试 | `CampusOverflowFlowIT.提问到采纳的完整链路会异步结算声誉并更新搜索与通知:98 » ConditionTimeout` → `JSON path "$.reputation" expected:<999> but was:<15> within 20 seconds` |

第三条最关键：同一份改坏的代码，在 `develop` 上是绿的（因为那时集成测试被 `continue-on-error` 吞掉），在 PR 上是红的。这一对对照证明门禁从「装饰」变成了「真的会拦」。

三次验证后执行 `git reset --hard` 还原并强推，最终 run `47319150718` 五个后端步骤全绿，且 `git diff origin/develop` 对两个测试文件输出为空——**没有留下任何改坏的痕迹**。

## 五、已知缺口与后续动作

### 5.1 `co-reputation-domain` 贴线（71.95%）

逐类看缺口集中在四个类：

| 类 | 覆盖 | 缺口说明 |
| --- | ---: | --- |
| `Bounty` | 67.9% (36/53) | 悬赏状态机的部分分支未测 |
| `LedgerEntry` | 0% (0/5) | 纯数据载体，只有构造与 getter |
| `ReputationReason` | 0% (0/10) | 枚举，只有常量定义 |
| `BadgeAward` | 0% (0/1) | 单行记录类型 |

后三个加起来 16 行、全是数据载体。**若把它们排除，`co-reputation-domain` 的有效覆盖率是 118/148 = 79.73%**。这也说明单看百分比会低估质量——真正的缺口只有 `Bounty` 一个类。

### 5.2 阈值为什么是 0.70 而不是 0.80

`backend/pom.xml:44-46` 的注释写明了：`co-reputation-domain` 71.95%、`co-identity-domain` 77.86%，**0.80 目前达不到**。门禁的作用是「防止倒退」，不是「一步到位」——先定在所有人都能过的线上，之后补测试再往上提。

按 AGENTS.md §7 第 7 条，**渐进门禁只能缩小运行范围，不得为了变绿而放宽阈值或跳过测试**。因此这条 0.70 是下限承诺：后续任何 PR 都不能把它调低。

### 5.3 `co-identity-application` 只有 20.11%

这个数字看着低，但要看清分母：184 行里 147 行未覆盖。该模块只有 2 个测试类（22 例），覆盖的是 `AdminUserService.disable` 与 `UserCommandService.updateProfile` 两条主路径；`LoginThrottle`、`SessionRevoker` 的调用方、审计记录等分支没有单测。

它不在门禁范围内（不是 domain 层），所以不阻塞发布。若后续要提覆盖率，这是性价比最高的一块。

### 5.4 `co-bootstrap` 0%（**仅指不加集成测试时**）

`0/257` 是 `mvn verify -DskipITs=true` 这个命令下的结果，**不代表它真的一行都跑不到**。

证据：该命令跑完后 `backend/co-bootstrap/target/jacoco.exec` 里只有一个类——

```
com/campusoverflow/architecture/ArchitectureTest
```

`ArchitectureTest` 只检查包结构与依赖方向，不碰任何生产类；`-DskipITs=true` 又把 `CampusOverflowFlowIT` 跳过了，而 bootstrap 里的配置装配类（`JdbcProcessedEventStore`、`OutboxRelay`、`SecurityConfig`、`DemoDataSeeder` 等）**只有 Spring 上下文真正启动时才被执行**。两边都不跑，覆盖率自然归零。

**加上集成测试后是另一回事**：2026-12-03 队友在同一台机器上跑不带 `-DskipITs` 的 `verify`，`co-bootstrap` 的 `jacoco.csv` 是 **159/257 = 61.87%**——`FlowIT` 启动完整上下文时把这些装配类覆盖掉了。这个数字本文档未独立复现（本地无 Docker），但它与「只有启动上下文才能覆盖」的机制一致。

**为什么报告仍按 0% 记录**：本文档所有数字统一取自 `-DskipITs=true` 的命令（不需要 Docker，任何人 1 分钟可复现），为的是让表格里 11 个模块**同一口径**可比。混入一个需要 Docker 的数字会让「怎么复现」那节失效。

**不影响门禁**：`co-bootstrap` 不在 `domain.coverage.minimum` 的检查范围内——只有四个 `*-domain` 模块的 `pom.xml` 配了 `jacoco:check`（`co-identity-domain` / `co-qa-domain` / `co-reputation-domain` / `co-discovery-domain` 各自的 `pom.xml:47`）。CI 的「覆盖率门禁」步骤同样带 `-DskipITs`，所以 CI 上它也显示 0%，不会误报失败。

## 六、怎么复现

```bash
# 生成覆盖率数据并跑门禁（不需要 Docker，约 1 分钟）
mvn -B -f backend/pom.xml verify -DskipITs -Djacoco.skip=false

# 看 HTML 报告
# backend/co-<ctx>/co-<ctx>-domain/target/site/jacoco/index.html
```

CI 上这一步是 `ci.yml` 的阶段 4，每次 push 与 PR 都会跑。门禁失败时 CI 会打印 `Rule violated for bundle <模块名>: lines covered ratio is X, but expected minimum is Y`。
