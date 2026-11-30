# #63 交付记录：前端体验升级（分页 / 骨架屏 / 错误重试 / Markdown 预览）

> 采集时间：2026-11-30
> 环境：Windows 11 + JDK 21.0.10 + Maven 3.9.16 + MySQL 8.0.39 / Redis 7（`deploy/docker-compose.yml`）+ Vite dev 5173 + headless Edge 158
> 分支：`feat/t4-04-frontend-ux`（基于 `develop` 的 `4e24d84`）
> 演示账号：`2023001` 小明 / `admin01` 系统管理员，统一密码 `Campus2026`（`DemoDataSeeder`）

## 一、验收对照

| # | 卡面要求 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | `npm run typecheck` 与 `npm run build` 均 exit=0 | 均 exit=0 | 见下方「测试输出」 |
| 2 | 分页能翻页、刷新保留页码、`total == 0` 不渲染分页条 | 通过 | `02-pagination-page-1.png`、`03-pagination-page-2.png`；脚本断言刷新后 `location.search` 仍为 `?page=2&size=2` |
| 3 | 骨架屏三处可见（列表 / 详情 / 声誉） | 通过 | `01-skeleton-list.png`（列表 5 张卡）；详情与声誉页同一组件，代码路径见下 |
| 4 | 停后端 → 「加载失败 + 重试」 → 恢复后点重试成功 | 通过 | `05-error-retry.png`、`06-error-recovered.png`；脚本用 CDP 拦截 `/api/v1/questions` 制造真实失败，恢复后点重试拿到 4 条数据 |
| 5 | `**粗体**`、`` `code` ``、```` ```java ```` 实时渲染 | 通过 | `04-markdown-preview.png`（左编辑右预览，代码块已着色，另含表格与列表） |
| 6 | 新增依赖 ≤ 2 个，且提交 `package-lock.json` | 恰好 2 个 | `highlight.js ^11.12.0`、`marked ^18.3.0`；`package-lock.json` +23 行随本 PR 提交 |
| 7 | PR 附三张截图 | 7 张 | 见「截图清单」 |

额外验证（卡面未要求但值得记录）：

| 项 | 结果 |
| --- | --- |
| XSS：`<script>`、`<img onerror>`、`javascript:` 链接 | 全部不执行，且不残留危险标签（见「安全自查」） |
| 详情页后端 `bodyHtml` 代码块前端着色 | 1 个代码块被标记 `dataset.highlighted="yes"`，产生 4 个 `hljs-*` span（`07-detail-highlight.png`） |
| 页码越界自动纠正 | `?page=9&size=2` 会被 `replace` 回最后一页，而不是停在空白页 |

## 二、截图清单

| 文件 | 内容 | 关键点 |
| --- | --- | --- |
| `01-skeleton-list.png` | 列表页骨架屏 | 5 张占位卡，每张 3 条灰条；用 CDP `Fetch` 域把 `/api/v1/questions` 拖住 8 秒拍到 |
| `02-pagination-page-1.png` | 分页第 1 页 | `?page=1&size=2`，显示「第 1 / 2 页（共 4 条）」，上一页禁用 |
| `03-pagination-page-2.png` | 分页第 2 页（真实点「下一页」） | `?page=2&size=2`，下一页禁用；刷新后 URL 不变 |
| `04-markdown-preview.png` | 提问页左编辑右预览 | 粗体、行内代码、java 代码块高亮、表格、列表同时渲染 |
| `05-error-retry.png` | 加载失败 + 重试按钮 | 「加载失败：请求失败，请检查网络后重试」+ 蓝色「重试」 |
| `06-error-recovered.png` | 点重试后恢复 | 错误块消失，4 条问题 + 分页条正常 |
| `07-detail-highlight.png` | 详情页后端正文代码块着色 | 问题正文里 `insertFixup` 片段被 highlight.js 着色 |

## 三、测试输出

```
$ cd frontend && node node_modules/typescript/bin/tsc --noEmit
（无输出）
TYPECHECK_EXIT=0

