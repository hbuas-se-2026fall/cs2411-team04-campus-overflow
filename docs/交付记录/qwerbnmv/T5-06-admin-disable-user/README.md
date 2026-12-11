# #115 交付记录：管理页禁用违规账号（PB-40）

> 采集时间：2026-12-10
> 环境：Windows 11 + Docker Desktop 29.9.3（WSL2 后端）、JDK 21.0.10 + headless Edge
> 访问地址：`http://localhost:5173`（Vite 开发服务器，`/api` 代理到 `http://localhost:8080`）
> 演示数据：`dev,demo` profile 启动后由 `DemoDataSeeder` 自动播种，种子账号密码 `Campus2026`；
> 另由脚本通过真实 `POST /api/v1/admin/users` 创建 `T9001 待禁用教师` 作为本次禁用的目标

## 一、环境与启动

```powershell
# 1. 起 MySQL + Redis
docker compose -f deploy/docker-compose.yml up -d mysql redis

# 2. 打包并启动后端（demo profile 会写演示数据）
mvn -B -f backend/pom.xml -pl co-bootstrap -am -DskipTests package
$env:SPRING_PROFILES_ACTIVE = "dev,demo"
$env:DB_HOST = "localhost"; $env:REDIS_HOST = "localhost"
java -jar backend/co-bootstrap/target/campus-overflow.jar
# 等 /actuator/health/readiness 返回 {"status":"UP"}

# 3. 起前端
cd frontend
npm install
npm run dev            # http://localhost:5173
```

> **两个环境坑（都会让人以为是自己代码写错了）**
>
> 1. **必须用 JDK 21 起 jar**。本机 PATH 里 `java` 指向 JDK 17，直接 `java -jar` 会报
>    `UnsupportedClassVersionError: class file version 65.0, only recognizes up to 61.0`。
>    要用 `C:\Program Files\Java\jdk-21.0.10\bin\java.exe`。
> 2. **`target/classes` 里残留已删的迁移会让 Flyway 拒绝启动**：报
>    `FlywayValidateException: Detected resolved migration not applied to database: 202609010201`。
>    删掉 `target/classes` 后重新 `mvn package` 即可。

## 二、截图清单

| 文件 | 操作 | 账号 | 说明 |
| --- | --- | --- | --- |
| `10-admin-user-list.png` | 打开 `/admin`，切到「已认证」tab | `admin01` 系统管理员 | 两个 tab（待认证 / 已认证）；表格 6 列**学号 / 昵称 / 学院 / 状态 / 注册时间 / 操作**；每行一个「禁用」按钮；`T9001 待禁用教师` 在列 |
| `11-admin-confirm-disable.png` | 点 `T9001` 那行的「禁用」 | `admin01` | 二次确认模态框，写明三条后果：立即下线、会话全部清除、**界面上没有「恢复」按钮**；「确认禁用」是红色危险按钮 |
| `12-admin-after-disable.png` | 点「确认禁用」 | `admin01` | 绿色提示「已禁用「待禁用教师」，其既有会话已清除」；该行变成红色「已禁用」徽章 + 整行置灰 + 「禁用」按钮消失 |
| `13-admin-disabled-persisted.png` | **硬刷新**（`Network.setCacheDisabled` + 带 cache-busting 参数重新导航） | `admin01` | 刷新后「已禁用」徽章、置灰样式、按钮消失**依然在** —— 证明标记来自服务端 `status` 字段，不是前端本地状态 |
| `14-disabled-login-rejected.png` | 用被禁用账号登录 | `T9001` | 被拒，提示「账号或密码错误」 |
| `15-admin-disable-self-error.png` | 管理员禁用**自己** | `admin01` | 红色错误「不能禁用自己的账号」；**表格完整保留**，其他行照常可操作 |

统计：**6 张 PNG，合计 514 KB**（单张 ≤ 98 KB，宽 1500px）。

> 卡面第 7 条要求 3 张（用户列表 / 确认框 / 禁用后被拒登录）。这里给了 6 张：
> 第 4 张对应验收第 5 条的「刷新后标记依然在」，第 5 张对应验收第 3 条，
> 第 6 张对应验收第 4 条，另外两张分别是操作成功态与失败态。

## 三、验收标准逐条对照

