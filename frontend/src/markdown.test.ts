import { describe, expect, it } from 'vitest';
import { renderMarkdown } from './markdown';

/**
 * 安全回归测试。
 *
 * <p>`renderMarkdown` 的产物会直接进 `dangerouslySetInnerHTML`，这里的 renderer 白名单是
 * 前端唯一的一道 XSS 边界。以前的验证方式是把 `markdown.ts` 用 esbuild 打出来再手工跑脚本，
 * 脚本没进仓库、CI 也不会跑——谁改一行 `SAFE_PROTOCOLS` 都没人拦。所以落到这里。
 *
 * <p>不需要 jsdom：`markdown.ts` 的协议判定用固定的 `RESOLVE_BASE` 锚定，不读
 * `window.location`（见该文件里 `RESOLVE_BASE` 的注释），因此纯 node 环境即可跑。
 */

/** 断言渲染结果**不含**某个危险片段。 */
function expectAbsent(html: string, forbidden: RegExp) {
  expect(html).not.toMatch(forbidden);
}

describe('原始 HTML 永远不被当成 HTML 输出', () => {
  it('script 标签被转义成文本', () => {
    const html = renderMarkdown("<script>alert('xss')</script>");
    expect(html).toContain('&lt;script&gt;');
    expectAbsent(html, /<script/);
  });

  it('img onerror 被整体转义，不产生 img 元素', () => {
    const html = renderMarkdown('<img src=x onerror=alert(1)>');
    expect(html).toContain('&lt;img');
    expectAbsent(html, /<img/);
  });

  it('内联事件处理器不会以属性形式出现', () => {
    const html = renderMarkdown('<div onclick="alert(1)">click</div>');
    // 注意断言的是「没有真的 div 元素」而不是「不含 onclick= 这几个字符」：
    // 转义后的文本里当然还有 onclick=（`&lt;div onclick=&quot;...`），那是安全的字面量
    expectAbsent(html, /<div/i);
    expect(html).toContain('&lt;div');
    expect(html).toContain('click');
  });

  it('iframe 等被 OWASP 策略排除的元素同样只是文本', () => {
    const html = renderMarkdown('<iframe src="https://evil.example"></iframe>');
    expectAbsent(html, /<iframe/i);
  });
});

describe('链接协议白名单', () => {
  it('javascript: 链接降级为纯文本，不产生 a 标签', () => {
    const html = renderMarkdown('[bad](javascript:alert(1))');
    expect(html).toContain('bad');
    expectAbsent(html, /href=/);
    expectAbsent(html, /javascript:/i);
  });

  it('大小写混写的 JaVaScRiPt: 同样被拦下', () => {
    const html = renderMarkdown('[bad](JaVaScRiPt:alert(1))');
    expectAbsent(html, /href=/);
    expectAbsent(html, /javascript:/i);
  });

  it('带制表符的 java<TAB>script: 被 WHATWG 解析器规范化后拦下', () => {
    const html = renderMarkdown('[bad](java\tscript:alert(1))');
    expectAbsent(html, /href=/);
  });

  it('带前导空白与换行的变体同样拦下', () => {
    const html = renderMarkdown('[bad](  javascript:alert(1))');
    expectAbsent(html, /href=/);
  });

  it('data: 协议被拦下', () => {
    const html = renderMarkdown('[bad](data:text/html,<script>alert(1)</script>)');
    expectAbsent(html, /href=/);
  });

  it('vbscript: 被拦下', () => {
    const html = renderMarkdown('[bad](vbscript:msgbox(1))');
    expectAbsent(html, /href=/);
  });

  it('http/https 正常放行', () => {
    expect(renderMarkdown('[ok](https://example.com)')).toContain('href="https://example.com"');
    expect(renderMarkdown('[ok](http://example.com)')).toContain('href="http://example.com"');
  });

  it('mailto: 正常放行', () => {
    expect(renderMarkdown('[mail](mailto:a@b.com)')).toContain('href="mailto:a@b.com"');
  });

  it('站内绝对路径正常放行', () => {
    expect(renderMarkdown('[r](/questions/1)')).toContain('href="/questions/1"');
  });

  it('哈希锚点正常放行', () => {
    expect(renderMarkdown('[a](#answer-3)')).toContain('href="#answer-3"');
  });

  it('协议相对地址 //evil.com 被拦下（不是 XSS，但能借此塞外链）', () => {
    const html = renderMarkdown('[e](//evil.example/x)');
    expectAbsent(html, /href=/);
    expect(html).toContain('e');
  });

  it('反斜杠变体 /\\evil.com 同样被拦下', () => {
    const html = renderMarkdown('[e](/\evil.example/x)');
    expectAbsent(html, /href="\/\//);
  });

  it('UGC 链接带 rel 属性', () => {
    const html = renderMarkdown('[ok](https://example.com)');
    expect(html).toContain('rel="nofollow noopener ugc"');
  });
});

describe('图片协议白名单', () => {
  it('javascript: 图片降级为 alt 文本，不产生 img', () => {
    const html = renderMarkdown('![i](javascript:alert(1))');
    expect(html).toContain('i');
    expectAbsent(html, /<img/);
  });

  it('data: 图片被拦下', () => {
    const html = renderMarkdown('![i](data:image/svg+xml,<svg onload=alert(1)>)');
    expectAbsent(html, /<img/);
  });

  it('https 图片正常放行', () => {
    const html = renderMarkdown('![i](https://example.com/a.png)');
    expect(html).toContain('<img src="https://example.com/a.png"');
  });
});

describe('正常 Markdown 语法', () => {
  it('粗体', () => {
    expect(renderMarkdown('**粗体**')).toContain('<strong>粗体</strong>');
  });

  it('行内代码', () => {
    expect(renderMarkdown('`code`')).toContain('<code>code</code>');
  });

  it('代码块保留语言标记供后续高亮', () => {
    const html = renderMarkdown('```java\nint a = 1;\n```');
    expect(html).toContain('language-java');
    expect(html).toContain('<pre><code');
  });

  it('已注册语言在预览阶段就产出 hljs 着色 span', () => {
    const html = renderMarkdown('```java\npublic class A {}\n```');
    expect(html).toContain('hljs-keyword');
  });

  it('未注册语言只转义不着色，内容不丢', () => {
    const html = renderMarkdown('```unknownlang\n<not> & "quoted"\n```');
    expect(html).toContain('&lt;not&gt;');
    expectAbsent(html, /hljs-/);
  });

  it('代码块里的尖括号被转义', () => {
    const html = renderMarkdown('```\n<script>alert(1)</script>\n```');
    expectAbsent(html, /<script/);
  });

  it('删除线（gfm）', () => {
    expect(renderMarkdown('~~删~~')).toContain('<del>删</del>');
  });

  it('表格', () => {
    const html = renderMarkdown('| a | b |\n| --- | --- |\n| 1 | 2 |');
    expect(html).toContain('<table>');
    expect(html).toContain('<td>1</td>');
  });

  it('空输入返回空串', () => {
    expect(renderMarkdown('')).toBe('');
    expect(renderMarkdown('   \n  ')).toBe('');
  });
});
