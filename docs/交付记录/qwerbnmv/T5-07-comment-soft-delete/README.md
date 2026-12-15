# T5-07 评论软删除 — 交付记录

- **卡号**：#116 `[S5-07] 评论软删除（后端全栈：迁移 + 领域 + 服务 + 接口 + 测试）`
- **里程碑**：Sprint 5 · PB-15（Must）
- **分支**：`feat/s5-07-comment-soft-delete`
- **交付人**：qwerbnmv
- **完成日期**：2026-12-10

## 一、做了什么

评论此前「只能发不能删」，误发的评论永久留在页面上（PB-15 的完整性缺口）。本卡把评论纳入与问题、回答同一套软删除口径（ADR-006）：

| 层 | 改动 |
| --- | --- |
| 迁移 | 新建 `V202609010201__qa_comment_soft_delete.sql`：`qa_comment` 加 `deleted_at DATETIME(6) NULL` + `idx_comment_question_alive (question_id, deleted_at)`；新建 `V202609010202__qa_comment_parent_index.sql`：`idx_comment_parent (parent_id)`（评审后补） |
| 领域 | `Comment` 加 `deletedAt` 字段、`softDelete(Actor, boolean, Instant)`、`deleted()`、`deletedAt()`；`reconstitute` 加 `Instant deletedAt` 参数；`CommentRepository` 加 `findByParentId` |
| 基础设施 | `CommentJpaEntity` 加 `deletedAt`；`CommentJpaRepository` 加派生查询 `findByParentId`；`CommentRepositoryAdapter.save` 的更新分支回写 `deletedAt`；`JdbcQaReadModel.findComments` 的 SQL 加 `deleted_at IS NULL` |
| 应用 | `CommentService` 注入 `IdentityApi`，新增 `delete(Actor, long)` 用例（权限 + 级联软删二级回复）；`post` 取父评论时加 `.filter(c -> !c.deleted())`（评审后补，与 `delete` 对称） |
| 接口 | `CommentController` 加 `DELETE /api/v1/comments/{id}`，成功返回 204 |

## 二、关键决策

### 1. 适配器 `save` 必须改更新分支（不改等于没做）

`CommentRepositoryAdapter.save` 原来是有 id 就早退：

```java
if (c.id() != null) {
    return c;                       // 早退
}
```

评论正文确实不可编辑，但**软删除是「改」不是「增」**。早退的话 `softDelete` 只改了内存里的 `deletedAt`，数据库里永远是 NULL，删除功能静默失效——而单元测试因为测试替身 `InMemoryComments.save` 是无条件 `store.put`，反而全绿。改成与 `AnswerRepositoryAdapter` 同形状：先取实体（新建或 `findById().orElseThrow()`），再回写可变字段。

**为什么更新分支只回写 `deletedAt` 一个字段**：`Comment` 的其余字段（`targetType` / `targetId` / `questionId` / `authorId` / `parentId` / `body` / `createdAt`）全是 `final`，创建后不可能变。逐个回写是噪音，还会让后人误以为正文可编辑。

### 2. 幂等只有一条路径：应用层 `.filter(c -> !c.deleted())`

领域层 `Comment.softDelete` **不写**「已删除就幂等返回」的分支。重复删除由应用层在取聚合时就过滤掉：

```java
Comment comment = comments.findById(commentId)
        .filter(c -> !c.deleted())
        .orElseThrow(() -> new NotFoundException("QA-4003", "评论不存在或已删除：" + commentId));
```

依据是 `QA-4003` 的定义字面就包含「已删除」。两处都判会让同一个结果有两条代码路径，评审时说不清哪条生效。`CommentDeleteTest#domainDoesNotGuardAgainstRepeatedDelete` 专门钉住这条——直接对同一聚合调两次 `softDelete`，第二次覆盖 `deletedAt` 而不抛异常。

### 3. 新开 `QA-3005` 而不是复用 `QA-3003`

`QA-3003` 的文案已被问题和回答两处共用（「只有回答者本人或课程管理者可以删除该回答；只有提问者或课程管理者可以删除该问题」）。再塞进评论会让「一码多义」从 2 处涨到 3 处，前端无法按码区分是哪类内容被拒。`QA-3005` 的文案单独写「只有评论作者或课程管理者可以删除该评论」。

### 4. `QA-4003` 落地后 `QA-1018` 的语义收窄

`QA-1018` 原来被注释成「指导书 3.7 对应的码是 `QA-4003`」，暗示两者等价。实际上：

- `QA-1018` = 回复时**父评论 id 查不到**（`CommentService.post` 里 `cmd.parentId()` 找不到）
- `QA-4003` = 删除时**目标评论查不到或已删**（`CommentService.delete` 里 `.filter` 过滤后为空）