| # | 卡面要求 | 实现 / 证据 | 结论 |
| --- | --- | --- | --- |
| 1 | 管理员能在管理页找到目标用户并禁用（两个 tab 合起来覆盖全部用户） | 「待认证」→ `adminUsers(false,…)`、「已认证」→ `adminUsers(true,…)`，两者并集即全部用户。截图 `10` | ✅ |
| 2 | 禁用有二次确认，文案明确说明后果 | 新建 `frontend/src/components/ConfirmDialog.tsx`，模态框正文三行：立即下线 / 会话全部清除 / 界面上没有「恢复」按钮。截图 `11` | ✅ |
| 3 | 禁用后该用户**立即**无法登录（实测） | 脚本用被禁用账号走真实登录接口：`disabled user login -> {"status":401}`；前端提示「账号或密码错误」。截图 `14` | ✅ |
| 4 | 禁用自己时显示后端错误消息（`ID-1007`），不白屏 | 后端 `self disable -> {"status":422,…,"code":"ID-1007","detail":"不能禁用自己的账号"}`；前端原样显示后端 `detail`，**表格保留**。截图 `15` | ✅ |
| 5 | 已禁用用户在列表里有可见标记，**刷新页面后标记依然在** | `UserView` 新增 `status` 字段 → `AdminUserRow.status`；硬刷新后断言 `hasOffBadge: true`、`rowDisabledClass: true`、`hasDisableButton: false`。截图 `13` | ✅ |
| 6 | `npm run typecheck && npm run build` 通过；后端 `mvn … test -pl co-identity/co-identity-application -am` 全绿 | 见第四节 | ✅ |
| 6+ | （评审补充）`AdminPage.tsx` / `ConfirmDialog.tsx` 有测试覆盖 | 新增 2 个测试文件共 **28 个用例**，前端全量 **56 → 84**。见第四、五节 | ✅ |
| 7 | 截图 3 张 | 给了 6 张，见第二节 | ✅ |
| 8 | PR 描述写 `Closes #<本卡号>` | PR 正文 | ✅ |

## 四、验证输出

**前端**（`frontend/`）：

```
> tsc --noEmit
typecheck exit = 0

> vitest run
 ✓ src/unreadCount.test.ts (12 tests) 3ms
 ✓ src/unreadStream.test.ts (15 tests) 7ms
 ✓ src/markdown.test.ts (29 tests) 134ms
 ✓ src/components/ConfirmDialog.test.tsx (10 tests) 48ms
 ✓ src/pages/AdminPage.test.tsx (18 tests) 437ms
 Test Files  5 passed (5)
      Tests  84 passed (84)
vitest exit = 0

dist/index.html                            0.42 kB │ gzip:  0.31 kB
dist/assets/index-CmmgwVjg.css            10.59 kB │ gzip:  3.01 kB
dist/assets/MarkdownPreview-A6kbz18Q.js    0.33 kB │ gzip:  0.26 kB
dist/assets/AskPage-fbhWolVM.js            1.55 kB │ gzip:  1.04 kB
dist/assets/markdown-CwV9Rw55.js         111.29 kB │ gzip: 34.78 kB
dist/assets/index-CUDccxvE.js            202.63 kB │ gzip: 65.84 kB
✓ built in 806ms
build exit = 0
```

**后端**（`mvn -B -o -f backend/pom.xml test -pl co-identity/co-identity-application -am`）：

```
[INFO] Tests run: 17, Failures: 0, Errors: 0, Skipped: 0        ← co-identity-domain
[INFO] Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0        ← AdminUserListViewTest（本卡新增）
[INFO] Tests run: 9,  Failures: 0, Errors: 0, Skipped: 0        ← AdminUserServiceDisableTest
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0        ← UserCommandServiceUpdateProfileTest
[INFO] Tests run: 27, Failures: 0, Errors: 0, Skipped: 0        ← co-identity-application 合计
[INFO] BUILD SUCCESS
```

## 五、改了哪些地方

### 后端（3 处，与卡面第 2 步完全一致）

| 文件 | 改动 |
| --- | --- |
| `backend/co-identity/co-identity-application/src/main/java/com/campusoverflow/identity/application/UserView.java` | record 末尾加 `UserStatus status`（**加在末尾**——record 按位置解构，插中间会让按位置传参的调用点全部错位） |
| `backend/co-identity/co-identity-application/src/main/java/com/campusoverflow/identity/application/AdminUserService.java:124` | 唯一构造点行尾追加实参 `u.status()`（`git grep "new UserView"` 全仓只有这 1 处） |
| `backend/co-identity/co-identity-application/src/test/java/com/campusoverflow/identity/application/AdminUserListViewTest.java`（新增） | 5 个用例：`listCarriesStatusOfEachUser` / `disabledUserIsStillListedWithDisabledStatus` / `disabledUserStaysInVerifiedTab` / `nonAdminCannotList` / `maskedUsernameIsNeverPlaintext`，手写 `InMemoryUsers` 替身，不引 Mockito |