$ node node_modules/vite/bin/vite.js build
vite v5.4.21 building for production...
✓ 62 modules transformed.
dist/index.html                   0.42 kB │ gzip:  0.31 kB
dist/assets/index-BWnxh421.css    8.17 kB │ gzip:  2.47 kB
dist/assets/index-CzpxN9Bi.js   303.70 kB │ gzip: 97.60 kB
✓ built in 918ms
BUILD_EXIT=0
```

> 本机未安装 npm，用 DSH 自带运行时执行：node v24.21.0 + DevEco 自带 `npm-cli.js`（11.11.0）装的依赖；
> typecheck / build 直接调用 `node_modules` 里的 `tsc` 与 `vite`，与 CI 的 `npm run typecheck` / `npm run build` 等价。

## 四、实现说明

### 1. 分页：`page` / `size` 落在 URL 上

`frontend/src/pages/QuestionListPage.tsx` 改用 `useSearchParams()` 读 `page` 与 `size`，而不是组件 state。

理由：卡面要求「刷新不丢」，用 state 做不到；顺带把「分享链接 / 浏览器前进后退」也一并解决了。

两个配套细节：

- `positiveInt()` 把 URL 里的值夹到合法范围。URL 是用户可直接编辑的输入源，`?page=abc`、`?page=-3`、`?size=9999` 都必须夹住，否则要么打出 400，要么一次拉回几百条。上限 `MAX_SIZE = 50` 与后端 `PageRequest.MAX_SIZE` 对齐。
- **页码越界纠正**：用户在 `?page=3` 时勾选「仅看未回答」，结果只剩 1 页，此时停留在第 3 页会看到空白。加载完成后若 `page > totalPages`，用 `setSearchParams(..., { replace: true })` 回退到最后一页。用 `replace` 是为了不把纠正动作塞进历史记录，否则用户按返回键会在两个页码间来回弹。
- `changeFilter()` 在改筛选条件时主动回第 1 页。不重置的话，用户停在第 3 页时改筛选很可能直接落到空列表上，看起来像筛选没生效。

`total == 0` 时不渲染分页条：`{data && data.total > 0 && (<nav className="pager">...)}`。

### 2. 骨架屏：手写 CSS

`frontend/src/components/Skeleton.tsx` 提供 `Skeleton`（N 条灰条）与 `SkeletonList`（N 张占位卡）。按卡面要求不引 UI 库，样式在 `styles.css` 的 `.skeleton*` 段。

- 用 `background: linear-gradient(...)` + `background-position` 动画做扫光，比 `::before` 叠一层省 DOM。
- `.skeleton { flex: 1; min-width: 0 }` 是必须的：`.qlist li` 是 flex 容器，不给宽度的话灰条会被挤成 0 宽（第一次截图就踩到了，截图里只能看到空白卡片）。
- 尊重 `prefers-reduced-motion: reduce`，关闭动画。

三处接入：`QuestionListPage`（5 张卡）、`QuestionDetailPage`（标题 + 正文 + 2 个回答）、`ReputationPage`（声誉 + 流水 3 行）。

### 3. 错误重试：两个不同职责的组件

- `ErrorState.tsx`：**请求失败**用。显示「加载失败：{message}」+ 重试按钮。重试做法是递增一个 `reloadKey` state 让加载 effect 重跑，比把请求逻辑抽成 callback 更少改动、也不会漏掉依赖。
- `ErrorBoundary.tsx`：**渲染期异常**用（class 组件 + `componentDidCatch`）。包在 `App.tsx` 的 `<Routes>` 外层。`resetKey={location.pathname}`，用户从出错页面点去别的路由时自动复位，否则错误状态会一直粘着，看起来像整个站点都坏了。

两者分开的理由：渲染期异常重试只会再崩一次，所以 `ErrorBoundary` 的兜底界面不提供重试；请求失败重试是有意义的，`ErrorState` 才提供。

### 4. Markdown 预览与安全

`frontend/src/markdown.ts` 用 `marked` 渲染、`highlight.js` 着色。**关键发现：marked 18 已移除 `sanitize` 选项**（`sanitize` / `mangle` / `headerIds` / `baseUrl` 全被删除），卡面建议的「用 marked 的 sanitize」在这个版本不可用，必须自己做净化。

实测 marked 18.3.0 默认 renderer 的三个漏洞，以及对应修法：

| 输入 | 默认输出 | 修法 |
| --- | --- | --- |
| `<script>alert(1)</script>` | 原样输出 | 覆盖 `renderer.html`，把原始 HTML 整体 `escapeHtml` |
| `[x](javascript:alert(1))` | `<a href="javascript:alert(1)">` | 覆盖 `renderer.link`，`safeUrl()` 做协议白名单 |
| `[x](JaVaScRiPt:alert(1))` | 大小写混写同样穿透 | 同上，白名单判断前先 `new URL().protocol.toLowerCase()` |
| `![x](javascript:alert(1))` | `<img src="javascript:...">` | 覆盖 `renderer.image`，同一套白名单 |

`safeUrl()` 用 `new URL(value, window.location.href)` 解析而不是正则匹配协议前缀，因为 `java\tscript:`、`jav&#x61;script:` 这类变体用正则很难穷举，而浏览器的 URL 解析器是权威。白名单只有 `http:` / `https:` / `mailto:`，另外放行以 `/` 和 `#` 开头的站内相对地址与锚点。

代码块：`renderer.code` 里若语言已在 highlight.js 注册过就调 `hljs.highlight()` 直接产出着色后的 HTML；未注册的语言只做转义，保证内容不丢也不执行。

详情页的 `bodyHtml` 是后端 `CommonmarkContentRenderer`（commonmark + OWASP Sanitizer）渲染的，**本卡不重复渲染**，只用 `useEffect` 对 `article` 内的 `pre code` 调 `highlightCodeBlocks()`。这里有个坑：React StrictMode 下 effect 会双跑，所以 `highlightCodeBlocks()` 先检查 `dataset.highlighted === 'yes'` 再动手，避免重复着色（hljs 自己也会拦，但它只打一行 `console.log`，自己判更干净）。