两个码在 T5-07 之后各管一段，错误码对照表里已写明分工，不再混用。

### 5. 级联软删二级回复

`Comment.post` 限制了「只能回复顶层评论」，评论最多两层。父评论被删时它的直接回复一并软删，成本只有一次 `findByParentId`。父评论没了、回复还留着会成为孤儿数据。

**级联时对回复用 `actorManagesCourse = true`**：操作人已经通过了父评论的权限校验，不该因为回复是别人写的就删不掉。若传 `false`，作者删自己的评论时会因为回复是别人写的而抛 `QA-3005`。

`findByParentId` **不过滤 `deleted_at IS NULL`**：级联时要看到已经删掉的回复，避免对已删除的重复调用 `softDelete`（`CommentDeleteTest` 里专门有一条用例挂一条先被删掉的回复再删父评论）。

### 6. `deletedAt()` 访问器

卡面第 2 步列了要加字段、`softDelete`、`deleted`、`reconstitute` 参数，**漏了 `deletedAt()`**；但第 3.5 步的适配器代码直接用了 `c.deletedAt()`。`Comment` 原本只有 8 个访问器（`id` / `targetType` / `targetId` / `questionId` / `authorId` / `parentId` / `body` / `createdAt`），没有这个。同类先例 `Question.java:165` 与 `Answer.java:112` 都有，评论是唯一缺的。本卡补上，否则适配器编译不过。

### 7. 读模型测试断言 SQL 文本而非查数据

`co-qa-infrastructure` 没有测试库（全仓无 H2、无 Testcontainers 的 test 依赖）。起一个真库只为了验一条 `WHERE` 的成本远超收益，而「删掉的评论还能被查出来」这个 bug 的根因**只可能**是 SQL 少了 `deleted_at IS NULL`——业务代码不参与这条查询。所以用 Mockito mock `NamedParameterJdbcTemplate`，`ArgumentCaptor` 抓 SQL 文本断言。同时断言过滤条件挂在 `question_id` 之后、无 `JOIN`（防止误把 `qa_question` 的 `deleted_at` 条件抄过来——两张表都有这个列名，抄错不报错但语义完全不同）。

### 8. `parent_id` 单独建索引（评审后补，`V202609010202`）

`qa_init` 建 `qa_comment` 时只有 `PRIMARY KEY (id)` 和 `KEY idx_comment_question (question_id)`，`parent_id` 上没有任何索引。而级联软删走的是 Spring Data 派生查询 `findByParentId(long)`，`CommentService.delete` 每删一条评论就调一次——没有索引就是全表扫。

`V202609010201` 加的 `idx_comment_question_alive (question_id, deleted_at)` **覆盖不到这个查询**：联合索引的最左前缀是 `question_id`，按 `parent_id` 等值查用不上。所以另开一条迁移 `V202609010202__qa_comment_parent_index.sql`：

```sql
CREATE INDEX idx_comment_parent ON qa_comment (parent_id);
```

两条索引服务两条不同路径，不能互相替代：读路径按 `question_id` 过滤存活评论，删除路径按 `parent_id` 找级联目标。

### 9. 已删除的父评论不能再被回复（评审后补）

`post` 里取父评论原本没有过滤 `deleted()`，而同一个类的 `delete`（`:85`）刻意加了 `.filter(c -> !c.deleted())`——两处不对称。

后果是父评论软删后仍能发二级回复：这条回复的 `parent_id` 指向已删评论，读模型的 `deleted_at IS NULL` 把父评论滤掉，回复就成了孤儿。`QuestionDetailPage.tsx:180` 是平铺 `comments.map()` 不分组的，孤儿会显示成一条无主的顶层评论。

这不是纯理论问题：页面加载后、提交前父评论被别人删掉，就是一条真实可达的竞态。修法是加同一层过滤，错误码仍用 `QA-1018`（语义就是「父评论不存在」）：

```java
Comment parent = cmd.parentId() == null ? null
        : comments.findById(cmd.parentId())
                .filter(c -> !c.deleted())
                .orElseThrow(() -> new NotFoundException("QA-1018", "父评论不存在：" + cmd.parentId()));
```

配套用例 `CommentServiceTest#postingReplyToDeletedParentIsNotFound`（发评论 → 删它 → 再回复它 → 期望 `QA-1018`），并断言没有新增孤儿、失败的发帖不发事件。**做过对照实验**：临时去掉这层 `filter`，该用例在第 132 行立即变红（`Tests run: 12, Failures: 1`）；还原后全绿——证明用例真的钉住了这个缺陷，不是摆设。

## 三、测试

新增 **19 个用例**，全部通过：

