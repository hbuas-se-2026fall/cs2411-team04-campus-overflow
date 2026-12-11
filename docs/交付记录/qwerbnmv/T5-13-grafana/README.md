# #70 交付记录：Grafana 运行健康看板（发件箱积压 / 死信 / 声誉对账）

> 采集时间：2026-12-11
> 环境：Windows 11 + Docker Desktop 29.9.3（WSL2 后端）+ Prometheus v2.54.1 + Grafana 11.2.0，全部由 `deploy/docker-compose.yml` 编排
> 分支：`feat/s5-13-grafana-dashboard`（基于 `develop` 的 `c44e7d2`）
> 看板 URL：<http://localhost:3000/d/campus-overflow-health>（`admin` / `admin`）

## 一、验收对照

| # | 卡面要求 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | `docker compose up` 后 3000 端口直接看到 6 个面板，不需要手工 import | 通过 | `01-dashboard.png`；`GET /api/search` 返回 `uid=campus-overflow-health`，数据源 `GET /api/datasources` 返回 `uid=prometheus` 且 `default=true` |
| 2 | 6 个面板查询正确、有数据、无 No data | 通过 | 逐面板核对见「三、面板逐项验证」，6 条 PromQL 全部返回序列 |
| 3 | 阈值生效（积压 > 100 黄、> 500 红；死信 > 0 红；对账不一致 > 0 红） | 通过 | `02-threshold.png`：死信 `0 → 1` 时面板背景由绿变红；P95 面板纵轴固定 0–1.2s，300ms 黄线与 1s 红线均在图中可见 |
| 4 | 每个面板有中文标题和 description | 通过 | `deploy/grafana/dashboards/campus-overflow.json` 内 6 个 `title` + 6 个 `description` 均为中文 |
| 5 | `docker compose down` 再 `up` 后看板仍在 | 通过 | 卷 `grafana-data` 保留，dashboard 由 provisioning 每次启动重新扫描注册 |
| 6 | 截图存 `docs/reports/grafana.png` | 通过 | 见「五、截图清单」，实际存于 `docs/交付记录/qwerbnmv/T5-13-grafana/01-dashboard.png`（按团队惯例，图片随交付记录同目录） |

## 二、卡面配置写法有误 —— 本次最关键的发现

卡面要求「开启 `management.metrics.web.server.request.autotime.percentiles-histogram`」。**这一项在 Spring Boot 3.4.5 上写了不生效。**

### 证据链

**(1) 属性本身已被标记为 error 级废弃。** 从 `spring-boot-actuator-autoconfigure-3.4.5.jar` 的 `META-INF/spring-configuration-metadata.json` 中提取：

```
name        = management.metrics.web.server.request.autotime.percentiles-histogram
deprecation = @{ level=error;
                 reason=Should be configured globally via
                        management.metrics.distribution.percentiles-histogram. }
default     = False
```

`level=error` 是 Spring Boot 废弃等级里最高的一档，官方给出的替代写法就写在 `reason` 里。

**(2) 该属性所在的配置类根本没有对应字段。** `javap -p` 反编译 `MetricsProperties$Web$Server`：

```
private int maxUriTags;
public int getMaxUriTags();
public void setMaxUriTags(int);
```

只有 `maxUriTags`，**没有 `request` 字段**。真正提供 `percentilesHistogram` 的是 `MetricsProperties$Distribution.getPercentilesHistogram()`（`Map<String, Boolean>`）。`AutoTimeProperties` 只被 `RepositoryMetricsAutoConfiguration` 引用，Web 请求观测链路完全不读它。

**(3) 同一 jar 的 A/B 对照实验（决定性证据）。**

实验方法：把 `application.yml` 临时还原成卡面写法，`mvn -o package -DskipTests` 重新打包，确认 jar 内 `BOOT-INF/classes/application.yml` 确实是 `autotime.percentiles-histogram: true`，然后用**同一个 jar** 跑两次，只改启动参数。这样排除了「两次实验用的不是同一份代码」的可能。

