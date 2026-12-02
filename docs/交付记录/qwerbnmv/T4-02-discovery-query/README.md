# #61 交付记录：Discovery 查询用例（搜索 / 相关问题推荐）

> 采集时间：2026-12-02（第 1、2 部分 2026-12-01，第 3 部分 2026-12-02）
> 环境：Windows 11 + JDK 21.0.10 + Maven 3.9.16
> 分支：`feat/t4-02-discovery-query`（基于 `develop`）
> 本卡**零前端改动、零数据库迁移**，全部是后端应用层代码与应用层测试

## 一、验收对照

| # | 卡面要求 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | `search` / `related` 两方法完成，`DiscoveryQueryService.java` 内 `UnsupportedOperationException("TODO` 归零 | 通过 | 文件已无 TODO 桩；`git grep 'TODO.S3' -- backend` → none |
| 2 | `co-discovery-application` 测试文件数 ≥ 3、测试数 ≥ 10 | 通过（**7 文件 / 67 用例**） | `DiscoveryQueryServiceTest` 7 + `RelatedQuestionServiceTest` 10 + `SearchResultViewTest` 5 + `SearchIndexProjectorTest` 12 + `NotificationProjectorTest` 11 + `NotificationServiceTest` 6 + `ProjectorIdempotencyTest` 16 |
| 3 | 跑过 `mvn -B -f backend/pom.xml test -pl co-discovery/co-discovery-application -am` 并附输出 | 通过 | 见「测试输出」 |
| 4 | 手写 Fake，不引 Mockito | 通过 | `fake/QueryTestFixtures.java`（3 个读路径替身）+ 复用 `#93`/`#94` 的 `fake/DiscoveryTestFixtures.java`、`fake/NotificationTestFixtures.java` |
| 5 | 不改已有断言 / 不删测试 / 不加 `@Disabled` | 通过 | 本 PR 只新增测试文件，未修改 `#93`/`#94` 已合并的任何测试 |
| 6 | 领域层零框架依赖（`ArchitectureTest` FF-1~FF-6） | 通过 | `Tests run: 1, Failures: 0, Errors: 0, Time elapsed: 3.944 s` |
| 7 | PR 写 `Closes #61` | 通过 | PR 描述首行 |

### 关于第 3 部分：分两批完成

卡面第三部分要求「为 `SearchIndexProjector` 与 `NotificationProjector` 各写至少 2 个幂等测试」，并注明：

> 若 `T4-07`/`T4-08` 尚未合并，这部分测试可先写骨架并标注依赖，但**不能删掉或跳过**

**第一批（2026-12-01，未做）**：当时 `#66`/`#67` 对应的 PR **#93**/**#94** 仍为 OPEN，两个投影器是 `TODO(S3)` 空实现，且这两个 PR 各自已写了 `SearchIndexProjectorTest`（11 个）与 `NotificationProjectorTest`（11 个），并新建了同路径的 `fake/DiscoveryTestFixtures.java` 与 `fake/NotificationTestFixtures.java`。此时再写一份只能造出文件级冲突，合并顺序会退化成「谁的 fake 覆盖谁」。因此当时只交付第 1、2 部分。

**第二批（2026-12-02，已补齐）**：`#93`（`8a11fba`）与 `#94`（`1c2e7cd`）合并后，新增 `ProjectorIdempotencyTest`（**16 个用例**，两个 `@Nested` 类各 9 / 7 个），见下节。

#### 为什么不重复 `#93`/`#94` 已有的幂等用例

`#93`/`#94` 各自只覆盖了**一条**幂等路径（`duplicateEventIsIgnored` 覆盖「提问 + 回答」、`duplicateEventProducesSingleNotification` 覆盖「回答」），卡面要求「各至少 2 个」，因此补的是**没被覆盖的路径 + 机制本身的契约**，不是把已有用例换个名字再写一遍：