| 模块 | 文件 | 用例数 | 覆盖 |
| --- | --- | --- | --- |
| `co-qa-domain` | `CommentDeleteTest`（新） | 8 | 作者可删 / 课程管理者可删 / 路人 403 `QA-3005` / 领域不防重复删 / 新建未删 / `reconstitute` 携带 `deletedAt` / `reconstitute` 无 `deletedAt` 为活 / 删回复不影响父评论 |
| `co-qa-application` | `CommentServiceTest`（+7） | 12 | 作者删自己评论 + 重复删 404 `QA-4003` / 课程管理者删别人评论 / 路人 403 `QA-3005` / 删不存在的 404 `QA-4003` / 删父评论级联回复（含已删的不重复删） / 删一条不影响同问题下其他评论 / **回复已删父评论 404 `QA-1018` 且不产生孤儿**（评审后补） |
| `co-qa-infrastructure` | `JdbcQaReadModelTest`（新） | 4 | SQL 含 `deleted_at IS NULL` / 过滤条件位置与无 `JOIN` / 排序稳定 / 命名参数 `:qid` |

**已有测试零改动**（只改了两处编译必要的适配）：

- `QaTestFixtures.InMemoryComments` 加 `findByParentId` 实现（接口新增方法的必然结果）+ 一个 `all()` 断言辅助
- `CommentServiceTest` 的构造调用加 `identity` 参数（构造函数新增依赖的必然结果）

**没有修改任何已有断言，没有删除任何测试，没有加 `@Disabled`。**

## 四、验证

```
mvn -B -o -f backend/pom.xml test
BUILD SUCCESS
```

全量 **365 个测试全绿**（本卡新增 19）：

| 模块 | 用例数 | 变化 |
| --- | --- | --- |
| `co-shared-kernel` | 2 | — |
| `co-identity-domain` | 17 | — |
| `co-identity-application` | 22 | — |
| `co-qa-domain` | **61** | +8（53 → 61） |
| `co-qa-application` | **45** | +7（38 → 45） |
| `co-qa-infrastructure` | **4** | 新增（原无 `src/test`） |
| `co-reputation-domain` | 15 | — |
| `co-reputation-application` | 27 | — |
| `co-discovery-domain` | 63 | — |
| `co-discovery-application` | 80 | — |
| `co-discovery-interfaces` | 28 | — |
| `ArchitectureTest` | 1 | — |

`ArchitectureTest`（FF-1 ~ FF-6）通过：领域层零框架依赖，`Comment` 只 import 了 `shared.domain` 与 `shared.security`，没有 Spring 注解。

## 五、卡面偏差（3 处，均为描述不准，需求本身照做）

| # | 卡面写法 | 实际做法 | 理由 |
| --- | --- | --- | --- |
| 1 | 第 2 步未列 `deletedAt()` 访问器 | 补上 `public Instant deletedAt()` | 第 3.5 步的适配器代码直接调用它，不加编译不过；`Question`/`Answer` 都有先例 |
| 2 | 第 3 步只说「`CommentRepository` 加 `findByParentId`」 | 同时改了 `CommentJpaRepository`（加派生查询）与 `QaTestFixtures.InMemoryComments`（加实现） | 接口加方法后两个实现都必须跟上，否则 test-compile 失败 |
| 3 | 未提迁移索引 | 额外加 `idx_comment_question_alive (question_id, deleted_at)`（`V202609010201`）与 `idx_comment_parent (parent_id)`（`V202609010202`） | 前者服务读路径 `question_id = ? AND deleted_at IS NULL`，可直接走前缀；后者服务级联删除的 `findByParentId`，`parent_id` 在 `qa_init` 里无索引。两条都不影响正确性，但评论量大时分别是回表过滤与全表扫 |

## 六、踩坑

1. **`PageResult.empty` 的 `total` 恒为 0**（上一批次 #61 已修，本卡无关联，但同样的坑提醒：`CommentRow` 列表不走分页，不受影响）
2. **PS 5.1 的 `mvn -D` 参数必须数组传参**：`$a = @("-B","-o","-f","backend/pom.xml","test"); & $mvn @a`。直接 `& $mvn -B -o -DskipITs` 会被拆成独立参数报 `Unknown lifecycle phase`
3. **`co-qa-infrastructure` 原本没有 `src/test` 目录**：`Test-Path backend\co-qa\co-qa-infrastructure\src\test` → `False`。新建后第一次 `test-compile` 才发现 `spring-boot-starter-test` 已经在 pom 里（`:48-52`），不用加依赖
4. **中文注释乱码不影响编译**：`Get-Content` 默认 GBK 读 UTF-8 文件时中文会显示成乱码，但 `git grep` 与 Maven 编译器都按 UTF-8 处理，实际文件内容正常。判断是否真乱码要看 `git diff`，不要看 `Get-Content` 的输出
