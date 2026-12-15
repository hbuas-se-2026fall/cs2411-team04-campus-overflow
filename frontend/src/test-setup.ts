/**
 * 组件测试的全局准备。
 *
 * <p><b>为什么需要这个桩</b>：jsdom（实测 25.0.1 与 31.2.0 都一样）只实现了 `HTMLDialogElement`
 * 这个构造函数，`showModal()` / `close()` 两个方法<b>根本不存在</b>——
 * `node_modules/jsdom/lib/jsdom/living/nodes/HTMLDialogElement-impl.js` 的整个文件体只有一行
 * `class HTMLDialogElementImpl extends HTMLElementImpl { }`。`ConfirmDialog` 在 effect 里调
 * `el.showModal()`，不补桩会直接 `TypeError: el.showModal is not a function`。
 *
 * <p><b>桩的边界（重要，别把它当成被测行为）</b>：这里只模拟「`open` 属性跟着方法变」这一条语义。
 * 真实浏览器的焦点陷阱、`::backdrop`、顶层图层、Esc 键分发都不在 jsdom 里，也补不出来。
 * 所以本仓库的组件测试<b>不测</b>「对话框是否真的模态」「焦点是否被锁住」——那类结论靠
 * `T5-06` 交付记录里的真实浏览器截图取证。测试只钉住应用逻辑：按钮回调、禁用态、文案、条件渲染。
 *
 * <p><b>为什么文件顶部要判 `typeof window`</b>：本文件挂在 `vitest.config.ts` 的 `setupFiles` 上，
 * 对<b>所有</b>测试文件生效，而其中 3 个纯逻辑测试跑在 node 环境（没有 `window`）。
 * 不判环境会在 node 下直接 `ReferenceError: window is not defined`，把本来无关的测试带崩。
 */
function installDialogPolyfill(): void {
  if (typeof window === 'undefined') return;

  const proto = window.HTMLDialogElement?.prototype;
  // 将来某个 jsdom 版本补上原生实现时，这里自动让路，不覆盖原生行为。
  if (!proto || typeof proto.showModal === 'function') return;

  proto.showModal = function showModal(this: HTMLDialogElement) {
    this.open = true;
  };
  proto.show = function show(this: HTMLDialogElement) {
    this.open = true;
  };
  proto.close = function close(this: HTMLDialogElement) {
    this.open = false;
    // 真实浏览器关闭后确实会派发 `close`。`ConfirmDialog` 目前没监听它，
    // 但补上可以避免以后有人加了监听却在测试里永远等不到事件。
    this.dispatchEvent(new Event('close'));
  };
}

installDialogPolyfill();
