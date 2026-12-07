# T4-10 一键部署验证 · 记录

> 对应 `#69` 验收标准第 2 条：`docker compose up -d --build` 后四个容器全部就绪，有截图为证。
> 验证时间 **2026-12-07 12:40**，代码基线 `develop@e2bc981`（Merge PR #104），环境 Ubuntu 24.04 虚拟机 + Docker Desktop 4.100.1 / Engine 29.9.3。

## 验收口径（请 PO 确认）

`#69` 卡面原文是「四容器 healthy 截图」。实际截图里是 **3 个 `(healthy)` + `co-web` 为 `Up`**，原因是 `deploy/docker-compose.yml:64-71` 的 `web` 服务**根本没有定义 `healthcheck`**——没有探针，Docker 就不会给它 `(healthy)` 这个状态，任何写法都做不到。

「就绪」这一点由 `depends_on: backend: { condition: service_healthy }` 保证：后端不 healthy，web 不会启动。也就是说 `co-web` 显示 `Up` 时，后端必然已经 healthy。

**本记录按「3 healthy + web Up」验收。** 如果坚持字面意义的「四个都 healthy」，需要先给 `web` 加 healthcheck（如 `wget -qO- http://localhost/`）再重新截图——那是代码改动，不在 `#69` 范围内，建议另开小卡。

## 结论

**一条命令起全栈，端到端可用。** `deploy/docker-compose.yml` 里的四个服务全部进入预期状态，无需任何手工干预：

| 服务 | 容器 | 状态 | 端口 |
| --- | --- | --- | --- |
| mysql | `co-mysql` | **Up (healthy)** | 3306 |
| redis | `co-redis` | **Up (healthy)** | 6379 |
| backend | `co-backend` | **Up (healthy)** | 8080 |
| web | `co-web` | **Up** | 80 |

`co-web` 在 `deploy/docker-compose.yml:64-71` 里**没有定义 healthcheck**，所以它永远显示 `Up` 而不是 `(healthy)`——这是配置如此，不是异常。它的就绪条件由 `depends_on: backend: { condition: service_healthy }` 保证：后端不 healthy，web 不会启动。

## 截图

### 1. 容器状态

![四个容器就绪](01-deploy.png)

`co-backend`、`co-mysql`、`co-redis` 三个 `(healthy)`，`co-web` `Up 13 minutes`。后端 healthcheck 打的是 `/actuator/health/readiness`（`deploy/docker-compose.yml:57-60`），镜像里已 `apk add --no-cache wget`（`deploy/backend.Dockerfile`），且 `SecurityConfig.java:74` 把 `/actuator/health/**` 放进了 `permitAll`，所以探针不会被 401 挡住。

### 2. 健康检查与接口连通

![健康检查](02-health.png)

四条命令全部符合预期：

| 命令 | 输出 | 验证了什么 |
| --- | --- | --- |
| `curl localhost:8080/actuator/health/readiness` | `{"status":"UP"}` | 后端进程与依赖（MySQL/Redis）都就绪 |
| `curl localhost/actuator/health` | `{"status":"UP","groups":["liveness","readiness"]}` | **nginx → backend 反代链路通**（`deploy/nginx.conf:69-71` 的精确匹配段） |
| `curl -o /dev/null -w "%{http_code}" localhost/` | `200` | 前端静态资源可访问 |
| `curl localhost/api/v1/courses` | `[{"id":1,"code":"CS2001",...}]` | **Flyway 建表 + `demo` profile 演示数据注入都成功** |

`/api/v1/courses` 返回 `CS2001 数据结构 2026-秋 王老师`，与 `DemoDataSeeder` 的种子数据一致。这一条同时证明了三件事：数据库连得上、迁移脚本跑完了、`SPRING_PROFILES=prod,demo`（`deploy/docker-compose.yml:46`）生效了。

### 3. 首页

![首页](03-home.png)

三条演示问题全部渲染，标签云、分页（共 3 条）、搜索框（占位符「支持中文全文检索」）都在。未登录状态右上角是「登录/注册」。

### 4. 登录后

![登录后](04-logged-in.png)

用 `2023001` / `Campus2026` 登录后：

- 右上角从「登录/注册」变成 `小明 STUDENT` + 「退出」
- 导航栏多出「通知」「我的」两项（这两个入口只对已登录用户渲染）
- 出现「我要提问」按钮

登录态、角色渲染、会话 Cookie（Redis Session）三项一起验证通过。

## 复现步骤

```bash
cd ~/cs2411-team04-campus-overflow
git switch develop && git pull          # 基线 e2bc981

# 1. 确认端口空闲（3306 / 6379 / 80 / 8080）
ss -tlnp | grep -E ':(3306|6379|80|8080)\b' || echo "端口都空着"

# 2. 构建并启动（首次 7–10 分钟，要拉镜像 + 编译后端前端）
docker compose -f deploy/docker-compose.yml up -d --build

# 3. 等到三个 healthy（后端约 40–90 秒）
watch -n 3 'docker compose -f deploy/docker-compose.yml ps'

# 4. 验证
curl -s http://localhost:8080/actuator/health/readiness
curl -s http://localhost/actuator/health
curl -o /dev/null -w "%{http_code}\n" http://localhost/
curl -s http://localhost/api/v1/courses
```

**首次构建耗时实测 22 分 40 秒**（`[backend build 5/5] RUN mvn -B -DskipTests clean package` 单步 1360.5s），主要花在容器内从 Maven Central 拉依赖，实测速度低至 11–37 kB/s。**第二次启动不需要 `--build`**，`docker compose up -d` 3 秒内起完。

> 答辩现场如果要在别的机器上重建，这 22 分钟是真实风险。缓解方案：在有网的机器上 `docker save` 出镜像 tar 包随 U 盘携带，现场 `docker load` 即可，见 `docs/tech-debt.md`。

## 已知限制

| 现象 | 说明 |
| --- | --- |
| `co-web` 显示 `Up` 而非 `(healthy)` | compose 里没给它定义 healthcheck，正常 |
| 经 nginx 访问 `/actuator/health/readiness` 返回 HTML | `deploy/nginx.conf:69` 只精确匹配 `/actuator/health`，`/readiness` 会落到 SPA 的 `location /` 回退。直连 `:8080` 取探针 |
| 首页空列表 | 数据卷里有旧数据导致 `DemoDataSeeder` 提前返回（它按「系统管理员是否存在」判断）。`docker compose ... down -v` 清卷重来 |
| 首次构建极慢 | 容器内直连 Maven Central 慢。可在 `deploy/backend.Dockerfile` 里加阿里云镜像的 `settings.xml` 提速 |

## 收尾

```bash
# 停容器，保留数据卷（录演示视频还要用）
docker compose -f deploy/docker-compose.yml down
```

**不要加 `-v`**——那会删掉数据卷，演示数据得重新播种。
