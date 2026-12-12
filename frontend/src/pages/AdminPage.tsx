import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, describeError } from '../api';
import { useAuth } from '../auth';
import { ConfirmDialog } from '../components/ConfirmDialog';
import type { AdminUserRow, Role } from '../types';

/**
 * 管理页 `/admin`，四个区块对应 `AdminUserController` 的端点：
 * 用户列表（`GET /v1/admin/users`）、认证（`POST /{id}/verify`）、
 * 禁用（`POST /{id}/disable`）、创建教职工（`POST /v1/admin/users`）。
 *
 * <p>这里的 `me.role` 判断<b>不是</b>安全边界——真正的授权在 `SecurityConfig` 的
 * `hasRole("ADMIN")`，后端每次都会再校验一遍。前端这层只为不把必然 403 的页面摆到学生面前。
 *
 * <p><b>为什么是两个 tab 而不是一个「全部用户」列表</b>：后端 `AdminUserController.list`
 * 只接受 `verified` 布尔过滤，没有「不区分认证状态」的取值。两个 tab 合起来就是全部用户，
 * 代价只是管理员要多点一次。
 */

const PAGE_SIZE = 20;

/** 管理员可创建的角色。学生账号走自助注册（后端 `ID-1005` 也会拒绝代建学生）。 */
const STAFF_ROLES: { value: Role; label: string }[] = [
  { value: 'TA', label: '助教（TA）' },
  { value: 'TEACHER', label: '教师（TEACHER）' },
];

const ROLE_LABEL: Record<Role, string> = {
  STUDENT: '学生', TA: '助教', TEACHER: '教师', ADMIN: '管理员',
};

interface StaffForm {
  username: string; displayName: string; email: string; password: string; role: Role; college: string;
}

const EMPTY_FORM: StaffForm = {
  username: '', displayName: '', email: '', password: '', role: 'TA', college: '',
};

