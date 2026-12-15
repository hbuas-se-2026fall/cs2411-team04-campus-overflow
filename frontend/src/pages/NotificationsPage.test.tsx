// @vitest-environment jsdom
import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Notification } from '../types';

/**
 * `NotificationsPage` 的单条已读行为测试（#113）。
 *
 * <p>和前端的 AdminPage 测试一样，这里 mock 掉 `../api` 这一层 fetch 包装，
 * 只验证页面自己负责的三件事：未读/已读的渲染差异、成功后的 readOne + reload + 广播、
 * 失败时显示后端消息且不广播。
 */
const mockNotify = vi.hoisted(() => vi.fn());

vi.mock('../unreadBus', () => ({
  notifyUnreadChanged: mockNotify,
}));

const mockApi = vi.hoisted(() => ({
  notifications: vi.fn(),
  readOne: vi.fn(),
  readAll: vi.fn(),
  deleteNotification: vi.fn(),
}));

vi.mock('../api', async () => {
  // 保留真实 ApiError / describeError，失败文案分支要靠它们
  const actual = await vi.importActual<typeof import('../api')>('../api');
  return { ...actual, api: mockApi };
});

import { NotificationsPage } from './NotificationsPage';
import { ApiError } from '../api';

const UNREAD: Notification = {
  id: 1, type: 'ANSWER_RECEIVED', title: '你的问题有了新回答',
  link: '/questions/1', read: false, createdAt: '2026-12-12T10:00:00Z',
};

const READ: Notification = {
  ...UNREAD, id: 2, title: '旧通知', read: true, createdAt: '2026-12-11T10:00:00Z',
};

function pageOf(items: Notification[]) {
  return { items, total: items.length, page: 1, size: 20 };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <NotificationsPage />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  mockApi.notifications.mockResolvedValue(pageOf([UNREAD, READ]));
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('NotificationsPage 单条已读', () => {
  it('只给未读通知显示「标记已读」，已读条目是 muted 且只有删除按钮', async () => {
    renderPage();

    expect(await screen.findByText('你的问题有了新回答')).toBeDefined();
    expect(screen.getAllByRole('button', { name: '标记已读' })).toHaveLength(1);

    const readItem = screen.getByText('旧通知').closest('li')!;
    expect(readItem.className).toBe('muted');
    expect(readItem.querySelectorAll('button')).toHaveLength(1);
    expect(readItem.querySelector('button')!.textContent).toContain('删除');
  });

  it('点击后调用 readOne、广播 unreadChanged，并重新拉取列表（按钮消失）', async () => {
    mockApi.readOne.mockResolvedValue(undefined);
    mockApi.notifications
      .mockResolvedValueOnce(pageOf([UNREAD, READ]))
      .mockResolvedValueOnce(pageOf([{ ...UNREAD, read: true }, READ]));
    renderPage();

    await screen.findByText('你的问题有了新回答');
    screen.getByRole('button', { name: '标记已读' }).click();

    await waitFor(() => expect(mockApi.readOne).toHaveBeenCalledWith(1));
    await waitFor(() => expect(mockNotify).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.queryByRole('button', { name: '标记已读' })).toBeNull());
    expect(await screen.findByText('已标记为已读')).toBeDefined();
    expect(mockApi.notifications).toHaveBeenCalledTimes(2);
  });

  it('失败时显示 describeError 文案，且不广播 unreadChanged', async () => {
    mockApi.readOne.mockRejectedValue(new ApiError(500, 'SYS-000', '标记失败了'));
    renderPage();

    await screen.findByText('你的问题有了新回答');
    screen.getByRole('button', { name: '标记已读' }).click();

    expect(await screen.findByText('标记失败了')).toBeDefined();
    expect(mockNotify).not.toHaveBeenCalled();
  });

  it('删除未读通知：确认后调用 deleteNotification、广播并刷新列表', async () => {
    mockApi.deleteNotification.mockResolvedValue(undefined);
    mockApi.notifications
      .mockResolvedValueOnce(pageOf([UNREAD, READ]))
      .mockResolvedValueOnce(pageOf([READ]));
    renderPage();

    await screen.findByText('你的问题有了新回答');
    // 第一条未读通知的「删除」；已读那行也有删除按钮，所以取第一个
    screen.getAllByRole('button', { name: '删除' })[0].click();

    const dialog = await screen.findByRole('dialog');
    within(dialog).getByRole('button', { name: '删除' }).click();

    await waitFor(() => expect(mockApi.deleteNotification).toHaveBeenCalledWith(1));
    await waitFor(() => expect(mockNotify).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(screen.queryByText('你的问题有了新回答')).toBeNull());
    expect(await screen.findByText('已删除通知')).toBeDefined();
  });
});
