# T5-12 前端视觉体系升级（#121）

对应 Issue：`#121`　验证日期：2026-12-12

## 验收截图

| 文件 | 页面 |
| --- | --- |
| `01-home.png` | 首页：欢迎区 + 问题卡片三列网格 + 「本周热门」侧栏 |
| `02-detail.png` | 详情页：面包屑 + 问题大卡片 + 已采纳/教师认证徽标 |
| `03-login.png` | 登录页：居中卡片 + Logo 占位 + 底部切换 |
| `04-leaderboard.png` | 排行榜：前三名金银铜徽章 + 斑马纹 |
| `05-reputation.png` | 声誉页：个人卡片 + 大数字 + 徽章区 |
| `06-home-mobile.png` | 首页窄屏：281px 视口，单列布局，无横向溢出 |
| `07-detail-mobile.png` | 详情页窄屏：面包屑/卡片单列，代码块内部横向滚动 |
| `08-login-mobile.png` | 登录页窄屏：卡片宽度自适应 |

## 实现说明

- `frontend/src/styles/tokens.css`：39 个语义化令牌（品牌 5 + 语义 6 + 中性 8 + 间距 6 + 圆角 4 + 字号 6 + 阴影 2 + 动效 2）
- `frontend/src/styles/components.css`：组件层与三态（含 `:focus-visible` / `:disabled` / hover / active）
- `frontend/src/styles/layout.css`：页面布局与 480 / 860 / 1200 三档响应式
- `frontend/src/styles.css`：只剩 3 行 `@import`
- `frontend/src/components/EmptyState.tsx`：首页、排行榜、通知页三处空状态
- 页面重排：首页欢迎区与网格、详情页面包屑/色条、登录卡片、排行榜徽章、声誉个人卡片
- 不引入 UI 库，不改业务逻辑；`prefers-reduced-motion` 已尊重

## 验证

```text
npm run typecheck 通过
npm run build     通过
npm test          88 passed
git grep 'hex' frontend/src/*.css frontend/src/styles/*.css 除 tokens.css 外无命中
```

> 移动端截图在 Chrome 设备模拟下生成，实际 CSS 视口为 **281×501**（比 375×667 更窄），
> 三个页面均未出现页面级横向滚动；详情页代码块保留自身的横向滚动以显示长代码。
