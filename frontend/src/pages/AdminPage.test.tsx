// @vitest-environment jsdom
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AdminUserRow, Me } from '../types';

/**
 * `AdminPage` 的行为测试。
 *
 * <p><b>为什么用 `vi.mock` 而不是 MSW / 真后端</b>：这个仓库的前端测试不连网络
 * （`vitest.config.ts` 里连 `server.proxy` 都没带）。`api.ts` 的每个方法都是一层
 * `fetch` 包装，用 `vi.mock('../api')` 替换掉整层，测的就是 `AdminPage` 自己的
 * 状态流转：加载 → 渲染 → 点按钮 → 请求 → 重新拉列表 / 显示错误。
 *
 * <p><b>`useAuth` 为什么也要 mock</b>：它内部会调 `api.csrf()` + `api.me()`，
 * 而 `AdminPage` 只用到 `me.role` 和 `loading` 两个值。真起一个 `AuthProvider`
 * 等于把 Auth 的异步逻辑也拖进来，失败时很难分清是页面坏了还是 provider 坏了。
 * 直接给定一个确定的上下文，测试只对 `AdminPage` 负责。
 *
 * <p><b>本文件钉住的 3 个真实缺陷</b>（都是实现期踩出来的，见交付记录）：
 * 1. `listError` 与 `actionError` 必须分开——禁用自己失败（`ID-1007`）时整张表不能被顶掉；
 * 2. 禁用成功必须重新拉列表而不是本地改行——否则刷新后标记会丢；
 * 3. 切 tab 必须把页码打回第 1 页。
 */

const mockAuth = vi.hoisted(() => ({
  me: null as Me | null,
  loading: false,
}));

vi.mock('../auth', () => ({
  useAuth: () => ({ ...mockAuth, login: vi.fn(), logout: vi.fn(), refresh: vi.fn() }),
}));

const mockApi = vi.hoisted(() => ({
  adminUsers: vi.fn(),
  adminVerify: vi.fn(),
  adminDisable: vi.fn(),
  adminCreateStaff: vi.fn(),
}));

vi.mock('../api', async () => {
  // 保留真实的 ApiError / describeError：错误文案的分支逻辑要靠它们才测得准。
  const actual = await vi.importActual<typeof import('../api')>('../api');
  return { ...actual, api: mockApi };
});

// 必须在 mock 之后 import：ESM 的 import 会被提升，但 vi.mock 由 vitest 转译时也会提升，
// 两者顺序由 vitest 保证，这里放在后面只是为了让人读起来顺序自然。
import { AdminPage } from './AdminPage';
import { ApiError } from '../api';

const ADMIN: Me = {
  id: 1, username: 'admin01', displayName: '管理员', email: 'a@x.edu', role: 'ADMIN',
  verified: true, courses: [],
};

function row(overrides: Partial<AdminUserRow> = {}): AdminUserRow {
  return {
    id: 10, maskedUsername: '2023****01', displayName: '小明同学', role: 'STUDENT',
    verified: false, college: '计算机学院', className: undefined,
    createdAt: '2026-09-01T08:00:00Z', status: 'ACTIVE', ...overrides,
  };
}

function pageOf(items: AdminUserRow[], total = items.length) {
  return { items, total, page: 1, size: 20 };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <AdminPage />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  mockAuth.me = ADMIN;
  mockAuth.loading = false;
  mockApi.adminUsers.mockResolvedValue(pageOf([row()]));
});

afterEach(cleanup);

describe('AdminPage 权限与加载', () => {
  it('非管理员看到「无权访问」，且不发起列表请求', async () => {
    mockAuth.me = { ...ADMIN, role: 'STUDENT' };
    renderPage();

    expect(await screen.findByText('无权访问')).toBeDefined();
    expect(mockApi.adminUsers).not.toHaveBeenCalled();
  });

  it('auth 仍在加载时不渲染表格，也不请求列表', () => {
    // 必须同时把 me 设成 null：真实 `AuthProvider` 里 `loading === true` 只出现在
    // 首屏（`me` 初值就是 null），`loading=false` 与 `me` 赋值在同一个 finally 前后落地。
    // 只改 loading 而留着 me=ADMIN 是个不可能出现的状态，那样测出来的结论没有意义。
    mockAuth.loading = true;
    mockAuth.me = null;
    renderPage();

    expect(screen.getByText('加载中…')).toBeDefined();
    expect(mockApi.adminUsers).not.toHaveBeenCalled();
  });

  it('管理员默认拉「待认证」列表（verified=false）', async () => {
    renderPage();

    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledWith(false, 1, 20));
    expect(await screen.findByText('小明同学')).toBeDefined();
  });

  it('列表拉取失败时把错误显示出来（这时允许替换表格）', async () => {
    mockApi.adminUsers.mockRejectedValue(new ApiError(500, 'SYS-000', '服务器开小差了'));
    renderPage();

    expect(await screen.findByText('服务器开小差了')).toBeDefined();
    expect(screen.queryByRole('table')).toBeNull();
  });
});