| 补充维度 | 为什么已有用例覆盖不到 |
| --- | --- |
| 九类事件全量重复投递 | 已有用例只测了 2 类，漏掉任何一处 `if (!firstTime(e)) return;` 都会逃过检查 |
| 计数器幂等（score / answerCount） | 已有用例只测了 `insert`，而**计数器重复累加无法回滚**，风险等级更高 |
| 去重键是 `(eventId, consumer)` 而非 `eventId` | 已有用例在单消费者场景下无法区分这两种键 |
| `markProcessed(eventId, consumer)` 参数顺序 | 写反后单消费者场景「看起来能用」，只在多消费者时暴露 |
| 去重不能过度（同内容不同 eventId） | 已有用例没有反方向的断言 |
| 通知侧去重键含收件人 | 已有用例全是单收件人事件，无法区分 `(eventId)` 与 `(eventId, recipientId)` |
| 重放不改动已读状态 | 已有用例只断言「条数不变」，没断言「行内容不变」 |

## 二、实现说明

### 1. 搜索：批量取作者，避免 N+1

```java
public PageResult<SearchResultView> search(SearchQuery query) {
    PageResult<SearchHit> hits = search.search(query);
    if (hits.items().isEmpty()) {
        return PageResult.empty(hits.page(), hits.size());
    }
    Map<Long, UserSummary> authors = identity.findUsers(authorIds(hits.items()));
    ...
}
```

- 一页 20 条命中若逐条调 `identity.findUser`，就是 20 次查询。`findUsers` 一次 `IN (...)` 解决。
- `authorIds()` 用 `LinkedHashSet` 而非 `HashSet`：去重是为了让 `IN (...)` 参数列表不重复，保序是为了让生成的 SQL 参数顺序稳定，出问题时能对着日志复现。
- 空命中直接返回 `PageResult.empty(page, size)`，连 `findUsers` 都不发。
- `total` 取端口返回值而非 `hits.items().size()`，否则前端分页条会以为只有一页。

### 2. 作者缺失时的占位：与 co-qa 保持同一句文案

```java
public static Author of(long id, UserSummary summary) {
    if (summary == null) {
        return new Author(id, "已注销用户", "STUDENT", false);
    }
    return new Author(id, summary.displayName(), summary.role().name(), summary.verified());
}
```

`co-qa` 的 `AuthorView.of` 已经用了同一句「已注销用户」。两个上下文各写一份映射，若各自演化，同一个已注销用户会在「问题详情」和「搜索结果」里显示成两种说法。所以这条约定单独用 `SearchResultViewTest` 钉住。

占位仍保留**真实 id**（不是 0），前端可能用它做跳转；`role` 给 `STUDENT`、`verified` 给 `false` 是最保守的取值——不冒充任何特权身份。

### 3. 相关问题：候选放大倍数与溢出防护

```java
private static final int CANDIDATE_MULTIPLIER = 2;

private static int candidateLimit(int limit) {
    return limit > Integer.MAX_VALUE / CANDIDATE_MULTIPLIER
            ? Integer.MAX_VALUE
            : limit * CANDIDATE_MULTIPLIER;
}
```

**为什么端口要多取一倍**：`findCandidatesSharingTags` 返回的是数据库能算的粗略序（共享标签数降序），而 `RelatedQuestionPolicy.rank` 还要按 Jaccard → 得分 → 已采纳三级排序。若端口只给 `limit` 条，排序阶段就没有换手余量——一个标签高度重合但得分低的问题会把真正该推荐的挤出候选集。

**为什么必须防溢出**：`limit` 接近 `Integer.MAX_VALUE` 时 `limit * 2` 溢出成负数，端口层拿到负数很可能拼出 `LIMIT -2` 这类非法 SQL。`relatedDoesNotOverflowCandidateLimit` 专门覆盖这条。

### 4. `limit <= 0` 与空标签：短路且不发查询

