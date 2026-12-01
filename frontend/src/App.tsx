import { lazy, Suspense, useEffect, useState } from 'react';
import { BrowserRouter, Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { AuthProvider, useAuth } from './auth';
import { api } from './api';
import { ErrorBoundary } from './components/ErrorBoundary';
import { QuestionListPage } from './pages/QuestionListPage';
import { QuestionDetailPage } from './pages/QuestionDetailPage';
import { LoginPage } from './pages/LoginPage';
import { LeaderboardPage } from './pages/LeaderboardPage';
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

  useEffect(() => {
    if (!me) return;
    const load = () => api.unreadCount().then((r) => setUnread(r.count)).catch(() => undefined);
    load();
    const timer = setInterval(load, 30_000);
    return () => clearInterval(timer);
  }, [me]);

  return (
    <header className="topbar">
      <Link className="brand" to="/">CampusOverflow</Link>
      <nav>
        <Link to="/">问题</Link>
        <Link to="/leaderboard">排行榜</Link>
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