export function AdminPage() {
  const { me, loading } = useAuth();
  const isAdmin = me?.role === 'ADMIN';

  /** `false` → 「待认证」tab，`true` → 「已认证」tab。直接当 `api.adminUsers` 的第一个实参用。 */
  const [verifiedTab, setVerifiedTab] = useState(false);

  const [rows, setRows] = useState<AdminUserRow[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [listLoading, setListLoading] = useState(true);
  /**
   * 列表本身拉取失败（网络断、403、500）。只有它会把表格整个换掉。
   *
   * <p>与 {@link actionError} 分开是必要的：第一版把「认证/禁用失败」也塞进这个变量，
   * 结果禁用自己失败（`ID-1007`）时整张用户表被错误提示顶掉，管理员看不到自己刚点的是哪一行，
   * 也无法继续操作别人——一个提示把整页功能废掉了。
   */
  const [listError, setListError] = useState('');
  /** 单次操作失败（认证 / 禁用）。只显示在表格上方，表格照常保留。 */
  const [actionError, setActionError] = useState('');
  const [busyId, setBusyId] = useState<number | null>(null);

  const [form, setForm] = useState<StaffForm>(EMPTY_FORM);
  const [formError, setFormError] = useState('');
  const [creating, setCreating] = useState(false);
  const [notice, setNotice] = useState('');

  const load = useCallback(() => {
    if (!isAdmin) {
      setListLoading(false);
      return;
    }
    setListLoading(true);
    setListError('');
    api.adminUsers(verifiedTab, page, PAGE_SIZE)
      .then((r) => { setRows(r.items); setTotal(r.total); })
      .catch((e) => { setRows([]); setTotal(0); setListError(describeError(e)); })
      .finally(() => setListLoading(false));
  }, [isAdmin, verifiedTab, page]);

  useEffect(() => { load(); }, [load]);

  /** 切 tab 时把页码打回第 1 页——否则会带着上一个 tab 的页码去查另一个列表，容易落在空页上。 */
  const switchTab = (next: boolean) => {
    if (next === verifiedTab) return;
    setVerifiedTab(next);
    setPage(1);
    setNotice('');
    setActionError('');
    setListError('');
  };

  const verify = async (row: AdminUserRow) => {
    setBusyId(row.id);
    setNotice('');
    setActionError('');
    try {
      await api.adminVerify(row.id);
      setNotice(`已认证「${row.displayName}」`);
      // 认证后该用户不再属于「待认证」，重新拉一次让表格如实反映服务端状态，
      // 而不是本地删行——本地删行会掩盖「其实没保存成功」这类问题。
      load();
    } catch (e) {
      setActionError(describeError(e));
    } finally {
      setBusyId(null);
    }
  };

  /**
   * 待确认禁用的那一行。
   *
   * <p>把「点禁用」和「真的禁用」拆成两步：点按钮只设置这个状态，真正的请求在确认框里发。
   * 这样确认框关闭（取消 / Esc）时不需要回滚任何已发生的副作用。
   */
  const [pendingDisable, setPendingDisable] = useState<AdminUserRow | null>(null);

  const disable = async (row: AdminUserRow) => {
    setBusyId(row.id);
    setNotice('');
    setActionError('');
    try {
      await api.adminDisable(row.id);
      setNotice(`已禁用「${row.displayName}」，其既有会话已清除`);
      setPendingDisable(null);
      // 重新拉列表而不是本地改这一行：禁用是否真的落库、`status` 是否真的变了，
      // 以服务端返回为准。验收第 5 条要求刷新后标记仍在，走同一条路径最稳。
      load();
    } catch (e) {
      // 典型是 `ID-1007`「不能禁用自己的账号」——后端拦住，这里如实显示后端消息。
      // 关闭确认框再显示错误：否则 `dialog::backdrop` 会把错误提示压在下面看不见。
      // 注意用 actionError 而不是 listError：失败不该把整张表换成错误提示。
      setPendingDisable(null);
      setActionError(describeError(e));
    } finally {
      setBusyId(null);
    }
  };

  const create = async () => {
    setFormError('');
    setNotice('');
    setCreating(true);
    try {
      const { id } = await api.adminCreateStaff({
        username: form.username.trim(),
        displayName: form.displayName.trim(),
        email: form.email.trim(),
        password: form.password,
        role: form.role,
        college: form.college.trim() || undefined,
      });
      setNotice(`已创建教职工账号 #${id}（${form.role}），其悬赏积分账户已自动开户`);
      setForm({ ...EMPTY_FORM, role: form.role });
      load();
    } catch (e) {
      setFormError(describeError(e));
    } finally {
      setCreating(false);
    }
  };

  if (loading) return <p className="muted">加载中…</p>;

  if (!isAdmin) {
    return (
      <div className="form-page admin-page">
        <h1>无权访问</h1>
        <p className="muted">
          管理页仅对管理员开放，当前账号角色为 {me ? me.role : '未登录'}。
        </p>
        <p><Link to="/">← 返回问题列表</Link></p>
      </div>
    );
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="form-page admin-page">
      <h1>管理后台</h1>
      {notice && <p className="verified">{notice}</p>}
      {actionError && <p className="error">{actionError}</p>}

      <div className="tabs">
        <button className={verifiedTab ? '' : 'active'} onClick={() => switchTab(false)}>
          待认证
        </button>
        <button className={verifiedTab ? 'active' : ''} onClick={() => switchTab(true)}>
          已认证
        </button>
      </div>

      {listLoading ? (
        <p className="muted">加载中…</p>
      ) : listError ? (
        <p className="error">{listError}</p>
      ) : rows.length === 0 ? (
        <p className="muted">
          {verifiedTab ? '没有已认证的用户。' : '没有待认证的学生。'}
        </p>
      ) : (
        <table className="board">
          <thead>
            <tr>
              <th>学号</th><th>昵称</th><th>学院</th><th>状态</th><th>注册时间</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => {
              const disabled = r.status === 'DISABLED';
              return (
                <tr key={r.id} className={disabled ? 'row-disabled' : undefined}>
                  <td className="muted">{r.maskedUsername}</td>
                  <td>
                    {r.displayName}
                    <span className="role">{ROLE_LABEL[r.role] ?? r.role}</span>
                  </td>
                  <td className="muted">{r.college ?? '—'}</td>
                  <td>
                    {disabled
                      ? <span className="tag-status-off">已禁用</span>
                      : <span className="muted">正常</span>}
                  </td>
                  <td className="muted">{formatTime(r.createdAt)}</td>
                  <td>
                    <div className="actions">
                      {!verifiedTab && !disabled && (
                        <button onClick={() => verify(r)} disabled={busyId === r.id}>
                          {busyId === r.id ? '处理中…' : '认证'}
                        </button>
                      )}
                      {!disabled && (
                        <button onClick={() => setPendingDisable(r)} disabled={busyId === r.id}>
                          禁用
                        </button>
                      )}
                      {disabled && <span className="muted">—</span>}
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}

      {!listLoading && !listError && total > PAGE_SIZE && (
        <div className="toolbar">
          <button onClick={() => setPage(page - 1)} disabled={page <= 1}>上一页</button>
          <span className="muted">
            第 {page} / {totalPages} 页 · 共 {total} 位{verifiedTab ? '已认证用户' : '待认证学生'}
          </span>
          <button onClick={() => setPage(page + 1)} disabled={page >= totalPages}>下一页</button>
        </div>
      )}

      <h2>创建教职工账号</h2>
      <p className="muted">
        学号/工号为 4–20 位字母或数字；密码 8–64 位且须同时含字母与数字；昵称全局唯一。
      </p>
      <label>学号 / 工号
        <input value={form.username} onChange={(e) => setForm({ ...form, username: e.target.value })} />
      </label>
      <label>昵称
        <input maxLength={20} value={form.displayName}
               onChange={(e) => setForm({ ...form, displayName: e.target.value })} />
      </label>
      <label>校园邮箱
        <input value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
      </label>
      <label>初始密码
        <input type="password" value={form.password}
               onChange={(e) => setForm({ ...form, password: e.target.value })} />
      </label>
      <label>角色
        <select value={form.role} onChange={(e) => setForm({ ...form, role: e.target.value as Role })}>
          {STAFF_ROLES.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
        </select>
      </label>
      <label>学院（可选）
        <input maxLength={50} value={form.college}
               onChange={(e) => setForm({ ...form, college: e.target.value })} />
      </label>
      {formError && <p className="error">{formError}</p>}
      <button className="primary" onClick={create} disabled={creating}>
        {creating ? '创建中…' : '创建账号'}
      </button>

      <ConfirmDialog
        open={pendingDisable !== null}
        title="确认禁用账号"
        message={pendingDisable === null ? '' :
          `即将禁用「${pendingDisable.displayName}」（${pendingDisable.maskedUsername}）。\n\n` +
          '禁用后该用户立即下线，已登录的会话会被全部清除，之后无法再登录。\n' +
          '界面上没有「恢复」按钮，如需恢复只能由管理员改数据库。'}
        confirmLabel="确认禁用"
        danger
        busy={busyId !== null}
        onConfirm={() => { if (pendingDisable) void disable(pendingDisable); }}
        onDismiss={() => setPendingDisable(null)}
      />
    </div>
  );
}

/** 后端时间可能是 ISO 串；解析失败时返回占位，避免渲染出 NaN / Invalid Date。 */
function formatTime(value: string): string {
  const t = new Date(value);
  return Number.isNaN(t.getTime()) ? '—' : t.toLocaleString('zh-CN');
}