```java
if (limit <= 0) {
    return List.of();
}
List<String> tags = index.findTags(questionId);
if (tags.isEmpty()) {
    return List.of();
}
```

- `limit <= 0` 属于「不要结果」而不是参数错误，返回空列表即可，不抛异常。
- 两个短路都发生在查候选**之前**。测试断言 `index.candidateLimits` 为空，即一次候选查询都没发——不只是「返回了空列表」，而是真的没打数据库。

### 5. 测试替身：写方法记成列表而不是抛异常

`StubSearchIndex` 的 7 个写方法（`insert`/`updateText`/`adjustAnswerCount`/`adjustScore`/`markAccepted`/`setBountyOpen`/`markDeleted`）一律往 `unexpectedWrites` 里追加方法名。

抛异常会掩盖「到底调了几次」这个信息；记成列表则能在断言里同时看清「调了没有」和「调了几次」。`searchDoesNotWriteToIndex` 与 `relatedDoesNotTouchIdentityOrIndexWrites` 就是靠这个验证读路径不碰写端。

### 6. 替身文件为什么叫 `QueryTestFixtures`

`#93` 已经新建了 `co-discovery-application/src/test/java/com/campusoverflow/discovery/application/fake/DiscoveryTestFixtures.java`（内含 `RecordingIndex`、`InMemoryProcessed`）。同包同名类无法共存，所以本卡命名为 `QueryTestFixtures`，职责也不同——只覆盖读路径需要的三个替身：`StubSearchPort`、`StubSearchIndex`、`StubIdentity`。

## 三、测试输出

```
$ mvn -B -o -f backend/pom.xml test -pl co-discovery/co-discovery-application -am

[INFO] Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0 -- in com.campusoverflow.shared.util.MaskingTest
[INFO] Tests run: 63, Failures: 0, Errors: 0, Skipped: 0   ← co-discovery-domain
[INFO] Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0 -- in ...DiscoveryQueryServiceTest
[INFO] Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 -- in ...RelatedQuestionServiceTest
[INFO] Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0 -- in ...SearchResultViewTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in ...SearchIndexProjectorTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0 -- in ...NotificationProjectorTest
[INFO] Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0 -- in ...NotificationServiceTest
[INFO] Tests run: 9,  Failures: 0, Errors: 0, Skipped: 0 -- in ...ProjectorIdempotencyTest$SearchIndex
[INFO] Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0 -- in ...ProjectorIdempotencyTest$NotificationCenter
[INFO] Tests run: 67, Failures: 0, Errors: 0, Skipped: 0   ← co-discovery-application
[INFO] BUILD SUCCESS
```

```
$ mvn -B -o -f backend/pom.xml test -pl co-bootstrap -am \
    "-Dtest=ArchitectureTest" "-Dsurefire.failIfNoSpecifiedTests=false" "-DfailIfNoTests=false"

[INFO] Tests run: 1, Failures: 0, Errors: 0, Time elapsed: 3.944 s -- in com.campusoverflow.architecture.ArchitectureTest
[INFO] BUILD SUCCESS
```

> 注：`co-discovery-application` 的 67 个里，**29 个来自 `#93`/`#94`**（`SearchIndexProjectorTest` 12 + `NotificationProjectorTest` 11 + `NotificationServiceTest` 6）；本卡新增的是 `DiscoveryQueryServiceTest` 7 + `RelatedQuestionServiceTest` 10 + `SearchResultViewTest` 5 + `ProjectorIdempotencyTest` 16 = **38 个**（29 + 38 = 67）。

### 本卡新增的 38 个用例覆盖了什么

`DiscoveryQueryServiceTest`（7）

