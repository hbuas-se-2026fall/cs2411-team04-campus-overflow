import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, describeError } from '../api';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { EmptyState } from '../components/EmptyState';
import { notifyUnreadChanged } from '../unreadBus';
import type { Notification } from '../types';

export function NotificationsPage() {
  const [items, setItems] = useState<Notification[]>([]);
  const [notice, setNotice] = useState('');
  const [error, setError] = useState('');
  const [busyId, setBusyId] = useState<number | null>(null);
  const [pendingDelete, setPendingDelete] = useState<Notification | null>(null);
  const [deleting, setDeleting] = useState(false);

  const load = async () => {
    const p = await api.notifications();
    setItems(p.items);
  };
  useEffect(() => {
    load().catch((e) => setError(describeError(e)));
  }, []);

  /**
   * 标记已读后做三件事，缺一不可：
   *
   * <p>① 刷新列表，让条目变灰；
   * <p>② 广播「未读数变了」，让顶栏立刻拉一次绝对数——SSE 通的时候服务端也会推负数增量，
   * 但 SSE 没通时（被反代缓冲、已退回轮询、会话刚过期）那条推送到不了，红点会停住不动；
   * <p>③ 给出可见反馈，否则用户点完不知道有没有生效。
   *
   * <p>顶栏拉的是绝对数而不是本地减一，所以即使 SSE 的增量同时到达也不会重复扣减。
   */
  const markAllRead = async () => {
    setNotice('');
    setError('');
    try {
      const { updated } = await api.readAll();
      notifyUnreadChanged();
      await load();
      setNotice(updated > 0 ? `已标记 ${updated} 条为已读` : '没有未读通知');
    } catch (e) {
      setError(describeError(e));
    }
  };

  /**
   * 单条标记已读。顶栏红点不本地减一，只广播「未读数可能变了」让 Header 重取绝对数，
   * 避免和 SSE 的 -1 增量叠加。
   */
  const markRead = async (id: number) => {
    setBusyId(id);
    setError('');
    setNotice('');
    try {
      await api.readOne(id);
      notifyUnreadChanged();
      await load();
      setNotice('已标记为已读');
    } catch (e) {
      setError(describeError(e));
    } finally {
      setBusyId(null);
    }
  };

  /**
   * 删除通知（软删除）。删除未读通知时后端会推 -1，这里只广播让 Header 重取绝对数；
   * 删除已读通知不影响红点。确认由 ConfirmDialog 负责，避免原生 confirm 无法截图。
   */
  const remove = (n: Notification) => setPendingDelete(n);

  const confirmRemove = async () => {
    if (!pendingDelete) return;
    setDeleting(true);
    setError('');
    setNotice('');
    try {
      await api.deleteNotification(pendingDelete.id);
      notifyUnreadChanged();
      setPendingDelete(null);
      await load();
      setNotice('已删除通知');
    } catch (e) {
      setError(describeError(e));
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="form-page notifications-page">
      <h1>通知</h1>
      <div className="toolbar">
        <button onClick={markAllRead}>全部标记为已读</button>
        {notice && <span className="muted">{notice}</span>}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <ul className="plain">
        {items.map((n) => (
          <li key={n.id} className={n.read ? 'muted' : ''}>
            <Link to={n.link}>{n.title}</Link>
            <span className="muted"> · {new Date(n.createdAt).toLocaleString('zh-CN')}</span>
            {!n.read && (
              <button className="link notification-read" disabled={busyId === n.id} onClick={() => markRead(n.id)}>
                {busyId === n.id ? '标记中…' : '标记已读'}
              </button>
            )}
            <button className="link notification-delete" disabled={busyId === n.id || deleting} onClick={() => remove(n)}>
              {busyId === n.id ? '处理中…' : '删除'}
            </button>
          </li>
        ))}
        {items.length === 0 && (
          <li><EmptyState icon="🔔" title="暂时没有通知" hint="有人回答你的问题或 @ 你时，会出现在这里。" action={<Link className="primary" to="/">去逛逛</Link>} /></li>
        )}
      </ul>

      <ConfirmDialog
        open={pendingDelete !== null}
        title="确认删除通知"
        message={pendingDelete === null ? '' : `删除「${pendingDelete.title}」后不可见（软删除），确定吗？`}
        confirmLabel="删除"
        danger
        busy={deleting}
        onConfirm={() => { void confirmRemove(); }}
        onDismiss={() => { if (!deleting) setPendingDelete(null); }}
      />
    </div>
  );
}
