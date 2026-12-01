# #77 交付记录：Docker 环境 + 中文全文检索地基验证

> 采集时间：2026-11-30  
> 环境：Windows 11 + WSL 3.0.5.0 + Docker Desktop 4.100.1 / Engine 29.9.3  
> 容器：MySQL 8.0.39 + Redis 7-alpine（仅启动 `mysql`、`redis`）  
> 范围：运行时验收与证据采集，未修改任何 `.java`

## 一、验收结果

| 验收项 | 实际结果 | 证据 |
| --- | --- | --- |
| Docker 引擎 | `docker run --rm hello-world` 输出 `Hello from Docker!` | `01-hello-world.png` |
| Compose 容器 | `co-mysql` / `co-redis` 均为 `healthy`，端口分别为 3306 / 6379 | `02-docker-compose-ps.png` |
| ngram 参数 | `ngram_token_size=2`，`innodb_ft_enable_stopword=OFF`（卡面写 `stopword=0`，同义） | `03-ngram-settings.png` |
| 全文索引 | `dis_search_doc` 的 `ft_doc` 覆盖 `title`、`body_text`，类型为 `FULLTEXT` | `04-fulltext-index.png` |
| 中文检索与清理 | 双字命中、单字零行、不存在关键词零行、测试数据已清理，relevance 为正数 | `05-verification-output.txt` |

## 二、中文全文检索实际输出

从干净的 Compose 数据卷启动，表不存在时执行仓库中的 `V202609010400__discovery_init.sql`。以下输出完整保存在 `05-verification-output.txt`。

```text
===== 5.1 Insert Chinese test row =====
inserted_rows
1

===== 5.2 Search two-character keyword: 跳表 =====
question_id  title
999999       跳表数据结构怎么实现

===== 5.3 Search single character: 表 =====
（零行，无结果集数据）

===== 5.4 Search missing keyword: 量子计算 =====
（零行，无结果集数据）

===== 5.5 Delete test row =====
deleted_rows
1

===== 6. Relevance ordering =====
question_id  relevance
999999       0.1812381148338318

deleted_rows
1
```

relevance 阶段额外插入一条不包含“跳表”的文档 `question_id=999998`，避免单文档场景中 IDF 为 0；该行在 relevance 查询后立即删除，目标行 `999999` 随后删除。

## 三、任务卡示例与真实表结构的差异

任务卡 INSERT 示例使用 `tags` / `updated_at`，但仓库迁移中 `dis_search_doc` 的真实字段是 `tag_count` / `last_activity_at`。本次仅将测试数据的插入列调整为真实字段，检索语义与验收目标不变；未修改迁移、Compose 配置或 Java 代码。

## 四、复现命令

```powershell
docker compose -f deploy/docker-compose.yml up -d mysql redis
docker compose -f deploy/docker-compose.yml ps
docker run --rm hello-world
```

数据库验收使用 Compose 为 `co-mysql` 配置的 `campus` 账号；密码从容器环境变量 `MYSQL_PASSWORD` 读取，未写入截图或证据文件。截图中密码显示为 `<MYSQL_PASSWORD>` 占位符，仅用于脱敏展示。

## 五、验收完成后必须重置数据卷

**本次验收已执行 `docker compose -f deploy/docker-compose.yml down -v`，命名卷已清空。**

必须执行这一步的原因：验收时手工跑了 `V202609010400__discovery_init.sql` 建表，但这个命名卷里没有 `flyway_schema_history` 记录；下次用后端正常启动时 Flyway 会因 `dis_search_doc 已存在` 报校验失败，后端起不来。重置后，后端首次启动 Flyway 会正常跑迁移、建表、写 schema history，没有冲突。

```powershell
# 验收完成后立刻执行：重置命名卷和网络
docker compose -f deploy/docker-compose.yml down -v
```

> 如果你要在同一台机器上做完整后端演示，必须在演示前用后端正常启动一次，让 Flyway 补全 schema history；不要用验收脚本的手工建表代替。
