# T4-06 通知红点 SSE + 问题列表压测（#65）

卡面：[#65 \[T4-06\] SSE 通知红点 + 问题列表压测](https://github.com/hbuas-se-2026fall/cs2411-team04-campus-overflow/issues/65)
（PB-43 实时通知 5 点 + PB-45 压测 3 点，均为 Could 级）

| 项 | 值 |
| --- | --- |
| 分支 | `feat/t4-06-sse-and-loadtest` |
| 起点 | `33b6faa Merge pull request #98`（develop） |
| 环境 | JDK 21.0.10 / Maven 3.9.16 / Node 24.21.0 / Docker 29.9.3 |
| 后端 | Spring Boot 3.4.5，`dev,demo` profile，8080 |
| 前端 | Vite 5.4.21 dev server，5173 |

## 一、两项功能

### 1. 通知红点实时推送（SSE）

**改造前**：顶栏每 30 秒轮询一次 `GET /api/v1/notifications/unread-count`，最多延迟 30 秒。

**改造后**：浏览器开一条 `EventSource('/api/v1/notifications/stream')`，服务端在通知落库时推一条增量。
轮询保留为兜底（浏览器不支持 SSE / 连续重连失败 / 会话过期时自动落回 30 秒粒度）。

实测推送延迟 **309 ms**（验收要求 ≤ 1 秒）。

**红点既能涨也要能降**：只推正向增量会让红点在「点开通知页」后一直挂着不消。
所以 `NotificationService.markRead` / `markAllRead` 也推增量，delta 为负数（-1 / -affected），
只在**真的从未读变已读**时推——重复点击不推，否则红点会越减越小甚至变负。
`NotificationsPage` 动作成功后经 `unreadBus` 发一次「变了」信号，`Header` 收到后重新取绝对数。

**另加一层常驻对账**：每 120 秒拉一次绝对数。两个原因——
反代若吞掉 SSE 事件，连接看起来是好的、也不报错，红点会永久停住；
推送发生在事务提交前的固有误差（见 `NotificationPushPort` 的「已知限制」）不会自己消失。
间隔取 120 秒而非 30 秒：这是纠偏，不是主通路。

**绝对数覆盖要判「干不干净」**（复审建议 1）：红点的值有三个来源——SSE 增量、建连基线、
以及页内信号与对账触发的 HTTP 绝对数，三者到达顺序没有保证。两个具体的坏情况：

- 绝对数先落地成 0，随后 SSE 的 `-2` 到达 → `0 + (-2) = -2`。徽章的渲染条件是 `unread > 0`，
  负值会让红点直接消失，而后续的 `+1` 从 -2 加到 -1 仍然不显示，要等下一次对账才恢复。
- 绝对数请求在途期间有增量到达 → 这份绝对数是否已包含那条增量是不确定的（服务端推增量
  发生在事务提交**之前**，并发的 `countUnread` 可能看到也可能看不到），拿它覆盖会引入 ±1
  误差，方向还不确定。

所以红点的算法抽成了纯函数 `frontend/src/unreadCount.ts`（12 个用例覆盖）：

| 函数 | 作用 |
| --- | --- |
| `clampUnread(value)` | 收敛到非负有限数，挡住负值与 `NaN` |
| `applyDelta(current, delta)` | 应用增量并钳到 0，被钳住后后续正增量能正常往上走 |
| `canAcceptAbsolute(seqAtRequest, seqNow)` | 请求发出到响应落地之间有没有增量插进来，有就放弃这次覆盖 |

放弃的那次不会让红点停住：增量本身已经落在状态里，下一次对账或重连基线会收敛。

### 2. 问题列表压测

`http/load-test.ps1` 三档压测，结果见 [docs/reports/load-test.md](../../reports/load-test.md)。

| 并发 | QPS | P50 | P95 | P99 | 错误率 |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 593.3 | 16.3 ms | 20.5 ms | 31.1 ms | 0.00% |
| 50 | 1,401.2 | 33.6 ms | 50.6 ms | 69.9 ms | 0.00% |
| 100 | 1,454.5 | 66.6 ms | 103.9 ms | 145.3 ms | 0.00% |

缓存命中率 **99.99%**（202,848 命中 / 30 回源）。

## 二、卡面三个坑分别怎么解决的

卡面明确要求「PR 描述写清这三个坑分别怎么解决的」，逐条回答。

### 坑 1：CSRF 会不会拦掉 SSE？

**结论：不会。** Spring Security 的 `CsrfFilter` 只对非安全方法（POST/PUT/DELETE/PATCH）做校验，
`/stream` 是 GET，天然不经过 CSRF 检查。

但有一个必须做对的点：**不要为了让 SSE 通而把它加进 `permitAll`**。
`/api/v1/notifications/stream` 保持受 `anyRequest().authenticated()` 保护，
未登录时返回 401 而不是「建立一条空流」——后者会让前端以为连上了，实际永远收不到推送。

`NotificationSseController#stream` 通过 `@Parameter(hidden = true) Actor actor` 拿到当前用户，
`ActorArgumentResolver` 在未登录时会抛 `AuthenticationCredentialsNotFoundException`，
所以这条路径的鉴权是完整的。

### 坑 2：`EventSource` 不能带自定义头，怎么传凭证？

**结论：本项目不需要传。** 会话凭证是 HttpOnly 的 `SESSION` Cookie
（`application.yml` 里 `server.servlet.session.cookie.http-only: true`），
同源请求浏览器自动携带，原生 `EventSource` 直接可用。

所以卡面提到的「退回 `fetch` + `ReadableStream`」这条不适用。真要退回，代价是手写 SSE 分帧解析
（`event:` / `data:` / 空行分隔）与手动重连，而 `EventSource` 的重连、`Last-Event-ID` 都是免费的。

**但这条结论有前提**：如果将来把认证改成 Bearer Token（`Authorization` 头），
`EventSource` 就走不通了，必须换 `fetch` + `ReadableStream`，或者把 token 塞进 query string
（不推荐，会进日志）。已写进代码注释。

### 坑 3：连接生命周期怎么管，怎么防内存泄漏？

这是本卡花时间最多的一处。最终实现有**五条**清理路径，全部收敛到同一个幂等的 `remove(userId, emitter)`：

| # | 触发时机 | 回调 |
| --- | --- | --- |
| 1 | 请求正常结束 | `emitter.onCompletion` |
| 2 | 超过 30 分钟（与 `spring.session.timeout` 对齐） | `emitter.onTimeout` |
| 3 | 容器检测到客户端断开 | `emitter.onError` |
| 4 | 推送时抛 `IOException` / `IllegalStateException` | `pushUnreadDelta` 内主动移除 |
| 5 | **心跳写失败** | `@Scheduled` 每 20 秒 ping 一次，失败的摘掉 |

**第 5 条是实测发现必须加的。** 最初的实现只有前 4 条，测试时发现：浏览器做一次页面跳转
（`Page.navigate`）会直接丢弃 `EventSource`，但 Servlet 容器**不会**因此回调 `onCompletion`
或 `onError`——它要等到这条异步请求真正需要写数据、写失败时才察觉。
结果每跳一次页面就在服务端留下一条要等 30 分钟超时才回收的死连接。

诊断脚本（`D:\dsh-mywork\diag-sse.mjs`，未入库）记录了修复前后对比：

```
修复前（无心跳）：+5s connections=3 → +20s connections=3 → ... 一直 3 条
```

加心跳后同一脚本：

```
+5s  connections=3   （StrictMode 双挂载 + 浏览器丢弃首个 EventSource，正常）
+20s connections=1   （心跳清掉僵尸，收敛）
+91s connections=1   （长期稳定）
```

心跳的第二个好处：避免中间的反向代理把长时间无数据的空闲连接掐掉。

**幂等性**：`remove` 用 `Set.remove(emitter)` 的返回值判断是否真的删掉了，
只在真删掉时 `decrementAndGet`，所以重复回调不会把 Gauge 减成负数（有专门用例 `removeIsIdempotent` 覆盖）。

**并发安全**：注册与摘除都走 `connections.compute(...)` / `computeIfPresent(...)`，
抢的是同一个 key 上的锁。最初写的是 `connections.remove(userId, emitters)` 两参重载，
评审指出它防不住一个交错：摘除线程判空为真之后、真正执行 `remove` 之前，
注册线程往**同一个 set** 里 add 了新连接，随后整个 set 被删掉——
新连接收不到推送，而 Gauge 已经 +1 且永不 -1。
两参 `remove(key, value)` 只能防「值被换成另一个 set」，防不住「往同一个 set 里 add」。

改法（`SseNotificationPusher#remove`）：

```java
boolean[] removed = {false};
connections.computeIfPresent(userId, (id, emitters) -> {
    if (!emitters.remove(emitter)) {
        return emitters;              // 已经摘过了，保持原样
    }
    removed[0] = true;
    return emitters.isEmpty() ? null : emitters;   // 空集合返回 null，等价于删除这个 key
});
if (!removed[0]) {
    return;                            // 幂等：没真删掉就不动计数
}
activeConnections.decrementAndGet();
```

`register` 的 `add` 同样挪进 `compute(...)`，两个写操作才在同一把锁下互斥。
有 `concurrentRegisterAndRemoveEndsAtZero`（200 轮 × 8 线程并发 register+remove）
与 `newConnectionSurvivesConcurrentCleanupOfOldOne`（`CountDownLatch` 对齐两个线程）两个用例钉住。

**每用户连接数上限 10 条**（评审 P3-2）。超限时**淘汰最旧一条**而不是拒绝新连接——
不让「开第 11 个标签页」变成打不开页面。
最旧判定不能靠 `Set` 的迭代顺序：`ConcurrentHashMap.newKeySet()` 的顺序取决于 hash，
按 `iterator().next()` 会淘汰掉刚建的那条而留下僵尸（`registerBeyondLimitEvictsOldest`
第一次跑就是这么失败的）。改为维护 `registeredAt: Map<SseEmitter, Long>` + `AtomicLong sequence`，
按注册序号取最小。

## 三、为什么不推绝对未读数，只推增量

`NotificationPushPort#pushUnreadDelta(long recipientId, int delta)` 只带增量。三个理由：

1. **读到未提交数据**：推送发生在事务内（`NotificationProjector.notify` 里 `save` 之后），
   此时若去查 `countUnread` 会读到未提交的行，数字可能偏小甚至为 0。
2. **多标签页互相覆盖**：两个标签页各自推绝对数，晚到的旧值会覆盖新值，红点倒着走。
   推 +1 让每个标签页本地累加，天然一致。
3. **建连时单独推基线**：`NotificationSseController` 在注册后立刻推一条 `baseline`（绝对数），
   把本地计数摆正。之后收到的都是增量。

**前端要处理「基线与增量乱序」**：两次网络事件没有顺序保证，若增量先到、基线后到，
直接 `setUnread(baseline)` 会把刚加上的增量覆盖掉，红点少 1。
`unreadStream.ts` 用 `pendingDelta` 缓冲：基线未到时先攒着，基线落地时一次性补加。
有专门用例覆盖（`增量先于基线到达时基线落地后补加`，断言 5 + 2 = 7）。

## 四、SSE 验收证据

三项验收全部实跑取证，脚本 `D:\dsh-mywork\shot-65-sse.mjs`（未入库，属一次性取证工具）。

| 验收项 | 结果 | 证据 |
| --- | --- | --- |
| 2. 另一窗口操作后红点 1 秒内更新 | **309 ms** | `01-sse-realtime-badge.png`（顶栏红点显示 3） |
| 3. 断网 10 秒恢复后重连且不重复 | 连接数 1 → 1（增量 0），重连后推送仍生效（红点 3 → 4） | `02-sse-after-reconnect.png` |
| 4. 登出后 emitter 被清理 | 连接数 1 → 0，回到基线 | 日志 `SSE 连接关闭 userId=4 ... 全局剩余=0` |

**评审后的复验**（`D:\dsh-mywork\verify-65-fixes.mjs`，走真实 nginx + backend，非 dev server）：

```
=== P1-1：已读后推负数增量 ===
  [owner +10ms]   baseline {"count":1}
  [owner +582ms]  unread   {"delta":1}
  [owner +1524ms] unread   {"delta":-2}
read-all -> 200 {"updated":2}
流上收支: baseline=1 正向和=1 负向和=-2 合计=0，实际未读数=0
P1-1: PASS

=== P2-3：并发建连与断开 ===
5 条连接建立后 gauge = 5
已全部断开，等心跳收敛…
收敛后 gauge = 0
P2-3: PASS
```

**这个脚本前后错了四次，每次都值得记下来**：

1. 指标打 `http://localhost/actuator/prometheus`（走 nginx）→ 404。nginx 只暴露
   `/actuator/health`，prometheus 不在公开路由，这是有意的安全设计，不该为测试放开。
   改为直连 `http://localhost:8080`。
2. 客户端 `destroy()` 之后立刻读 gauge → 仍是非 0，误判 FAIL。容器要等下一次写失败
   （心跳 20 秒）才发现连接没了。改成轮询等收敛。
3. 复用了登录时那份 CSRF cookie 去写，间歇性 403 `AUTH-403-CSRF`。改成每次写之前
   重新 `GET /api/v1/auth/csrf` 取一次令牌（与前端 `api.ts` 的行为一致）。
4. 断言写的是「读 `before` 时刻的快照 > 0」，但 outbox relay 是异步投递——
   读 unread-count 的那一刻通知可能还没落库，`before` 会是 0 而通知随后才从流上推过来。
   改成断言「流上收支平衡」：`baseline + 正向和 + 负向和 == 已读后的真实未读数`。

**取证方法上的两个关键点**（第一次都踩错了）：

1. **两个标签页共享 Cookie 罐**，登录 B 会覆盖 A 的会话，最后两个窗口是同一个账号。
   改用「真实浏览器页面扮演收通知的 A」+「Node 端独立 Cookie 罐扮演发动作的 B」，会话才真正隔离。
2. **必须挑 A 本人提的问题**去作答。第一次随手取了列表第一条（是王老师提的），
   回答它只会通知王老师，于是出现「接口 200 但红点不动」的假阴性。

第 4 条必须点真实的「退出」按钮，不能直接 `fetch('/auth/logout')`——
后者只让服务端会话失效，不走 React 的 `setMe(null)`，effect 不清理，`EventSource` 仍然挂着。

## 五、新增指标

| 指标 | 类型 | 用途 |
| --- | --- | --- |
| `co_notification_sse_connections` | Gauge | 当前活跃 SSE 连接数（验收第 4 条靠它验证归零） |
| `co_notification_sse_pushed_total` | Counter | 成功投递的增量条数 |
| `co_notification_sse_failed_total` | Counter | 投递失败次数（连接已断，已清理） |
| `co_qa_list_cache_total{result}` | Counter | 缓存命中/未命中/异常，`result` 标签区分 |

全部可在 `/actuator/prometheus` 抓取。

## 六、测试

```
mvn -B -o -f backend/pom.xml test -pl co-discovery/co-discovery-application,co-discovery/co-discovery-interfaces -am
```

| 模块 | 用例数 | 说明 |
| --- | ---: | --- |
| `co-shared-kernel` | 2 | |
| `co-identity-domain` | 17 | |
| `co-identity-application` | 22 | |
| `co-qa-domain` | 53 | |
| `co-qa-application` | 38 | |
| `co-reputation-domain` | 15 | |
| `co-reputation-application` | 27 | |
| `co-discovery-domain` | 63 | |
| `co-discovery-application` | **80** | 含新增 `NotificationProjectorPushTest` 5、`NotificationServicePushTest` 7 |
| `co-discovery-interfaces` | **28** | `SseNotificationPusherTest` 22 + `NotificationSseControllerTest` 6 |
| `co-bootstrap` | 1 | `ArchitectureTest` |
| **合计** | **346** | 全绿，0 Failures / 0 Errors |

> `co-qa-infrastructure` 没有 `src/test` 目录，缓存指标改动由端到端压测验证（见压测报告的
> `/actuator/prometheus` 实测输出），不写单元测试——`RedisQuestionListCache` 的唯一逻辑是
> 拼 key 与加计数，前者由集成行为覆盖，后者是 Micrometer 的 `Counter.increment()` 直调，
> 单独写测试只能测到「我调了 increment」，没有信息量。

前端：

```
tsc --noEmit            exit=0
vitest run              56 passed（unreadStream.test.ts 15 + unreadCount.test.ts 12 + markdown.test.ts 29）
vite build              exit=0
```

## 七、新增/改动文件

**后端**

| 文件 | 性质 |
| --- | --- |
| `co-discovery/co-discovery-application/.../NotificationPushPort.java` | 新增（端口） |
| `co-discovery/co-discovery-application/.../NotificationProjector.java` | 改（加推送） |
| `co-discovery/co-discovery-application/.../NotificationService.java` | 改（已读推负数增量） |
| `co-discovery/co-discovery-interfaces/.../SseNotificationPusher.java` | 新增（连接注册表 + 心跳） |
| `co-discovery/co-discovery-interfaces/.../NotificationSseController.java` | 新增（`/stream`） |
| `co-discovery/co-discovery-interfaces/pom.xml` | 改（加 micrometer-core） |
| `co-discovery/co-discovery-application/src/test/.../NotificationProjectorPushTest.java` | 新增（5 用例） |
| `co-discovery/co-discovery-application/src/test/.../NotificationServicePushTest.java` | 新增（7 用例） |
| `co-discovery/co-discovery-interfaces/src/test/.../SseNotificationPusherTest.java` | 新增（22 用例） |
| `co-discovery/co-discovery-interfaces/src/test/.../NotificationSseControllerTest.java` | 新增（6 用例） |
| `co-qa/co-qa-infrastructure/.../RedisQuestionListCache.java` | 改（缓存指标） |
| `co-qa/co-qa-infrastructure/pom.xml` | 改（加 micrometer-core） |

**前端**

| 文件 | 性质 |
| --- | --- |
| `frontend/src/unreadStream.ts` | 新增（SSE 客户端） |
| `frontend/src/unreadStream.test.ts` | 新增（15 用例） |
| `frontend/src/unreadCount.ts` | 新增（红点归约的纯函数：钳零、应用增量、判断绝对数可否覆盖） |
| `frontend/src/unreadCount.test.ts` | 新增（12 用例） |
| `frontend/src/unreadBus.ts` | 新增（跨组件「未读变了」信号） |
| `frontend/src/App.tsx` | 改（`Header` 用 SSE，`useEffect` 依赖 `me?.id`，常驻对账） |
| `frontend/src/pages/NotificationsPage.tsx` | 改（已读后发信号） |

**部署**

| 文件 | 性质 |
| --- | --- |
| `deploy/nginx.conf` | 改（SSE 专用 location） |

**脚本与文档**

| 文件 | 性质 |
| --- | --- |
| `http/load-test.ps1` | 新增（压测脚本，UTF-8 BOM） |
| `http/load-test-result.json` | 新增（压测原始数据） |
| `docs/reports/load-test.md` | 新增（压测报告） |
| `docs/交付记录/qwerbnmv/T4-06-sse-and-loadtest/README.md` | 新增（本文件） |
| `docs/交付记录/qwerbnmv/T4-06-sse-and-loadtest/*.png` | 新增（2 张截图） |

## 八、踩坑记录

1. **`useEffect` 依赖 `me` 对象导致 SSE 反复重连**。`AuthProvider.refresh()` 每次都
   `setMe(await api.me())`，即使内容一样也是新对象引用。依赖整个对象会让 effect 在每次刷新后重跑，
   也就是断开重连一次。改成依赖 `me?.id` 这个原始值，只有真正换账号才重跑。
   （这个 bug 在开发模式下被 StrictMode 的双挂载掩盖了，是靠服务端连接数日志才发现的。）

2. **PowerShell 5.1 会把无 BOM 的 `.ps1` 按 GBK 读**。`write` 工具写的脚本没有 BOM，
   中文注释被拆坏后报一连串假语法错误（`Unexpected token 'catch'`）。
   仓库现有脚本都是 UTF-8 with BOM，本次也统一补上。

3. **jar 被运行中的进程占用**。`spring-boot:repackage` 报
   `Unable to rename 'campus-overflow.jar' to 'campus-overflow.jar.original'`。
   必须先 kill 掉跑着这个 jar 的 java 进程再打包。

4. **Micrometer 同名指标只能有一条 HELP**。三个 Counter 各写不同 `description`，
   hit/miss 也显示成「读写异常次数」。改为共用同一句描述。

5. **`SseEmitter` 的 `onCompletion` 在浏览器跳页时不触发**（见坑 3 的详细分析）。
   这是心跳存在的原因。

6. **压测脚本必须每个 worker 独立登录**。共享会话会让服务端在 session 上串行化，
   压出来的是锁竞争而不是接口性能。

7. **`ConcurrentHashMap.newKeySet()` 的迭代顺序不是插入顺序**。按 `iterator().next()`
   取「最旧连接」会淘汰掉刚建的那条（`registerBeyondLimitEvictsOldest` 就是这么失败的）。
   要真按时间淘汰，得自己维护序号。

8. **`SseEmitter.send` 有重载陷阱**。`send(event)` 与 `send(event, timeout)` 都是 public，
   而清理逻辑只该挂在「真实推送」这一条路径上。把 `deliver` / `probe` 拆成两个方法、
   用 `send(event, true)` 与 `send(event, false)` 区分是否计入 `pushed_total`——
   否则心跳会随在线时长线性膨胀，把真实推送量淹掉。

9. **写端到端脚本时，断言不要依赖「读快照的时机」**。outbox relay 是异步投递，
   `read-all` 之后立刻读 `unread-count` 拿到的可能是投递前的旧值。
   改用「流上收支平衡」这种自洽的断言（`baseline + Σ正向 + Σ负向 == 终值`），
   与投递时序解耦。