describe('AdminPage tab 切换', () => {
  it('切到「已认证」后用 verified=true 重新请求，并把页码打回第 1 页', async () => {
    mockApi.adminUsers.mockResolvedValue(pageOf([row()], 100));
    renderPage();

    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledWith(false, 1, 20));

    // 先翻到第 2 页，制造「页码不是 1」的前置条件
    await screen.findByText('小明同学');
    screen.getByText('下一页').click();
    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledWith(false, 2, 20));

    // 再切 tab：必须回到第 1 页，否则会带着第 2 页去查另一个列表，容易落在空页
    screen.getByText('已认证').click();
    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledWith(true, 1, 20));

    // 切 tab 后不该再出现 (true, 2, 20)
    expect(mockApi.adminUsers).not.toHaveBeenCalledWith(true, 2, 20);
  });

  it('点当前已选中的 tab 不重复请求', async () => {
    renderPage();
    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledTimes(1));

    screen.getByText('待认证').click();
    // 给 React 一个 tick，确认没有多余请求发出
    await Promise.resolve();
    expect(mockApi.adminUsers).toHaveBeenCalledTimes(1);
  });
});

describe('AdminPage 禁用流程', () => {
  it('点「禁用」只弹确认框，不发请求（真正的请求在确认后）', async () => {
    renderPage();
    await screen.findByText('小明同学');

    screen.getByText('禁用').click();

    // 确认框出现
    expect(await screen.findByText('确认禁用账号')).toBeDefined();
    // 关键：此时还没有任何 disable 请求
    expect(mockApi.adminDisable).not.toHaveBeenCalled();
  });

  it('确认框文案写明「立即下线」与「无法登录」两个后果', async () => {
    renderPage();
    await screen.findByText('小明同学');
    screen.getByText('禁用').click();

    const message = await screen.findByText(/即将禁用「小明同学」/);
    expect(message.textContent).toContain('立即下线');
    expect(message.textContent).toContain('无法再登录');
    // 卡面第 2 条要求「文案明确说明后果」，其中「不可恢复」是管理员最容易忽略的一条
    expect(message.textContent).toContain('没有「恢复」按钮');
  });

  it('确认后调用 adminDisable，并重新拉列表（而不是本地改行）', async () => {
    mockApi.adminDisable.mockResolvedValue(undefined);
    renderPage();
    await screen.findByText('小明同学');
    const before = mockApi.adminUsers.mock.calls.length;

    screen.getByText('禁用').click();
    await screen.findByText('确认禁用账号');
    screen.getByText('确认禁用').click();

    await waitFor(() => expect(mockApi.adminDisable).toHaveBeenCalledWith(10));
    // 重新拉列表是「刷新后标记仍在」的唯一可靠路径
    await waitFor(() => expect(mockApi.adminUsers.mock.calls.length).toBeGreaterThan(before));
    expect(await screen.findByText(/已禁用「小明同学」/)).toBeDefined();
  });

  it('禁用失败（ID-1007 禁用自己）时显示后端消息，且表格不被顶掉', async () => {
    mockApi.adminDisable.mockRejectedValue(new ApiError(403, 'ID-1007', '不能禁用自己的账号'));
    renderPage();
    await screen.findByText('小明同学');

    screen.getByText('禁用').click();
    await screen.findByText('确认禁用账号');
    screen.getByText('确认禁用').click();

    expect(await screen.findByText('不能禁用自己的账号')).toBeDefined();
    // 核心断言：这是实现期修掉的那个缺陷——错误提示不能替换表格
    expect(screen.getByText('小明同学')).toBeDefined();
    expect(screen.getByRole('table')).toBeDefined();
    // 失败时确认框要关掉，否则 backdrop 会把错误提示压在下面看不见
    expect(document.querySelector('dialog')!.open).toBe(false);
  });

  it('取消确认框不发请求，且不再弹回来', async () => {
    renderPage();
    await screen.findByText('小明同学');

    screen.getByText('禁用').click();
    await screen.findByText('确认禁用账号');
    screen.getByText('取消').click();

    await waitFor(() => expect(document.querySelector('dialog')!.open).toBe(false));
    expect(mockApi.adminDisable).not.toHaveBeenCalled();
    // 取消后表格照常在，没有任何副作用需要回滚
    expect(screen.getByText('小明同学')).toBeDefined();
  });
});

