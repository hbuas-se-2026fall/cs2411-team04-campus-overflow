# T4-ENV Docker 环境统一（`#76`）

本目录存放 `#76`（T4-ENV Docker 环境统一）的取证截图。

| 文件 | 内容 |
| --- | --- |
| [`01-docker-version.png`](01-docker-version.png) | `docker --version` 与 Docker 引擎运行状态 |
| [`02-hello-world.png`](02-hello-world.png) | `docker run --rm hello-world` 成功 |
| [`03-compose-ps.png`](03-compose-ps.png) | `docker compose ps` 三个容器 healthy |

三张图在 [Docker 环境基线报告](../../reports/docker-baseline.md) 的「一、环境版本 → 截图证据」一节被引用，那里有完整的版本基线、143 个测试的容器内执行结果、15 项扩展检测逐项结论。

原先这三张图放在 `docs/reports/screenshots/`，与团队里其他成员（`Bugmageddon`、`kl1h`、`Tourbillion-ANG`）把证据图随交付记录同目录存放的做法不一致，已迁到本目录。