**这些测试不是凑数的——做过控制实验**：把 `u.status()` 改成常量 `UserStatus.ACTIVE` 后重跑，
`disabledUserIsStillListedWithDisabledStatus:120 expected: DISABLED but was: ACTIVE` 与
`listCarriesStatusOfEachUser:102` 同时失败（`Tests run: 27, Failures: 2`）；还原后全绿。
说明这两条断言真的钉住了「禁用状态必须由服务端透出」这件事。

### 前端

| 文件 | 改动 |
| --- | --- |
| `frontend/src/types.ts` | `AdminUserRow` 末尾加 `status: 'ACTIVE' \| 'DISABLED'` |
| `frontend/src/api.ts:112` | 新增 `adminDisable`（写法照抄同文件 `adminVerify`，**第三个参数 `{}` 不能省**——`request` 靠 `body !== undefined` 决定要不要带 `Content-Type`） |
| `frontend/src/components/ConfirmDialog.tsx`（新增） | 原生 `<dialog>` + `showModal()` |
| `frontend/src/pages/AdminPage.tsx` | 两个 tab、6 列表格、每行禁用按钮、创建教职工表单、分页；错误状态拆成两个变量（见第六节） |
| `frontend/src/styles.css` | `.board tr.row-disabled`、`.tag-status-off`、`.confirm-dialog` / `::backdrop`、`button.danger` |
| `frontend/vitest.config.ts`（新增） | 测试配置（与 `vite.config.ts` 分开，见第七节第 8 条） |
| `frontend/src/test-setup.ts`（新增） | jsdom 缺 `showModal`/`close` 的桩 |
| `frontend/src/components/ConfirmDialog.test.tsx`（新增） | 10 个用例 |
| `frontend/src/pages/AdminPage.test.tsx`（新增） | 18 个用例 |

**为什么用 `<dialog>` 而不是卡面写的 `window.confirm`**：原生 `confirm` 由浏览器进程绘制、
不在 DOM 里，**截图工具拍不到**，验收第 7 条要的「确认框截图」根本无法取证。
`<dialog>` 保留焦点陷阱、Esc 关闭、`::backdrop` 遮罩，同时是普通 DOM 节点，可以被断言和截图。
Esc 走 `cancel` 事件时先 `preventDefault()` 再自己调 `onDismiss`，保证关闭路径唯一。

## 六、过程中发现并修掉的真实缺陷

**症状**：管理员禁用自己时，后端返回 `ID-1007`，但页面上**整张用户表消失**，只剩一行红字和创建表单
（修复前的截图就是这个样子）。

**根因**：`AdminPage.tsx` 把「列表拉取失败」和「单次操作失败」共用同一个 `listError` 变量，
而渲染层对 `listError` 的处理是 `listError ? <错误> : <表格>`。于是一次操作失败就把整张表换掉了——
管理员看不到自己刚点的是哪一行，也无法继续操作别人。**一个提示把整页功能废掉了。**

**修法**：拆成两个状态。`listError` 只表示列表拉取失败（网络断、403、500），只有它能替换表格；
新增 `actionError` 表示单次操作失败（认证 / 禁用），只显示在表格上方，表格照常保留。
`verify()` 与 `disable()` 的 catch 改 `setActionError`，`switchTab` 同时清两个。
两个变量的 javadoc 里都写了这个理由，避免以后有人又合并回去。

**这个缺陷是截图环节暴露的，不是自检发现的。** 卡面第 4 条只写「显示后端错误消息，不白屏」，
如果只按字面验收（确实没白屏、确实显示了消息），这个缺陷会被漏过去。

## 七、前端组件测试（评审补充）

评审指出：`AdminPage.tsx` / `ConfirmDialog.tsx` 都是纯 UI，而当时 3 个测试文件
（`markdown.test.ts` / `unreadCount.test.ts` / `unreadStream.test.ts`）全是纯逻辑，**没有组件测试基础设施**。
这一节说明补了什么、为什么这么补。

### 7.1 新增的依赖与配置

| 项 | 值 | 为什么 |
| --- | --- | --- |
| `jsdom` | `^25.0.1` | vitest 的 DOM 环境后端。`happy-dom` 更轻但对 `<dialog>` 支持同样为零，没有换的理由 |
| `@testing-library/react` | `^16.3.3` | 按用户可见的方式查询（`getByText`），不依赖 class 名或组件内部结构 |
| `frontend/vitest.config.ts`（新增） | — | 见 7.2 |
| `frontend/src/test-setup.ts`（新增） | — | 见 7.3 |

