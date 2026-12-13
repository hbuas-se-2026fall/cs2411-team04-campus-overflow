# #121 验收证据索引

> 截图实际位于 PR #143；#139 单独合并后先看不到 `screens/`，合完 #143 即恢复。

本目录对应卡面「10 页 × before/after/mobile + 3 张专项」和 `docs/交付记录` 要求。

## 页面截图

| 页面 | 文件 | 验收标准 |
| --- | --- | --- |
| 首页 | `screens/after/desktop/01-home.png` | 未登录欢迎区、问题列表首屏、≥1200 三列 |
| 问题详情 | `screens/after/desktop/02-detail.png` | 面包屑、投票框竖排、已采纳/教师认证 |
| 登录 | `screens/after/desktop/03-login.png` | 登录卡片、焦点态 |
| 课程 | `screens/after/desktop/04-courses.png` | 课程卡片、信息卡分组 |
| 排行榜 | `screens/after/desktop/05-leaderboard.png` | 名次、空状态 |
| 通知 | `screens/after/desktop/06-notifications.png` | 通知列表/空状态 |
| 我的 | `screens/after/desktop/07-profile.png` | 资料表、编辑区、课程表 |
| 提问 | `screens/after/desktop/08-ask.png` | 表单分组、Markdown 预览 |
| 声誉 | `screens/after/desktop/09-reputation.png` | 个人卡片、徽章、流水 |
| 管理 | `screens/after/desktop/10-admin.png` | 表格行高、禁用状态、操作列 |

移动端对应 `screens/after/mobile/01-home.png` … `screens/after/mobile/10-admin.png`，均为最终 CSS。
before 对照在 `screens/before/desktop/` 与 `screens/before/mobile/`。

## 专项证据

| 文件 | 对应验收 |
| --- | --- |
| `screens/special/01-zhihu-vs-project.png` | 知乎 vs 本项目并排对照 |
| `screens/special/02-skeleton-frame-0ms.png` | 骨架屏第 1 帧 |
| `screens/special/03-skeleton-frame-500ms.png` | 骨架屏第 2 帧 |
| `screens/special/04-skeleton-frames.png` | 骨架屏两帧合成 |
| `screens/special/11-focus-visible.png` | 键盘焦点环 |
| `screens/special/12-component-states.png` | 8 类组件与状态 |
| `screens/special/13-empty-state.png` | 空状态 |

## 复现

```powershell
cd frontend
npm run typecheck
npm run build
npm test
```

页面证据由本地 `localhost:5174` 最终 CSS 截取；登录态使用 `admin01 / Campus2026`。
知乎截图见 `zhihu-home.png` / `zhihu-detail.png`；详情页由用户人工截取。

## 限制

- `screens/special/11`、`screens/special/12` 用生产 CSS 的组件展示页截取；`screens/special/13` 是独立 EmptyState 组件展示图，不是业务页面截图。
- before/mobile 只有首页/详情/登录 3 张。
- 工时记录见 `工时记录.md`，实际未达到 4 小时，不伪造。
