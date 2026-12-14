import { lazy, Suspense, useEffect, useState } from 'react';
import { BrowserRouter, Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { AuthProvider, useAuth } from './auth';
import { api } from './api';
import { openUnreadStream } from './unreadStream';
import { onUnreadChanged } from './unreadBus';
import { applyDelta, canAcceptAbsolute, clampUnread } from './unreadCount';
import { ErrorBoundary } from './components/ErrorBoundary';
import { QuestionListPage } from './pages/QuestionListPage';
import { QuestionDetailPage } from './pages/QuestionDetailPage';
import { LoginPage } from './pages/LoginPage';
import { LeaderboardPage } from './pages/LeaderboardPage';
import { CoursesPage } from './pages/CoursesPage';
import { NotificationsPage } from './pages/NotificationsPage';
import { ReputationPage } from './pages/ReputationPage';
import { AdminPage } from './pages/AdminPage';
import { ProfilePage } from './pages/ProfilePage';

/**
 * 提问页懒加载。
 *
 * <p>`AskPage` 静态引入 `MarkdownPreview` → `markdown.ts` → `marked` + 8 个 highlight.js 语言，
 * 合计约 115 kB（gzip 约 60 kB）。而它只在 `/ask` 用到，列表页才是访问量最大的一页——
 * 让从不提问的用户也为它付首屏代价不划算。拆出去后主 chunk 回到 190 kB 左右。
 */
const AskPage = lazy(() => import('./pages/AskPage').then((m) => ({ default: m.AskPage })));

function Header() {
  const { me, logout } = useAuth();
  const navigate = useNavigate();
  const [unread, setUnread] = useState(0);
  const [scrolled, setScrolled] = useState(false);
  useEffect(() => {
    const onScroll = () => setScrolled(window.scrollY > 4);
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  // 依赖 me?.id 而不是整个 me 对象：AuthProvider 每次 refresh() 都会 setMe(await api.me())，
  // 即使内容一模一样也是新对象引用。依赖对象会让 effect 在每次刷新后重跑一遍，
  // 也就是把 SSE 连接断开重连一次——实测一次页面加载能因此建出十几条连接，
  // 服务端要等心跳才发现前面那些已经是僵尸。依赖 id 这个原始值则只有真正换账号才重跑。
  const userId = me?.id;

  useEffect(() => {
    if (userId === undefined) return;
    let pollTimer: number | undefined;
    let reconcileTimer: number | undefined;
    let stream: { close: () => void } | undefined;
    // SSE 已经给过一次基线后，就不再让早先发出的 HTTP 响应覆盖它（评审 P3-3）
    let baselineReceived = false;
    // 收到过多少条增量事件。用来判断「这份绝对数响应落地时，中间有没有增量插进来」——
    // 有的话这份绝对数是否已含那条增量是不确定的（服务端推增量在事务提交之前），
    // 覆盖只会引入 ±1 误差，方向还不确定（复审建议 1）。
    let deltaCount = 0;

    /**
     * 用一份 HTTP 绝对数覆盖当前值，但只在它「干净」时。
     *
     * @param seqAtRequest 请求发出那一刻的增量计数
     */
    const applyAbsolute = (count: number, seqAtRequest: number) => {
      if (!canAcceptAbsolute(seqAtRequest, deltaCount)) return;
      setUnread(clampUnread(count));
    };

    const fetchAbsolute = () => {
      const seqAtRequest = deltaCount;
      return api.unreadCount()
        .then((r) => applyAbsolute(r.count, seqAtRequest))
        .catch(() => undefined);
    };

    const refresh = () => {
      const seqAtRequest = deltaCount;
      return api.unreadCount().then((r) => {
        if (baselineReceived) return;
        applyAbsolute(r.count, seqAtRequest);
      }).catch(() => undefined);
    };

    // 轮询兜底：SSE 不可用（浏览器不支持、被反代缓冲、连续重连失败、会话过期）时仍要更新红点。
    // 30 秒是改造前的原值，保持与旧行为一致——SSE 通了就是秒级，没通就退回这个粒度。
    const startPolling = () => {
      if (pollTimer !== undefined) return;
      const load = () => api.unreadCount().then((r) => setUnread(clampUnread(r.count))).catch(() => undefined);
      load();
      pollTimer = window.setInterval(load, 30_000);
    };

    // 先用 HTTP 拿一次准确值：SSE 建连到收到基线之间有空窗，这期间顶栏不该显示旧数字
    refresh();

    if (typeof EventSource === 'undefined') {
      startPolling();
      return () => { if (pollTimer !== undefined) window.clearInterval(pollTimer); };
    }

    stream = openUnreadStream({
      // 钳到 0：绝对数先落地、负数增量后到时 `n + delta` 会变负，而徽章的渲染条件是
      // `unread > 0`，负值会让红点直接消失，后续的 +1 从 -2 加到 -1 仍然不显示。
      onDelta: (delta) => {
        deltaCount += 1;
        setUnread((n) => applyDelta(n, delta));
      },
      onBaseline: (count) => {
        baselineReceived = true;
        setUnread(clampUnread(count));
      },
      // 放弃 SSE 后必须落回轮询，否则红点从此不动了
      onGiveUp: () => startPolling(),
    });

    // 页内信号：通知页点「全部标记为已读」后立刻拉一次绝对数。
    // 服务端也会推负数增量，但 SSE 没通时那条推送到不了；这里拉绝对数覆盖。
    // 若拉取期间正好有增量到达，这次覆盖会被 applyAbsolute 放弃，红点靠增量本身维持，
    // 下一次对账或重连基线收敛。
    const unsubscribe = onUnreadChanged(fetchAbsolute);

    // 常驻对账：SSE 通了也每 2 分钟拉一次绝对数。
    //
    // 两件事只有它能兜住：
    // ① 反代缓冲/中间设备把 SSE 事件吞掉时，连接看起来是好的、也不报错，红点会永久停住；
    // ② 服务端推增量发生在事务提交前，若此刻正好重连取基线，可能多算 1（评审 P2-4），
    //    误差不会自己消失。定期拿绝对数覆盖，偏差最多存在 2 分钟。
    // 间隔取 120 秒而非 30 秒：这是纠偏不是主通路，没必要跟轮询一样密。
    reconcileTimer = window.setInterval(fetchAbsolute, 120_000);

    return () => {
      unsubscribe();
      stream?.close();
      if (pollTimer !== undefined) window.clearInterval(pollTimer);
      if (reconcileTimer !== undefined) window.clearInterval(reconcileTimer);
    };
  }, [userId]);

  return (
    <header className={scrolled ? 'topbar is-scrolled' : 'topbar'}>
      <Link className="brand" to="/">CampusOverflow</Link>
      <nav>
        <Link to="/">问题</Link>
        <Link to="/courses">课程</Link>
        <Link to="/leaderboard">排行榜</Link>
        <Link to="/ask">提问</Link>
        {me && <Link to="/notifications">通知{unread > 0 && <span className="badge">{unread}</span>}</Link>}
        {me && <Link to="/profile">我的</Link>}
        {me?.role === 'ADMIN' && <Link to="/admin">管理</Link>}
      </nav>
      <div className="spacer" />
      {me ? (
        <div className="user">
          <span>{me.displayName}</span>
          <span className="role">{me.role}</span>
          <button onClick={() => logout().then(() => navigate('/'))}>退出</button>
        </div>
      ) : (
        <Link className="primary" to="/login">登录 / 注册</Link>
      )}
    </header>
  );
}

function RequireAuth({ children }: { children: JSX.Element }) {
  const { me, loading } = useAuth();
  if (loading) return <p className="muted">加载中…</p>;
  return me ? children : <Navigate to="/login" replace />;
}

export function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Header />
        <main>
          {/* 包在 Routes 外层：任一页面渲染期抛异常都被兜住，不会整页白屏 */}
          <RoutedErrorBoundary />
        </main>
      </AuthProvider>
    </BrowserRouter>
  );
}

/**
 * 路由层的错误边界。
 *
 * <p>`resetKey` 用当前路径：用户从出错页面点到别的路由（例如从详情页点回列表）时自动复位，
 * 否则错误状态会一直粘着，看起来像整个站点都坏了。
 */
function RoutedErrorBoundary() {
  const location = useLocation();
  return (
    <ErrorBoundary resetKey={location.pathname}>
      {/* Suspense 只兜懒加载 chunk 的下载间隙。这里用一行文字而不是骨架屏：
          chunk 命中 HTTP 缓存时几乎瞬间完成，插一段骨架反而会闪一下 */}
      <Suspense fallback={<p className="muted">加载中…</p>}>
        <Routes>
          <Route path="/" element={<QuestionListPage />} />
          <Route path="/courses" element={<CoursesPage />} />
          <Route path="/questions/:id" element={<QuestionDetailPage />} />
          <Route path="/ask" element={<RequireAuth><AskPage /></RequireAuth>} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/leaderboard" element={<LeaderboardPage />} />
          <Route path="/users/:id" element={<ReputationPage />} />
          <Route path="/notifications" element={<RequireAuth><NotificationsPage /></RequireAuth>} />
          <Route path="/admin" element={<RequireAuth><AdminPage /></RequireAuth>} />
          <Route path="/profile" element={<RequireAuth><ProfilePage /></RequireAuth>} />
        </Routes>
      </Suspense>
    </ErrorBoundary>
  );
}
