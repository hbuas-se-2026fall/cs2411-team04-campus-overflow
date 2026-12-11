import { defineConfig } from 'vitest/config';

/**
 * 测试配置与 `vite.config.ts` 分开，不共用。
 *
 * <p><b>为什么单独一个文件</b>：`vite.config.ts` 里的 `server.proxy` 只为开发期把 `/api`
 * 转到 8080，测试不经过网络，带上它只会让人误以为测试会连后端。分开后两份配置各管一件事，
 * 改开发端口不会牵动测试，反之亦然。
 *
 * <p><b>为什么环境按文件声明而不是全局 `environment: 'jsdom'`</b>：现有 3 个测试文件
 * （`markdown.test.ts` / `unreadCount.test.ts` / `unreadStream.test.ts`）都是纯逻辑，
 * 在 node 下跑更快；只有渲染组件的测试需要 DOM。全局开 jsdom 会让那 56 个用例白白
 * 多付一份 jsdom 启动开销，也会掩盖「这个模块其实不该碰 DOM」的耦合问题。
 * 组件测试在文件首行用 `// @vitest-environment jsdom` 单独声明。
 */
export default defineConfig({
  test: {
    include: ['src/**/*.test.{ts,tsx}'],
    // 默认是 node：纯逻辑测试保持现状，快且无副作用。
    environment: 'node',
    // setup 内部自己判了 `typeof window`，在 node 环境下是空操作。
    setupFiles: ['./src/test-setup.ts'],
  },
});