两个新依赖都是 **devDependency**，不进 bundle（`vite build` 产物里没有任何相关代码，见 7.5）。

### 7.2 为什么单独一个 `vitest.config.ts`

没有把它塞进 `vite.config.ts`：那里的 `server.proxy` 只为开发期把 `/api` 转到 8080，
测试不经过网络，带上它只会让人误以为测试会连后端。

**环境按文件声明，不全局开 jsdom**：`test.environment` 默认 `node`，只有组件测试在首行写
`// @vitest-environment jsdom`。这样原有 56 个纯逻辑用例继续在 node 下跑（更快），
也保留了「这个模块不该碰 DOM」的约束——如果哪天有人给 `markdown.ts` 加了 `document` 依赖，
纯逻辑测试会立刻报错，而不是被全局 jsdom 掩盖过去。

### 7.3 jsdom 不支持 `<dialog>`（必须知道的一条）

**实测 jsdom 25.0.1 与 31.2.0 都一样**：只实现了 `HTMLDialogElement` 构造函数，
`showModal()` / `close()` 两个方法**根本不存在**。`node_modules/jsdom/lib/jsdom/living/nodes/HTMLDialogElement-impl.js`
的整个文件体只有一行 `class HTMLDialogElementImpl extends HTMLElementImpl { }`。
`ConfirmDialog` 在 effect 里调 `el.showModal()`，不补桩会直接 `TypeError: el.showModal is not a function`。

`src/test-setup.ts` 里的桩只模拟「`open` 属性跟着方法变」这一条语义。

**这个桩的边界要说清楚**：真实浏览器的焦点陷阱、`::backdrop`、顶层图层、Esc 键分发都不在 jsdom 里，
也补不出来。所以组件测试**不测**「对话框是否真的模态」「焦点是否被锁住」——
那类结论靠第二节的真实浏览器截图取证（`11-admin-confirm-disable.png` 就是模态框带遮罩的样子）。
测试只钉住应用逻辑：按钮回调、禁用态、文案、条件渲染。

桩里加了两处防御：
- 文件顶部 `if (typeof window === 'undefined') return;`——它挂在 `setupFiles` 上对**所有**测试生效，
  而 3 个纯逻辑测试跑在 node 环境，不判环境会 `ReferenceError: window is not defined` 把无关测试带崩；
- `if (typeof proto.showModal === 'function') return;`——将来 jsdom 补上原生实现时自动让路，不覆盖原生行为。

### 7.4 28 个用例覆盖什么

**`ConfirmDialog.test.tsx`（10 个）**：打开/关闭随 `open` 变化、关闭态切打开时补调 `showModal`
（而不是只在首次渲染时调）、确认/取消回调互斥、`confirmLabel`/`cancelLabel` 缺省值、
`danger` 切换按钮样式、**`busy` 时两个按钮都禁用且文案变「处理中…」**、
`busy` 时 Esc 不关闭、非 `busy` 时 Esc 先 `preventDefault` 再调 `onDismiss`。

> `busy` 那组是重点：禁用态是防重复提交的**唯一**手段，而后端 `disable` 不幂等，
> 重复提交会重复清会话。谁把 `disabled={busy}` 删了，这组会红。

**`AdminPage.test.tsx`（18 个）**：非管理员看到「无权访问」且不发请求、auth 加载中不渲染表格、
默认拉「待认证」、列表失败才替换表格、切 tab 回第 1 页、点当前 tab 不重复请求、
点禁用只弹框不发请求、确认框文案含三个后果、确认后调 `adminDisable` 并重新拉列表、
**禁用失败时表格不被顶掉且确认框关闭**、取消不发请求、`DISABLED` 行的徽章/灰样式/无按钮、
`ACTIVE` 行的「正常」与可用按钮、两个 tab 下按钮的可见性差异、认证成功/失败、分页条渲染。

**`useAuth` 与 `api` 都是 `vi.mock` 的**：`useAuth` 内部会调 `api.csrf()` + `api.me()`，
真起 `AuthProvider` 等于把 Auth 的异步逻辑也拖进来，失败时分不清是页面坏了还是 provider 坏了。
`api` 的每个方法都只是一层 `fetch` 包装，替换掉整层，测的就是 `AdminPage` 自己的状态流转。
但 `ApiError` / `describeError` 保留真实实现（用 `importActual`），否则错误文案的分支测不准。

### 7.5 控制实验：证明这些测试真的会红

测试通过不等于测试有效。逐条把被测行为改坏，确认对应用例会失败：