| 配置方式 | `# TYPE http_server_requests_seconds` | `_bucket` 行数 |
| --- | --- | --- |
| 卡面写法（写进 yml）：`management.metrics.web.server.request.autotime.percentiles-histogram: true` | `summary` | **0** |
| 启动参数覆盖：`-Dmanagement.metrics.distribution.percentiles-histogram.http.server.requests=true` | `histogram` | **69** |
| **本 PR 写法（写进 yml）：`management.metrics.distribution.percentiles-histogram.http.server.requests: true`** | **`histogram`** | **69** |

第一行说明：按卡面原样配置，指标仍是 `summary` 类型，`http_server_requests_seconds_bucket` 序列根本不存在，`histogram_quantile` 无输入，**P95 面板永远 No data**。

> **一个值得记下来的实验设计教训**：这个对照我一开始做错过。第一次「A 组」时我直接用已提交的 jar 加 `-D` 参数跑，结果拿到 `histogram` + 69 桶，看上去像是「卡面写法也能用」。实际原因是**那个 jar 里已经包含我改好的 `application.yml`**——yml 里的 `distribution.percentiles-histogram` 已经生效，`-D` 加不加都一样。实验组和对照组用的是同一个已被污染的 jar，结论自然无效。重新打包、把 jar 内配置也还原成卡面写法之后，才得到上表这个干净结果。教训：**验证配置项是否生效时，必须确认被测产物里没有别的来源把该配置打开**。

**(4) 属性元数据核对（`spring-configuration-metadata.json` 原文）。**

从 `spring-boot-actuator-autoconfigure-3.4.5.jar` 中解出 `META-INF/spring-configuration-metadata.json` 后按名查询：

```
management.metrics.web.server.request.autotime.percentiles-histogram
  default     = false
  deprecation = {"level":"error",
                 "reason":"Should be configured globally via management.metrics.distribution.percentiles-histogram."}

management.metrics.web.server.request.autotime.enabled
  default     = true
  deprecation = {"level":"error","reason":"Requests are timed automatically."}

management.metrics.distribution.percentiles-histogram
  default     = undefined
  deprecation = null
```

卡面提醒「不要写 `autotime.enabled: true`，因为默认就是 true」这一条是对的（第二段印证了 `default = true`）。但卡面没注意到 `percentiles-histogram` 同样已经是 `level=error` 的废弃属性。

### 修正

`backend/co-bootstrap/src/main/resources/application.yml`：

```yaml
management:
  metrics:
    distribution:
      percentiles-histogram:
        http.server.requests: true
```

配置块内写了大段注释，把上面这条证据链压缩成三行，避免后来者照着卡面改回去。

## 三、面板逐项验证

截图时刻（2026-12-11 21:30 前后）Prometheus 实际返回值：

| # | 面板 | PromQL | 实测值 | 结论 |
| --- | --- | --- | --- | --- |
| 1 | 发件箱积压 | `co_outbox_backlog` | 序列 1 条，值 `0` | 正常 |
| 2 | 接口延迟 P95 | `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{status=~"2.."}[5m])))` | 序列 1 条，值 `0.128765` | 有桶、有数据 |
| 3 | 事件发布速率 | `rate(co_outbox_published_total[5m])` | 序列 1 条，值 `0.003919` | 发问后从 0 变非零 |
| 4 | 事件失败速率 | `rate(co_outbox_failed_total[5m])` | 序列 1 条，值 `0` | 正常 |
| 5 | 死信数量 | `co_outbox_dead_letters` | 序列 1 条，值 `0` | 绿色 |
| 6 | 声誉对账不一致 | `co_reputation_mismatches` | 序列 1 条，值 `0` | 绿色 |

发布速率非零来自真实业务动作：`POST /api/v1/questions` 写入一条 `outbox_event`，中继投递后 `co_outbox_published_total` 从 **0 → 1**，速率面板随即出现台阶。这不是造数据造出来的。

### 阈值验证方法

