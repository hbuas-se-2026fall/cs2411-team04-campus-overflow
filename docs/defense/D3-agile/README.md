# D3 敏捷过程证据包

> 对应《CampusOverflow 团队项目答辩资料模板》第二节 **模板 C / 表 5–表 11**。
> 数据快照：2026-12-14；来源为 GitHub Issues 与仓库内已有 `docs/scrum/sprint-0.md` ~ `sprint-4.md`。

## 交付物

| 文件 | 内容 | 对应模板 |
| --- | --- | --- |
| `product-backlog.md` | 65 个既有 Issue + 5 张新增答辩物料 Issue，共 70 个；9 列完整 | 表 5 |
| `burndown/sprint-0.svg` ~ `sprint-4.svg` | 5 张燃尽图，直接读取现有 Sprint 记录的燃尽表 | 表 11 |
| `D3-敏捷过程证据包.docx` | Word 交付版：表 5 / 5B + 5 张燃尽图 + Sprint 0–4 表 7–10（约 29 页） | 表 5–表 11 |
| `../../scrum/sprint-0.md` ~ `sprint-4.md` §6 | 每份补表 7 基本信息、表 8 计划会、表 9 评审/回顾、表 10 出勤 | 表 7–表 10 |

## 范围与口径

1. **Issue 数**：卡面写 65 个（2026-12-14 14:43 快照）；创建本卡后新增了 `#145`–`#149` 五张答辩物料卡，当前共 **70 个**。
   - 表 5 覆盖 65 个既有 Issue（满足卡面「65 个」）；
   - 表 5B 单列新增的 5 张答辩物料卡；
   - 合计 70 个，当前全部 Issue 可追溯。
2. **Sprint 5**：当前里程碑 21 条记录 = 15 张有效卡 + 重复卡 `#122` + 新增 5 张答辩卡；`#122` 与 `#70` 重复，表 5 保留并标注「重复卡」。
3. **sprint-5.md**：由 `#123` 负责，本卡不新建/不修改，也不画 `sprint-5.svg`。
4. **验收标准**：从 Issue 正文「验收标准」逐条摘录；`#80` 用「验证清单」、`#42` 用「验收」、`#122` 标「同 #70」。多数 Issue 没有严格 Given-When-Then 句式，本表保留原文条目，不自行改写。
5. **故事点**：Issue 正文未登记；按实际工作量事后估算（1/2/3/5/8），不是原始估算记录。
6. **优先级**：产品功能仅 `PB-05` / `PB-12` 为 Must；`#64` / `#65` 为 Could；`#70` / `#122` 为 Should；其余核心交付为 Should；答辩物料按模板必交单列 `Must（答辩必交）`。
7. **燃尽图**：
   - 直接使用 `docs/scrum/sprint-0.md` ~ `sprint-4.md` §5 的「日期 / 当日完成 / 累计 / 剩余」表，**未重新计算**；
   - `sprint-1` 表起点为 4 卡（#4/#5/#10 已提前关闭），原表只记录 11-09、11-10，照实画；
   - `sprint-4` 燃尽表来自 12-02 快照（22 卡）；当前 Sprint 4 里程碑为 21 卡（#70/#71 移出、#101 新增），历史曲线不重算，表 7/8 按当前 21 卡列；
   - `sprint-0` 没有独立里程碑，燃尽单位是 4 个计划项，非 Issue 数。
8. **表 9 / 表 10**：仓库里没有评审会/回顾会/每日站会的日期、时长、签到或发言记录。按要求如实写「线下同步，无书面记录」「未按 Scrum 规范执行」「无书面站会记录」，**不编造日期**。
9. **表 7 时长**：按标题日期含首尾计算；Sprint 4 标题跨 15 个自然日，原 §1 容量按 14 天描述，两处口径并存，表 7 按标题记 15 天。

## 零编造核对

- Issue 编号/标题/状态/里程碑/负责人：`issues.json` 来自 `gh issue list --state all --limit 500`（2026-12-14 实测）；
- PR 编号：来自 `gh pr list --state merged` 与各 Issue 正文；
- 日期：Sprint 起止取自 `docs/scrum/sprint-N.md` 标题；燃尽日期取自原 §5 表；
- 表 9/表 10 的无记录状态：如实标注，没有补造；
- 故事点与优先级中的判断：已在 `product-backlog.md` 文件头与表 8 下注明「事后估算/口径」。

## 复现

```bash
gh issue list --repo hbuas-se-2026fall/cs2411-team04-campus-overflow --state all --limit 500 \
  --json number,title,state,milestone,assignees,labels,body,url

# 原始燃尽数据
grep -n "剩余" docs/scrum/sprint-*.md
```

## 验收对照

1. `product-backlog.md`：9 列、65 个既有 Issue + 5 张新增答辩卡，共 70 个；
2. `burndown/`：5 张 SVG（sprint-0 ~ sprint-4）；
3. `sprint-0.md` ~ `sprint-4.md`：每份含表 7 / 表 8 / 表 9 / 表 10；
4. 所有日期、Issue、PR 可查，无编造；
5. 纯文档改动，不碰 `.java` / `.yml` / `.sql`；
6. PR 描述 `Refs #71` 且 `Closes #145`；
7. `docs/progress/tourbillion-ang.md` 已更新。