| # | 把什么改坏 | 预期变红的用例 | 实测结果 |
| --- | --- | --- | --- |
| 1 | `setActionError` 改回 `setListError`（还原第六节那个真实缺陷） | 禁用失败 / 认证失败两条 | ✅ `2 failed \| 16 passed` |
| 2 | 禁用成功后删掉 `load()`（改成只本地标灰） | 「确认后重新拉列表」 | ✅ `1 failed \| 17 passed` |
| 3 | `switchTab` 删掉 `setPage(1)` | 「切 tab 把页码打回第 1 页」 | ✅ `1 failed \| 17 passed` |
| 4 | `ConfirmDialog` 删掉两处 `disabled={busy}` | 「busy 时两个按钮都禁用」 | ✅ `1 failed \| 9 passed` |

四次实验后都还原了源文件，`git status` 确认干净。

### 7.6 前端全量

```
Test Files  5 passed (5)
     Tests  84 passed (84)     ← 原有 56 + 新增 28
```

## 八、踩坑记录

1. **vite 只监听 IPv6 `[::1]:5173`**，`http://127.0.0.1:5173/` 直接拒连。截图脚本的 `BASE`
   必须写 `http://localhost:5173`。
2. **`vite` 启动时报 `EBUSY: resource busy or locked, watch '…src\.styles.css.*.tmpdir\styles.css.tmp'`**：
   删掉 `frontend/src` 下的 `.styles.css.*.tmpdir` 目录再重启（已在 `.gitignore` 加 `*.tsbuildinfo`）。
3. **`Page.navigate` 之后立刻点 tab 会点空**：导航是异步的，第一轮轮询时页面可能还是**上一个文档**。
   在旧文档里「已认证」本来就是 active，点它会被 `switchTab` 的 `next === verifiedTab` 直接 return 掉，
   于是新文档加载后仍停在「待认证」，后面一直找不到目标行。
   正确做法是每轮都读 `.tabs button.active` 的文本，直到它真的是「已认证」。
4. **`Page.reload` 紧跟 `Page.navigate` 会互相打断**，实测会停在半渲染状态、列表一直空着。
   改用带 cache-busting 查询参数的 `Page.navigate`。
5. **禁用是单向门**：后端没有 enable / 恢复端点（`git grep` 零结果），`UserStatus` 只有
   `{ACTIVE, DISABLED}`。脚本重跑前必须手工复位：
   `docker exec co-mysql mysql -ucampus -pcampus_dev_pwd -e "UPDATE campus_overflow.id_user SET status='ACTIVE' WHERE username='T9001';"`
   —— 这条也正好解释了确认框里为什么要写明「界面上没有『恢复』按钮」。
6. **注册待认证学生不能用 `Invoke-RestMethod`**（过不了 CSRF），要用 `curl.exe` 且
   token 取 **cookie 里**的 `XSRF-TOKEN` 值；`/csrf` 响应体里的那个是 Spring 的 XOR 掩码值，直接用会 403。
7. **PowerShell 5.1 的 `Set-Content -Encoding UTF8` 会加 BOM 并把中文写成乱码**
   （回写 Java 文件后报 `非法字符: '\ufeff'`）。改源码一律用编辑工具，不要用 pwsh 回写。
8. **`cd` 对 .NET 静态方法不生效**：`[System.IO.File]::ReadAllBytes("frontend\src\styles.css")`
   在 `cd D:\javacode\CampusOverflow` 之后仍按**进程启动时的工作目录**解析相对路径，
   报 `DirectoryNotFoundException`。`.NET` API 一律传绝对路径。
9. **`styles.css` 末尾缺换行**（评审提出）：`git diff` 末尾显示 `\ No newline at end of file`，
   不影响构建，但下次改这个文件的人会多看到一个无关的 diff 行。已补 `\r\n`（文件全文 229 行都是 CRLF，
   没有混用），`git diff` 现在是干净的 1 增 1 删。

## 九、已知限制

- **没有「恢复 / 解禁」入口**。后端未提供端点，本卡也未要求；确认框里已明确告知这一点，
  避免管理员以为禁用是可逆的。
- **「已认证」tab 里包含已被禁用的用户**。这是有意的：否则禁用后该用户会从管理页彻底消失，
  管理员既看不到也管理不了。截图 `13` 就是这种状态。
- **禁用不会主动关闭该用户已建立的 SSE 连接**（`#65` 的 P2-6 已记录）。红点推的是「你有几条未读」，
  数据在账号被禁用前本就属于该用户，泄露面为零；会话失效后下一次心跳写失败会正常清理连接。