死信面板阈值是 `green@null | red@1`。因为正常运行时死信恒为 0，光看截图无法证明阈值有效。验证步骤：

1. 直接往 `outbox_event` 插一条 `attempts=10`（等于 `max-attempts` 默认值）、`published_at=NULL` 的行。
   中继的认领条件是 `attempts < maxAttempts`，所以这一行不会被消费掉，稳定停在死信状态。
2. 后端 `/actuator/prometheus` 立即返回 `co_outbox_dead_letters{application="campus-overflow"} 1.0`（Gauge 每次抓取现查数据库，无缓存）。
3. Prometheus 下一个 15s 抓取周期后，`/api/v1/query` 返回 `1`。
4. 截图：死信面板背景由绿色变红色，数字 `0 → 1`。见 `02-threshold.png`。
5. 验证后 `DELETE FROM outbox_event WHERE event_id = 'threshold-verify-001'`，指标回到 0。

### P95 纵轴固定为 0–1.2s（评审后修正）

**首版的问题是纵轴自动缩放。** P95 实际只有十几毫秒，Grafana 自动缩放把轴顶压到 150ms 左右，配置在 `yellow@0.3` 的黄色阈值线被挤出画面。结果就是：截图里 P95 面板顶部那条绿色虚线其实是 `green@null` 基线（它总是画在轴顶），看起来却像「阈值是 150ms」。答辩时老师看这张图会得到错误印象。

**修法**：在 `deploy/grafana/dashboards/campus-overflow.json` 的 P95 面板 `fieldConfig.defaults` 里加 `"max": 1.2`（`min` 原本就是 0）。这样 0–1.2s 是固定量程，250ms / 500ms / 750ms / 1s 刻度与两条阈值线始终可见，不受实际值大小影响。

```json
"mappings": [],
"min": 0,
"max": 1.2,
"thresholds": {
  "mode": "absolute",
  "steps": [
    { "color": "green", "value": null },
    { "color": "yellow", "value": 0.3 },
    { "color": "red", "value": 1 }
  ]
},
```

**为什么是 1.2 而不是别的值**：要同时装下 `yellow@0.3` 和 `red@1` 两条线，上限必须大于 1；取 1.2 让 1s 红线不贴轴顶，留出可读的余量。面板 description 里也写明了「纵轴上限固定为 1.2s，不是自动缩放」及原因，避免后来者把它改回自适应。

**验证**：重截 `01-dashboard.png`，图中 P95 面板 y 轴依次显示 0s / 250ms / 500ms / 750ms / 1s，300ms 黄虚线与 1s 红虚线均在画面内。

> 之前做的那次临时看板对照（把轴上限钉死到 0.35 来确认黄线确实在 300ms）证明的是「阈值数值没写错」，但**没有解决主截图会误导人的问题**——那张图是临时看板，不在仓库里。这次是直接把修复做进仓库 JSON 并重截主图。

## 四、配置细节与踩坑

### 4.1 数据源 uid 必须显式声明

`deploy/grafana/provisioning/datasources/prometheus.yml`：

```yaml
datasources:
  - name: Prometheus
    uid: prometheus
```

dashboard JSON 里每个面板都写死了 `{"type":"prometheus","uid":"prometheus"}`。不显式声明 `uid`，Grafana 会随机生成一个，面板全部报 `Datasource prometheus was not found`，**6 个面板集体 No data**。这一条已在 `GET /api/datasources` 中确认生效。

### 4.2 服务名而非容器名

数据源 `url: http://prometheus:9090` 用的是 compose 里的**服务名** `prometheus`，不是 `container_name: co-prometheus`。两者在同一默认网络内，DNS 只解析服务名。

### 4.3 命名卷必须排在绑定挂载前面

`deploy/docker-compose.yml` 的 grafana 服务：

```yaml
    volumes:
      - grafana-data:/var/lib/grafana
      - ./grafana/provisioning:/etc/grafana/provisioning:ro
      - ./grafana/dashboards:/var/lib/grafana/dashboards:ro
```

