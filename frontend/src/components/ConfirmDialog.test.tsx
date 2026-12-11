// @vitest-environment jsdom
import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ConfirmDialog } from './ConfirmDialog';

/**
 * `ConfirmDialog` 的行为测试。
 *
 * <p><b>测什么、不测什么</b>：`<dialog>` 的模态行为（焦点陷阱、`::backdrop`、Esc 分发）
 * jsdom 没有实现，`src/test-setup.ts` 里的桩只模拟 `open` 属性。所以这里不测「是否真的模态」，
 * 只测组件自己的逻辑——文案渲染、按钮回调、`busy` 时两个按钮都禁用、`danger` 切换按钮样式、
 * Esc 时先 `preventDefault` 再走 `onDismiss`。
 *
 * <p><b>`busy` 那组用例的价值</b>：禁用态是防重复提交的唯一手段（后端 `disable` 不幂等，
 * 重复提交会重复清会话）。如果哪天有人把 `disabled={busy}` 删了，这组用例会红。
 */

afterEach(cleanup);

const noop = () => undefined;

describe('ConfirmDialog', () => {
  it('open 为 true 时对话框被打开，并渲染标题与后果说明', () => {
    render(
      <ConfirmDialog
        open
        title="确认禁用账号"
        message={'即将禁用「小明」。\n禁用后立即下线。'}
        onConfirm={noop}
        onDismiss={noop}
      />,
    );

    const dialog = document.querySelector('dialog');
    expect(dialog).not.toBeNull();
    // 打开状态由 effect 里的 showModal() 设置；桩把它映射成 open 属性。
    expect(dialog!.open).toBe(true);
    expect(screen.getByText('确认禁用账号')).toBeDefined();
    expect(screen.getByText(/即将禁用「小明」/)).toBeDefined();
  });

  it('open 为 false 时不打开对话框', () => {
    render(
      <ConfirmDialog open={false} title="确认禁用账号" message="后果" onConfirm={noop} onDismiss={noop} />,
    );

    expect(document.querySelector('dialog')!.open).toBe(false);
  });

  it('从关闭切到打开时补调 showModal（而不是依赖首次渲染）', () => {
    const { rerender } = render(
      <ConfirmDialog open={false} title="标题" message="后果" onConfirm={noop} onDismiss={noop} />,
    );
    const dialog = document.querySelector('dialog')!;
    expect(dialog.open).toBe(false);

    rerender(<ConfirmDialog open title="标题" message="后果" onConfirm={noop} onDismiss={noop} />);
    expect(dialog.open).toBe(true);
  });

  it('从打开切到关闭时调 close', () => {
    const { rerender } = render(
      <ConfirmDialog open title="标题" message="后果" onConfirm={noop} onDismiss={noop} />,
    );
    const dialog = document.querySelector('dialog')!;
    expect(dialog.open).toBe(true);

    rerender(<ConfirmDialog open={false} title="标题" message="后果" onConfirm={noop} onDismiss={noop} />);
    expect(dialog.open).toBe(false);
  });

  it('点确认按钮调用 onConfirm，点取消调用 onDismiss', () => {
    const onConfirm = vi.fn();
    const onDismiss = vi.fn();
    render(
      <ConfirmDialog
        open
        title="标题"
        message="后果"
        confirmLabel="确认禁用"
        cancelLabel="再想想"
        onConfirm={onConfirm}
        onDismiss={onDismiss}
      />,
    );

    screen.getByText('确认禁用').click();
    expect(onConfirm).toHaveBeenCalledTimes(1);
    expect(onDismiss).not.toHaveBeenCalled();

    screen.getByText('再想想').click();
    expect(onDismiss).toHaveBeenCalledTimes(1);
    // 取消不应触发确认——两个回调必须是两条互斥的路径。
    expect(onConfirm).toHaveBeenCalledTimes(1);
  });

  it('confirmLabel 缺省时显示「确定」，cancelLabel 缺省时显示「取消」', () => {
    render(<ConfirmDialog open title="标题" message="后果" onConfirm={noop} onDismiss={noop} />);

    expect(screen.getByText('确定')).toBeDefined();
    expect(screen.getByText('取消')).toBeDefined();
  });

  it('danger 为 true 时确认按钮用危险样式，false 时用主色样式', () => {
    const { rerender } = render(
      <ConfirmDialog open title="标题" message="后果" danger confirmLabel="确认禁用"
                     onConfirm={noop} onDismiss={noop} />,
    );
    expect(screen.getByText('确认禁用').className).toBe('danger');

    rerender(
      <ConfirmDialog open title="标题" message="后果" confirmLabel="确认禁用"
                     onConfirm={noop} onDismiss={noop} />,
    );
    expect(screen.getByText('确认禁用').className).toBe('primary');
  });

  it('busy 为 true 时两个按钮都禁用，确认按钮文案变「处理中…」', () => {
    const onConfirm = vi.fn();
    const onDismiss = vi.fn();
    render(
      <ConfirmDialog
        open busy title="标题" message="后果" confirmLabel="确认禁用" cancelLabel="取消"
        onConfirm={onConfirm} onDismiss={onDismiss}
      />,
    );

    const buttons = document.querySelectorAll('dialog button');
    expect(buttons).toHaveLength(2);
    buttons.forEach((b) => expect((b as HTMLButtonElement).disabled).toBe(true));

    // 文案必须变，否则用户看不出请求已经在路上。
    expect(screen.getByText('处理中…')).toBeDefined();
    expect(screen.queryByText('确认禁用')).toBeNull();

    // 禁用态下点击不该触发任何回调（浏览器不会派发，但这里直接调 click 兜一层）。
    (buttons[0] as HTMLButtonElement).click();
    (buttons[1] as HTMLButtonElement).click();
    expect(onDismiss).not.toHaveBeenCalled();
    expect(onConfirm).not.toHaveBeenCalled();
  });

  it('busy 时按 Esc 不关闭（避免请求途中误关导致看不到结果）', () => {
    const onDismiss = vi.fn();
    render(<ConfirmDialog open busy title="标题" message="后果" onConfirm={noop} onDismiss={onDismiss} />);

    const dialog = document.querySelector('dialog')!;
    // jsdom 不会把 Esc 键自动翻译成 cancel 事件，这里手动派发——
    // 组件监听的是 `onCancel`，等价于浏览器在 Esc 时派发的那个事件。
    const cancel = new Event('cancel', { cancelable: true });
    dialog.dispatchEvent(cancel);

    expect(cancel.defaultPrevented).toBe(true);
    expect(onDismiss).not.toHaveBeenCalled();
  });

  it('非 busy 时按 Esc 先 preventDefault 再调 onDismiss（保证关闭路径唯一）', () => {
    const onDismiss = vi.fn();
    render(<ConfirmDialog open title="标题" message="后果" onConfirm={noop} onDismiss={onDismiss} />);

    const dialog = document.querySelector('dialog')!;
    const cancel = new Event('cancel', { cancelable: true });
    dialog.dispatchEvent(cancel);

    // 关键断言：preventDefault 让浏览器不要自己关，交给 onDismiss 走 React 状态，
    // 否则 pendingDisable 仍是旧值，下次渲染会把对话框又弹回来。
    expect(cancel.defaultPrevented).toBe(true);
    expect(onDismiss).toHaveBeenCalledTimes(1);
  });
});
