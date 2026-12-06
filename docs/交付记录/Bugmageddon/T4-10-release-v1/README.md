# T4-10 一键部署验证 · 操作清单

> 目标：`#69` 验收标准第 2 条——`docker compose up -d --build` 四个容器全部 healthy，有截图。
> 你只需要照下面敲命令、截图、把图放进 `docs/交付记录/Bugmageddon/T4-10-release-v1/`。

## 0. 先确认分支

容器构建用的是**当前工作区的代码**。`develop` 上已经有全部功能（PR #104 已合并），所以用 `develop` 就行：

```bash
cd ~/cs2411-team04-campus-overflow
git switch develop
git pull
git log --oneline -1        # 记下这个 sha，写进截图说明里
```

## 1. 停掉本机占端口的服务

`deploy/docker-compose.yml` 里 MySQL 映射 `3306`、Redis 映射 `6379`。虚拟机里如果装过这两个，先停：

```bash
sudo systemctl stop mysql redis-server 2>/dev/null
sudo ss -tlnp | grep -E ':(3306|6379|80|8080)\b' || echo "端口都空着，可以继续"
```

> 如果 `:80` 被 nginx 占了也要停：`sudo systemctl stop nginx`。

## 2. 构建并启动

```bash
cd ~/cs2411-team04-campus-overflow
docker compose -f deploy/docker-compose.yml up -d --build
```

**首次构建约 7–10 分钟**（要拉 MySQL 8.0.39、Redis 7-alpine 两个镜像，再编译后端 + 前端）。中途不要 Ctrl+C。

## 3. 等就绪并截图（这是要交的图）

```bash
# 反复执行，直到四个都是 Up (healthy)；后端约 40 秒
watch -n 3 'docker compose -f deploy/docker-compose.yml ps'
```

看到这样再截图：

```
NAME          STATUS
co-mysql      Up (healthy)
co-redis      Up (healthy)
co-backend    Up (healthy)
co-web        Up
```

**截图 1**：把这个终端画面截下来 → 存为 `01-deploy.png`

> `co-web` 没有 healthcheck，显示 `Up` 就是正常，不用等 healthy。

## 4. 健康检查

```bash
curl -s http://localhost:8080/actuator/health/readiness
# 期望：{"status":"UP"}

curl -s -o /dev/null -w "%{http_code}\n" http://localhost/
# 期望：200
```

**截图 2**：两条命令和输出一起截 → 存为 `02-health.png`

## 5. 打开首页验证

浏览器访问 `http://localhost`，应该看到首页的问题列表（演示数据已由 `demo` profile 写入）。

**截图 3**：首页画面 → 存为 `03-home.png`

如果首页是空的，说明演示数据没写入，执行：

```bash
docker compose -f deploy/docker-compose.yml down -v
docker compose -f deploy/docker-compose.yml up -d
```

## 6. 登录验证（可选但建议）

用 `2023001` / `Campus2026` 登录，能看到「提问」按钮变成可用状态即可。

**截图 4**（可选）：登录后的首页 → 存为 `04-logged-in.png`

## 7. 把截图放进仓库

```bash
cd ~/cs2411-team04-campus-overflow
cp ~/图片/01-deploy.png docs/交付记录/Bugmageddon/T4-10-release-v1/
cp ~/图片/02-health.png docs/交付记录/Bugmageddon/T4-10-release-v1/
cp ~/图片/03-home.png   docs/交付记录/Bugmageddon/T4-10-release-v1/
git add docs/交付记录/Bugmageddon/T4-10-release-v1/
git status --short
```

> 虚拟机里截图默认存到 `~/图片/` 或 `~/Pictures/`，用 `ls ~/图片` 确认一下。

**先别提交**，把文件放好告诉我，我核对完再一起开 PR。

## 8. 出问题怎么办

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `port is already allocated` | 3306/6379/80/8080 被占 | 回第 1 步停服务 |
| `co-backend` 一直 `unhealthy` 或 `Restarting` | 后端起不来 | `docker compose -f deploy/docker-compose.yml logs backend --tail 100` 看报错，发我 |
| `co-mysql` 起不来 | 数据卷里是旧版本的数据 | `docker compose -f deploy/docker-compose.yml down -v` 后重来 |
| 前端 502 | 后端还没 healthy，web 抢先起了 | 等 1 分钟，或 `docker compose -f deploy/docker-compose.yml restart web` |
| 构建卡在 `npm ci` 很久 | 首次拉依赖慢 | 正常，等 |

## 9. 收尾

截图交给我之后，`docker compose ... down` 可以停掉（**不要加 `-v`**，保留数据卷，之后录演示视频还要用）。