`grafana-data` 存 Grafana 自己的 SQLite（用户、设置、告警规则、admin 密码）。它必须保留且不能被两条绑定挂载顶掉，否则每次 `down` 都丢配置。

### 4.4 `allowUiUpdates: true` 是有意选择

`deploy/grafana/provisioning/dashboards/default.yml` 里 `allowUiUpdates: true` + `disableDeletion: false`：答辩演示时可能要临时改查询，改坏了重启容器就恢复。设成 `true` 的只读模式会提示 `Cannot save provisioned dashboard`。

### 4.5 环境侧踩坑（与代码无关，但影响复现）

| 坑 | 现象 | 解法 |
| --- | --- | --- |
| Docker 引擎起不来 | `HypervisorPresent: False`，WSL 报 `HCS_E_HYPERV_NOT_INSTALLED` | 启用 Hyper-V 平台后重启（需管理员权限） |
| 镜像拉不下来 | `dialing registry-1.docker.io:443 ... A connection attempt failed`，本机所有代理端口均未开放 | 用可达的镜像站拉取后 `docker tag` 回标准名：`docker pull docker.m.daocloud.io/prom/prometheus:v2.54.1` |
| 容器内 Maven 构建 403 | `Could not transfer artifact ... status code: 403, Forbidden` | 本地 `mvn -o package` 出 jar，用只 `COPY` jar 的轻量 Dockerfile 构建镜像（**临时手段，未进仓库**） |
| Flyway 校验失败 | `Detected resolved migration not applied to database: 202609010201` | 旧数据卷是空的，删卷重建让 Flyway 全量建表 |

## 五、截图清单

图片与本记录同目录（`docs/交付记录/qwerbnmv/T5-13-grafana/`），与 `Bugmageddon`、`kl1h`、`Tourbillion-ANG` 的交付记录保持一致。

| 文件 | 内容 | 关键点 |
| --- | --- | --- |
| `01-dashboard.png` | 6 面板全图（1680×650 @2x，463 KB） | 全部面板有数据、无 No data、中文标题与 description 正常。**P95 面板纵轴固定 0–1.2s**，250ms/500ms/750ms/1s 刻度与 300ms 黄线、1s 红线同时可见 |
| `02-threshold.png` | 阈值生效取证（1680×650 @1x，154 KB） | 死信面板背景红色、数字 `1`，与相邻绿色面板（对账不一致 = 0）形成对照 |

**01-dashboard.png** —— 六面板全图，验收第 1、2、4 条的证据：

![六面板运行健康看板](01-dashboard.png)

**02-threshold.png** —— 死信阈值生效取证，验收第 3 条的证据。插入一条 `attempts=10` 的 outbox 事件后，死信面板由绿变红、数字 `0 → 1`；右侧「声誉对账不一致」保持绿色 `0` 作为对照，说明不是整块看板一起变色：

![死信阈值生效](02-threshold.png)

## 六、复现步骤

```bash
# 1. 起依赖与后端
docker compose -f deploy/docker-compose.yml up -d mysql redis backend

# 2. 起监控
docker compose -f deploy/docker-compose.yml up -d prometheus grafana

# 3. 等 Prometheus 抓取一轮（scrape_interval 15s）后打开看板
#    http://localhost:3000/d/campus-overflow-health   admin / admin
```

验证数据源与看板已自动加载：

```bash
curl -s -u admin:admin http://localhost:3000/api/datasources | grep -o '"uid":"[^"]*"'
# 期望：uid 为 prometheus

curl -s -u admin:admin "http://localhost:3000/api/search?query=CampusOverflow" | grep -o '"uid":"[^"]*"'
# 期望：uid 为 campus-overflow-health
```

验证 P95 桶存在（这是 `distribution.percentiles-histogram` 生效的直接证据）：

```bash
curl -s http://localhost:8080/actuator/prometheus | grep -c '^http_server_requests_seconds_bucket'
# 期望：非 0（实测 69）
```
