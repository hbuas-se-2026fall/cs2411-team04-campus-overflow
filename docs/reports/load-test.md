# 问题列表压测报告（T4-06 / PB-45）

| 项 | 值 |
| --- | --- |
| 执行时间 | 2026-12-05 17:02:44（Asia/Shanghai） |
| 被测接口 | `GET /api/v1/questions?page=1&size=20` |
| 目标环境 | 本机 Docker Compose：`co-mysql` 8.0.39 + `co-redis` 7-alpine + `co-backend`（Spring Boot 3.4.5 / JDK 21.0.10） |
| 压测工具 | `http/load-test.ps1`（PowerShell runspace 池，非依赖外部工具） |
| 每档时长 | 60 秒 |
| 并发档位 | 10 / 50 / 100 |
| 原始数据 | `http/load-test-result.json` |

## 一、结论速览

| 并发 | 成功 | 失败 | 错误率 | QPS | P50 | P95 | P99 | Max |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 35,548 | 0 | 0.00% | **593.3** | 16.3 ms | 20.5 ms | 31.1 ms | 202.2 ms |
| 50 | 82,969 | 0 | 0.00% | **1,401.2** | 33.6 ms | 50.6 ms | 69.9 ms | 333.2 ms |
| 100 | 84,361 | 0 | 0.00% | **1,454.5** | 66.6 ms | 103.9 ms | 145.3 ms | 473.4 ms |

三档共 **202,878 次请求，0 失败**。60 秒内单接口最高跑到 **1,454 QPS**，P99 始终低于 150 ms。

**缓存（压测期间增量）**：命中 **202,848**，未命中 **30**，异常 0，**命中率 99.99%**。

## 二、怎么读这组数字

### 2.1 QPS 在 50 并发后饱和

10 → 50 并发时 QPS 涨了 2.4 倍（593 → 1,401），但 50 → 100 只涨了 3.8%（1,401 → 1,454），
而 P50 从 33.6 ms 翻倍到 66.6 ms、P99 从 69.9 ms 涨到 145.3 ms。

**这是典型的饱和点**：并发翻倍、吞吐不变、延迟翻倍，说明瓶颈已经不在并发度上，
继续加并发只会让每个请求排队更久。瓶颈位置可定位为「本机单实例 + 压测脚本自身也在同一台机器上抢 CPU」——
脚本用 PowerShell runspace 跑 100 个并发循环，本身就要占掉可观 CPU 与内存带宽。
真实部署在独立压测机时应能把拐点推后，但**本报告不做这个外推**，因为没有数据支撑。

### 2.2 延迟增长是线性的，没有长尾恶化

三档的 P99 / P50 比值分别是 1.91、2.08、2.18——基本恒定，说明排队是均匀的，
没有出现「少数请求被拖到几秒」的尾部恶化。Max 473 ms 出现在 100 并发档，是 P99 的 3.3 倍，
属于可接受的长尾（60 秒内 8.4 万次请求里的最坏值）。

### 2.3 缓存命中率 99.99% 证明 Cache-Aside 生效

压测期间 202,878 次请求只回源了 **30 次**，其余全部命中 Redis。
`RedisQuestionListCache` 用的是「代际号 + TTL 抖动」策略：

- 缓存键 `qa:list:<generation>:<all|courseId>:<page>:<size>`
- TTL 取 `60 + random(0, 15)` 秒，避免同一批键同时过期造成缓存雪崩
- 写操作（发问题/删除/投票）在事务提交后 bump 代际号，整代键自然失效，不用逐个删

30 次未命中的来源：每档压测开始时代际号可能刚被前面的写操作 bump 过，
加上 TTL 到期后的首次回源。命中率 = 202,848 / 202,878 = **99.985%**。

**这组数据直接回答卡面验收第 6 条「至少一组数据能证明缓存生效」**：
未命中 30 次、命中 202,848 次，回源率 0.015%。

### 2.4 指标可在生产环境观测

`RedisQuestionListCache` 新增了 `co_qa_list_cache_total{result="hit|miss|error"}` 计数器，
在 `/actuator/prometheus` 可直接抓取：

```
co_qa_list_cache_total{application="campus-overflow",result="hit"}  202848.0
co_qa_list_cache_total{application="campus-overflow",result="miss"} 30.0
co_qa_list_cache_total{application="campus-overflow",result="error"} 0.0
```

> 实现时踩过一个坑：三个 Counter 各写了不同的 `description`，而 Micrometer 同名指标的
> HELP 只有一条，结果 hit/miss 也显示成「读写异常次数」。已改为三处共用同一句描述。

## 三、压测脚本的设计取舍

| 决策 | 选择 | 理由 |
| --- | --- | --- |
| 并发模型 | PowerShell `runspace` 池 | 不引 JMeter/k6 等外部工具，仓库里一条命令就能跑；卡面也只要求「脚本」 |
| 会话 | **每个 worker 独立登录** | 共享一个会话会让服务端在 session 上串行化，压出来的是锁竞争而不是接口性能 |
| 预热 | 每档前先跑 2 秒 | 避免 JIT 编译、连接池建立、缓存冷启动混进正式数据 |
| 百分位算法 | 最近秩法（nearest-rank） | 小样本下比线性插值更贴近用户实际遇到的慢请求；不虚构中间值 |
| 指标采集 | 压测前后各读一次 `/actuator/prometheus` 求增量 | 绝对值含历史数据，增量才对应本次压测 |
| 错误采样 | 只记前 5 条错误文本 | 避免 8 万次失败时把内存吃光 |

## 四、局限（必须说明，否则数字会被误读）

1. **单机同压**：压测脚本、后端、MySQL、Redis 全在一台开发机上，互相抢 CPU。
   数字代表「开发机上的相对表现」，不代表生产容量。
2. **缓存热态**：60 秒内同一页反复请求，命中率必然高。这测的是「缓存生效后的吞吐」，
   不是「冷启动时的回源压力」。
3. **单接口**：只压了列表读接口，没有混合读写。写路径的性能特征完全不同（涉及事务、代际号 bump）。
4. **无慢查询注入**：MySQL 只有 4 条演示数据，索引扫描成本可忽略。
   真实数据量下的表现需要在有数据的环境中重测。
5. **未测长连接**：SSE 连接对线程池的占用是另一类压力，本报告不覆盖。

## 五、复现方式

```powershell
# 1. 起依赖与后端
docker compose -f deploy/docker-compose.yml up -d mysql redis
mvn -B -f backend/pom.xml -pl co-bootstrap -am -DskipTests package
java -jar backend/co-bootstrap/target/campus-overflow.jar   # 需要 dev,demo profile

# 2. 跑压测（默认 10/50/100 各 60 秒）
powershell -NoProfile -ExecutionPolicy Bypass -File http/load-test.ps1

# 3. 冒烟（8 秒单档，改代码时用）
powershell -NoProfile -ExecutionPolicy Bypass -File http/load-test.ps1 -DurationSeconds 8 -Levels 10
```

结果写入 `http/load-test-result.json`，报告里的数字全部来自该文件。

> **注意**：`http/load-test.ps1` 必须保存为 **UTF-8 with BOM**。
> Windows PowerShell 5.1 读无 BOM 的脚本会按 ANSI(GBK) 解码，中文注释被拆坏后会报
> 一连串假语法错误（`Unexpected token 'catch'`、`Missing closing ')'`）。
> 仓库现有的 `http/auth-smoke.ps1`、`http/docker-check.ps1` 都是这个约定。
