import { useEffect, useRef } from 'react';

/**
 * 二次确认对话框。
 *
 * <p><b>为什么不用 {@code window.confirm}</b>：原生对话框由浏览器进程绘制，不在页面 DOM 里，
 * 因此（1）截图工具拍不到它，验收要求的「确认框截图」无法取证；（2）无法承载多行后果说明与
 * 「禁用」这类危险操作的红按钮；（3）无法被自动化测试查询。这里用原生 {@code <dialog>} 元素，
 * 既能保留焦点陷阱、Esc 关闭、`::backdrop` 遮罩这些原生行为，又完全在 DOM 里。
 *
 * <p>Esc 键走的是 `cancel` 事件，默认行为会直接关闭对话框——那样会绕过 `onDismiss`，
 * 让调用方以为「用户还在确认中」。所以这里 `preventDefault` 后自己调 `onDismiss`，
 * 保证关闭路径只有一条。
 */
interface ConfirmDialogProps {
  open: boolean;
  title: string;
  /** 后果说明，允许用 `\n` 分行（CSS 里是 `white-space: pre-line`）。 */
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  /** 危险操作用红色确认按钮。 */
  danger?: boolean;
  /** 请求进行中：两个按钮都禁用，避免重复提交。 */
  busy?: boolean;
  onConfirm: () => void;
  onDismiss: () => void;
}

export function ConfirmDialog({
  open, title, message, confirmLabel = '确定', cancelLabel = '取消',
  danger = false, busy = false, onConfirm, onDismiss,
}: ConfirmDialogProps) {
  const ref = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (open && !el.open) el.showModal();
    else if (!open && el.open) el.close();
  }, [open]);

  return (
    <dialog
      ref={ref}
      className="confirm-dialog"
      onCancel={(e) => { e.preventDefault(); if (!busy) onDismiss(); }}
    >
      <h2>{title}</h2>
      <p className="confirm-dialog-message">{message}</p>
      <div className="confirm-dialog-actions">
        <button onClick={onDismiss} disabled={busy}>{cancelLabel}</button>
        <button className={danger ? 'danger' : 'primary'} onClick={onConfirm} disabled={busy}>
          {busy ? '处理中…' : confirmLabel}
        </button>
      </div>
    </dialog>
  );
}