| 用例 | 验证点 |
| --- | --- |
| `searchMapsHitsThroughIdentity` | 11 个字段逐个对应，不做多余转换 |
| `searchQueriesAuthorsInOneBatch` | 3 条命中只调 1 次 `findUsers`，且 id 是去重后的 `[10, 11]` |
| `searchReturnsEmptyPageWhenNoHit` | 空结果不查 Identity，页码 `3` / 页大小 `10` 原样保留 |
| `searchShowsDeletedUserPlaceholder` | 作者不存在时显示「已注销用户」 |
| `searchKeepsTotalFromPort` | 本页 2 条、总数 57、`totalPages()` = 29 |
| `searchPassesQueryThroughUnchanged` | 查询条件原样交给端口，用例层不改写 |
| `searchDoesNotWriteToIndex` | 读路径不触碰投影写端 |

`RelatedQuestionServiceTest`（10）

| 用例 | 验证点 |
| --- | --- |
| `relatedRanksByJaccardSimilarity` | 3 候选按 Jaccard 降序，`similarity` 数值逐一核对（1.0 / 2/5 / 1/7） |
| `relatedBreaksTiesByScoreThenAccepted` | 相似度相同 → 得分高优先 → 已采纳优先 |
| `relatedTruncatesAfterRanking` | 截断发生在排序之后，取最相关的 2 条 |
| `relatedRespectsNonPositiveLimit` | `0` 与 `-3` 都返回空，且一次查询都没发 |
| `relatedReturnsEmptyForUnknownQuestion` | 无标签短路，不查候选 |
| `relatedReturnsEmptyWhenNoCandidate` | 端口返回空候选不抛异常 |
| `relatedAsksForTwiceTheLimit` | 请求 `limit=5` 时端口收到 `10` |
| `relatedDoesNotOverflowCandidateLimit` | `Integer.MAX_VALUE` 不溢出成负数 |
| `relatedMapsCandidateFields` | 候选视图字段逐个对应 |
| `relatedDoesNotTouchIdentityOrIndexWrites` | 读路径不查 Identity、不碰写端 |

`SearchResultViewTest`（5）

| 用例 | 验证点 |
| --- | --- |
| `mapsExistingUser` | 用户存在时逐字段透传 |
| `usesPlaceholderWhenUserMissing` | 占位文案与 `co-qa` 一致 |
| `placeholderKeepsOriginalId` | 占位仍保留真实 id，不是 0 |
| `exposesRoleAsString` | 角色以字符串暴露，不把 shared-kernel 枚举泄进 REST 契约 |
| `viewCarriesAllFields` | 视图 11 个字段完整 |

`ProjectorIdempotencyTest$SearchIndex`（9）—— 搜索投影器，`ProcessedEventStore` 按 `(eventId, consumer)` 去重

| 用例 | 验证点 |
| --- | --- |
| `duplicateEditIsIgnored` | 重复编辑不会把同一段文本更新两次 |
| `duplicateVoteIsIgnored` | 重复投票不会把 score 重复累加（**计数器无法回滚，比 insert 更危险**） |
| `duplicateDeleteIsIgnored` | 重复删除不会把问题标记两次 |
| `duplicateAcceptanceIsIgnored` | 重复采纳只标记一次 |
| `duplicateBountyEventsAreIgnored` | 重复悬赏事件不重复切换标记 |
| `everyEventTypeIsProcessedExactlyOnce` | 九类处理器各投两次，逐项断言只生效一次（**漏掉任何一处 `firstTime()` 守卫都会红**） |
| `dedupKeyIsPerEventNotPerPayload` | 内容相同但 eventId 不同的事件都生效（**去重不能过度**） |
| `dedupKeyIsScopedToThisConsumer` | 别的消费者处理过同一事件，本消费者仍要处理 |
| `markProcessedTakesEventIdThenConsumer` | 端口契约：参数顺序是 `(eventId, consumer)`，四个方向组合钉死 |

`ProjectorIdempotencyTest$NotificationCenter`（7）—— 通知投影器，`exists()` 按 `(sourceEventId, recipientId)` 去重