describe('AdminPage 已禁用用户的渲染', () => {
  it('status 为 DISABLED 的行显示「已禁用」徽章、加灰样式、不显示禁用按钮', async () => {
    mockApi.adminUsers.mockResolvedValue(pageOf([row({ status: 'DISABLED' })]));
    renderPage();

    expect(await screen.findByText('已禁用')).toBeDefined();
    // 已禁用的人不该再出现「禁用」按钮（后端不幂等，重复点没有意义）
    expect(screen.queryByText('禁用')).toBeNull();

    const tr = screen.getByText('小明同学').closest('tr')!;
    expect(tr.className).toBe('row-disabled');
  });

  it('status 为 ACTIVE 的行显示「正常」，且「禁用」按钮可用', async () => {
    renderPage();
    await screen.findByText('小明同学');

    expect(screen.getByText('正常')).toBeDefined();
    const btn = screen.getByText('禁用') as HTMLButtonElement;
    expect(btn.disabled).toBe(false);
  });

  it('「待认证」tab 下 ACTIVE 行同时有「认证」与「禁用」；「已认证」tab 下只有「禁用」', async () => {
    renderPage();
    await screen.findByText('小明同学');
    expect(screen.getByText('认证')).toBeDefined();
    expect(screen.getByText('禁用')).toBeDefined();

    mockApi.adminUsers.mockResolvedValue(pageOf([row({ verified: true })]));
    screen.getByText('已认证').click();

    await waitFor(() => expect(mockApi.adminUsers).toHaveBeenCalledWith(true, 1, 20));
    // 已认证用户不该再出现「认证」按钮
    await waitFor(() => expect(screen.queryByText('认证')).toBeNull());
    expect(screen.getByText('禁用')).toBeDefined();
  });
});

describe('AdminPage 认证流程', () => {
  it('认证成功后显示提示并重新拉列表', async () => {
    mockApi.adminVerify.mockResolvedValue(undefined);
    renderPage();
    await screen.findByText('小明同学');
    const before = mockApi.adminUsers.mock.calls.length;

    screen.getByText('认证').click();

    await waitFor(() => expect(mockApi.adminVerify).toHaveBeenCalledWith(10));
    expect(await screen.findByText(/已认证「小明同学」/)).toBeDefined();
    await waitFor(() => expect(mockApi.adminUsers.mock.calls.length).toBeGreaterThan(before));
  });

  it('认证失败时显示错误但表格保留（与禁用失败同一套处理）', async () => {
    mockApi.adminVerify.mockRejectedValue(new ApiError(500, 'SYS-000', '认证失败了'));
    renderPage();
    await screen.findByText('小明同学');

    screen.getByText('认证').click();

    expect(await screen.findByText('认证失败了')).toBeDefined();
    expect(screen.getByRole('table')).toBeDefined();
  });
});

describe('AdminPage 分页', () => {
  it('总数不超过一页时不渲染分页条', async () => {
    mockApi.adminUsers.mockResolvedValue(pageOf([row()], 5));
    renderPage();
    await screen.findByText('小明同学');

    expect(screen.queryByText('下一页')).toBeNull();
  });

  it('超过一页时渲染分页条，第 1 页的「上一页」禁用', async () => {
    mockApi.adminUsers.mockResolvedValue(pageOf([row()], 45));
    renderPage();
    await screen.findByText('小明同学');

    const prev = screen.getByText('上一页') as HTMLButtonElement;
    expect(prev.disabled).toBe(true);
    expect((screen.getByText('下一页') as HTMLButtonElement).disabled).toBe(false);
    expect(screen.getByText(/第 1 \/ 3 页/)).toBeDefined();
  });
});
