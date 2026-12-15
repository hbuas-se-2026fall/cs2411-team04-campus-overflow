# 王子昂（Tourbillion-ANG）的进度

最后更新：2026-12-15
当前任务：T5-21 演示种子数据补到 20 个问题（#154）
状态：待评审（PR #156）
卡在哪：无
下一步：等 Bugmageddon review / merge；PR #155（Release v1.1.0）等 #154 合入 develop 后再由三人 review
已完成：W-01（PR #20）、W-02（PR #22）、T2-07 四篇 ADR（PR #41）、T3-08 声誉演示脚本 + ADR-010（PR #57）、T3-07 错误码对照表（PR #58）、T4-FIX 容器部署链路（PR #82）、T4-ENV 环境与截图素材（PR #86）、T4-15 README/用户手册/demo（PR #87）、T4-14 DDD 文档三份（PR #96，11-30 合并）、T4-16 ADR-011 + 错误码表维护（PR #98，12-05 合并）、T4-13 Scrum 记录五份（PR #100，12-06 合并）、T5-01 课程页浏览与加入（#110，PR #125，12-10 合并）、T5-02 编辑问题/回答（#111，PR #128，12-11 合并）、T5-04 通知单条标记已读（#113，PR #133，12-12 合并）、T5-03 删除回答（#112，PR #135，12-12 合并）、T5-05 悬赏筛选（#114，PR #134，12-12 合并）、T5-09 删除评论（#118，PR #136，12-12 合并）、T5-10 删除通知（#119，PR #137，12-12 合并）、T5-12 视觉体系升级（#121，PR #139/#140/#141/#143/#144，12-14 合并）、T5-16 D3 敏捷过程证据包（#145，PR #151，12-15 合并）
备注：#154 演示种子数据已在 feat/demo-seed-20 实现并完成 Docker 清库验证；当前 PR #156，待评审

## 2026-12-15 · #154 演示种子数据补到 20 个问题

- 代码改动仅 `DemoDataSeeder.java`；同时更新 `docs/demo.md`、`docs/demo-声誉.md` 的演示口径：
  - 新增第二门课程 `CS2002 操作系统`
  - 问题 3 → 20 个（新增 17 个），标签覆盖 ≥5 种、课程 2 门
  - 每个问题至少 1 个回答；4 个问题有已采纳答案
  - 4 个悬赏：q2 50 分 / q4 30 分已结算（AWARDED）；q9 / q16 各 30 分保留 OPEN
  - 修复 PO 指出的悬赏筛选问题：`bounty_open=TRUE` 为 q9/q16，`仅看悬赏` API 返回 2 条
  - 触发回答、采纳、悬赏、评论 @ 等通知事件；回答者只用小明/小刚/王老师/李助教
  - 未改账号；未新增小红的被投票/被采纳；小红声誉保持 35；投票总数保持 3
- 验证：
  - `mvn -B -f backend/pom.xml test -pl co-bootstrap -am "-Djacoco.skip=true"` → BUILD SUCCESS
  - `docker compose -f deploy/docker-compose.yml down -v` 后重新 `up -d --build`，日志显示“2 门课程、20 个问题、6 个账号”
  - 首页 API `items=20 total=20`；数据库课程 2、已采纳 4、悬赏 4（2 AWARDED + 2 OPEN）、每题回答 1–2
  - `仅看悬赏` API `total=2`；搜索索引 `dis_search_doc.bounty_open=1` 为 q9/q16
  - 教师可用积分 860 / 冻结积分 60；`docs/demo.md` 已按此更新
  - 通知：小明 16 未读、小红 7 未读、小刚 13 未读（均 ≥3）

## 2026-12-14 · #145 D3 敏捷过程证据包

- 新增 `docs/defense/D3-agile/product-backlog.md`：65 个既有 Issue + 5 张新增答辩卡，9 列完整。
- 新增 `docs/defense/D3-agile/burndown/sprint-0.svg` ~ `sprint-4.svg`：数据直接读取现有 Sprint 燃尽表。
- `docs/scrum/sprint-0.md` ~ `sprint-4.md`：补表 7/8/9/10；表 9/表 10 无书面记录处如实标注，不编日期。
- 新增 `docs/defense/D3-agile/D3-敏捷过程证据包.docx`：Word 交付版（表 5/5B + 5 张燃尽图 + 表 7–10，29 页）。
- 未修改 `sprint-5.md`（#123 负责）；未改代码/CI/SQL。