| 用例 | 验证点 |
| --- | --- |
| `duplicateAnswerNotifiesOnce` | 重复回答事件只通知一次 |
| `duplicateAcceptanceNotifiesOnce` | 重复采纳事件只通知一次 |
| `duplicateBadgeNotifiesOnce` | 重复徽章事件只通知一次 |
| `dedupKeyIncludesRecipientSoDistinctRecipientsAreKept` | 一条 @ 两人的评论投两次 → 仍「两人各一条」（不塌成 1 条、不涨成 4 条） |
| `dedupKeyIsPerEventNotPerPayload` | 内容相同但 eventId 不同的事件都通知 |
| `replayOnlyCollapsesSameRecipient` | 同一 eventId 通知不同收件人时都保留 |
| `replayDoesNotTouchExistingRow` | 重放不改动已存在通知的已读状态与 id |

## 四、复现步骤

```powershell
cd D:\javacode\CampusOverflow
git checkout feat/t4-02-discovery-query

$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.10"

# 应用层测试（本卡主要验证对象）
& "D:\Environment\apache-maven-3.9.16\bin\mvn.cmd" -B -o -f backend/pom.xml test `
  -pl co-discovery/co-discovery-application -am

# 架构规则 FF-1~FF-6
& "D:\Environment\apache-maven-3.9.16\bin\mvn.cmd" -B -o -f backend/pom.xml test `
  -pl co-bootstrap -am "-Dtest=ArchitectureTest" `
  "-Dsurefire.failIfNoSpecifiedTests=false" "-DfailIfNoTests=false"
```

本卡不需要 Docker、不需要数据库——全部是应用层单元测试。

## 五、踩坑记录

1. **同包同名 fake 会直接冲突**。动手前先看了 `#93`/`#94` 改动的文件列表，发现 `#93` 已占用 `fake/DiscoveryTestFixtures.java` 这个路径。如果没查，本卡会和 `#93` 撞在同一个文件上，合并时必然二选一。教训：并行开发时，新建 fake/工具类之前先确认同目录有没有别人正在加的东西。

2. **`Set-Content -Encoding UTF8` 在 PowerShell 5.1 下会加 BOM**，Java 编译报 `非法字符: '\ufeff'`。本轮改文件名后用了它，随后靠 `[System.IO.File]::ReadAllBytes` 读头三字节 `EF BB BF` 才发现，再用 `UTF8Encoding($false)` 重写修掉。改 Java/文档一律用 `write`/`edit` 工具，或 `[System.IO.File]::WriteAllText` + `UTF8Encoding($false)`。

3. **`mvn` 的 `-D` 参数在 PowerShell 下必须加双引号**。`-Dsurefire.failIfNoSpecifiedTests=false` 不加引号会被 PS 拆成两个参数，Maven 报 `Unknown lifecycle phase ".failIfNoSpecifiedTests=false"`。

4. **`co-discovery-application` 原本没有 `src/test` 目录**。`Test-Path` 返回 False，需要从零建目录结构，`surefire` 一开始连 "no tests" 都不打印（目录不存在与目录为空是两种表现）。

5. **两个投影器的幂等键不是同一个东西**。动手前先读了两个类的实现：`SearchIndexProjector` 用 `ProcessedEventStore.markProcessed(eventId, consumer)`（`(eventId, consumer)` 全局去重），`NotificationProjector` 用 `notifications.exists(eventId, recipientId)`（`(eventId, recipientId)` 按收件人去重）。若按「同一事件投两次只生效一次」这句话统一写断言，通知侧会写出「一个事件只能通知一个人」的错误期望——而 @ 提醒恰恰要通知多人。

6. **`markProcessed` 的参数顺序写反后不会立刻暴露**。原始 TODO 注释是 `markIfAbsent(CONSUMER, e.eventId())`，方法名和参数顺序都不对。若照着抄，单消费者场景下去重仍然「看起来能用」（同一事件仍被折叠），只有第二个消费者处理同一事件时才会互相吃掉。因此单独写了 `markProcessedTakesEventIdThenConsumer` 用四个方向组合把契约钉住。