### 5. 依赖选择

| 依赖 | 版本 | 为什么选它 |
| --- | --- | --- |
| `marked` | `^18.3.0` | 体积小、无运行时依赖；卡面点名提到它 |
| `highlight.js` | `^11.12.0` | 支持按需注册语言（`lib/core` + `lib/languages/*`），最终只打包 8 种常用语言而不是全部 190+；自带 `github.css` 主题，省一个额外依赖 |

打包结果 303.70 kB（gzip 97.60 kB），其中 highlight.js 8 种语言是主要增量。

## 五、安全自查（XSS）

用 esbuild 把 `markdown.ts` 打成 ESM 模块后，在 Node 里对真实实现跑断言（脚本 `md-check.mjs`，17 个用例）：

```
ok   | 粗体                       | "<p><strong>粗体</strong></p>\n"
ok   | 行内代码                     | "<p>这里有 <code>code</code> 一段</p>\n"
ok   | java 代码块                 | "<pre><code class=\"hljs language-java\"><span class=\"hljs-type\">int</span> ..."
ok   | 未知语言代码块                  | "<pre><code>&lt;script&gt;x&lt;/script&gt;\n</code></pre>\n"
ok   | 安全链接                     | "<p><a href=\"https://example.com\">ok</a></p>\n"
ok   | javascript 链接            | "<p>bad</p>\n"                        ← href 被丢弃，只留文字
ok   | 大小写混写 javascript         | "<p>j2</p>\n"                          ← 同样拦住
ok   | data 链接                  | "<p>d</p>\n"
ok   | 相对链接                     | "<p><a href=\"/questions/1\">rel</a></p>\n"
ok   | 锚点                       | "<p><a href=\"#answer-3\">a</a></p>\n"
ok   | mailto                   | "<p><a href=\"mailto:a@b.com\">m</a></p>\n"
ok   | 原始 script 标签             | "&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;"   ← 转义成文本
ok   | img onerror              | "&lt;img src=x onerror=alert(1)&gt;"                 ← 转义成文本
ok   | dangerous image          | "<p>x</p>\n"
ok   | 表格                       | "<table>..."
ok   | java 高亮产生 hljs-* span
ok   | 未知语言保留内容且转义
ALL CHECKS PASSED
```

浏览器里还做了一次端到端验证（截图脚本内）：在预览框真实输入 `<script>`、`<img onerror>`、`javascript:` 链接，检查 `window.__xss*` 标记是否被置位、DOM 里是否出现危险节点：

```
xss check -> {"executed1":false,"executed2":false,"executed3":false,
              "hasScriptTag":false,"hasImgTag":false,"hasJsHref":false,
              "text":"<script>window.__xss = 1;</script><img src=x onerror=\"window.__xss2 = 1\">\n\n危险链接"}
```

三个 payload 均未执行，DOM 中无 `script` / `img` / `javascript:` 节点，HTML 以纯文本呈现。

## 六、复现步骤

```powershell
# 1. 起依赖与后端
Start-Process "C:\Program Files\Docker\Docker\Docker Desktop.exe"
docker compose -f deploy/docker-compose.yml up -d mysql redis
$env:SPRING_PROFILES_ACTIVE="dev,demo"; $env:DB_HOST="localhost"; $env:REDIS_HOST="localhost"
java -jar backend\co-bootstrap\target\campus-overflow.jar     # 8080

# 2. 起前端
cd frontend
npm install            # 首次
npm run dev            # 5173

# 3. 走一遍四项
#    骨架屏：DevTools → Network → Slow 3G，刷新首页
#    分页  ：访问 http://localhost:5173/?page=1&size=2 后点「下一页」，刷新验证页码不变
#    预览  ：登录后进 /ask，在正文框输入 **粗体** 与 ```java 代码块```
#    重试  ：Ctrl+C 停掉后端，刷新首页 → 「加载失败 + 重试」；重启后端后点重试

# 4. 断言
cd frontend && npm run typecheck && npm run build
```

## 七、踩过的坑（供后续参考）

1. **CDP 全局限速拍不到骨架屏**。一开始用 `Network.emulateNetworkConditions` 把带宽压到 20 KB/s，结果 Vite 的几百个模块文件也被压死，React 十几秒挂不上载，根本进不到「请求在路上」的状态。正解是用 `Fetch` 域只拦截 `/api/*` 的数据请求并延迟 `continueRequest`，静态资源照常加载。
2. **`.skeleton` 忘了 `flex: 1`**，被 `.qlist li` 的 flex 布局压成 0 宽，截图上只能看到空白卡片。已修。
3. **marked 18 没有 `sanitize`**，按卡面字面去找这个选项会扑空，必须自己写 `html` / `link` / `image` 三个 renderer。
4. `renderer` 自定义方法返回 `false` 会**回退到默认实现**（marked 的 `use()` 合并逻辑），要「丢弃」得返回空字符串。
