import { Marked, type Tokens } from 'marked';
import hljs from 'highlight.js/lib/core';
import java from 'highlight.js/lib/languages/java';
import javascript from 'highlight.js/lib/languages/javascript';
import typescript from 'highlight.js/lib/languages/typescript';
import sql from 'highlight.js/lib/languages/sql';
import bash from 'highlight.js/lib/languages/bash';
import json from 'highlight.js/lib/languages/json';
import xml from 'highlight.js/lib/languages/xml';
import python from 'highlight.js/lib/languages/python';

/**
 * 学生问答站里真正会出现的语言就这几门（数据结构/数据库/操作系统课的代码片段）。
 * 按需注册而不是 `highlight.js` 全量导入：全量是 386 个语言定义、接近 1MB，
 * 只为高亮几段示例代码不值得。新增语言时在这里加一行 import + 一行 registerLanguage。
 */
hljs.registerLanguage('java', java);
hljs.registerLanguage('javascript', javascript);
hljs.registerLanguage('typescript', typescript);
hljs.registerLanguage('sql', sql);
hljs.registerLanguage('bash', bash);
hljs.registerLanguage('json', json);
hljs.registerLanguage('xml', xml);
hljs.registerLanguage('python', python);

/** 只放行这几种协议；其余一律降级成纯文本。 */
const SAFE_PROTOCOLS = new Set(['http:', 'https:', 'mailto:']);

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

/**
 * 解析相对地址用的基地址。
 *
 * <p>它只参与协议判定，**不参与最终输出**——渲染结果里出现的始终是用户写的那个地址。
 * 用一个固定的站内占位地址而不是 `window.location.href`，是为了让这段逻辑能脱离浏览器测：
 * `markdown.test.ts` 在 node 环境下跑，不需要 jsdom 就能覆盖协议白名单。
 */
const RESOLVE_BASE = 'https://campus-overflow.local/';
const BASE_ORIGIN = new URL(RESOLVE_BASE).origin;

/**
 * URL 白名单校验：返回可安全放进 `href`/`src` 的地址，不安全返回 null。
 *
 * <p>为什么不直接用 marked：v18 把 `sanitize` 选项整个删掉了（`sanitize`/`mangle`/`headerIds`/`baseUrl`
 * 在 18 里都不存在），默认 `link` 渲染器只对 href 做 `encodeURI`，实测 `[x](javascript:alert(1))`
 * 与大小写混写的 `JaVaScRiPt:` 都能原样穿透。所以协议判断必须自己写。
 *
 * <p>用 `new URL()` 而不是正则匹配前缀：`java\tscript:`、`jav&#x61;script:` 这类靠插入空白/实体
 * 绕过的写法，正则很难穷举，而 URL 解析器会按 WHATWG 规范先剥离 tab/换行再做规范化，
 * 因此 `java\tscript:` 会统一收敛成 `javascript:` 被拦下。
 *
 * <p>站内路径（`/`、`#` 开头）同样走一次解析并比对 origin，而不是直接放行：
 * `//evil.com/x` 与 `/\evil.com` 这类协议相对写法浏览器会补上当前协议指向外部主机，
 * 光看首字符是 `/` 就放行等于给 UGC 开了一条塞外链的口子。
 */
function safeUrl(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const value = raw.trim();
  if (!value) return null;
  let resolved: URL;
  try {
    resolved = new URL(value, RESOLVE_BASE);
  } catch {
    return null;
  }
  // 以 / 或 # 开头、且解析后仍停在站内 origin 的，才算合法的站内路径/锚点
  if (value.startsWith('/') || value.startsWith('#')) {
    return resolved.origin === BASE_ORIGIN ? value : null;
  }
  return SAFE_PROTOCOLS.has(resolved.protocol.toLowerCase()) ? value : null;
}

const marked = new Marked({
  gfm: true,
  renderer: {
    /**
     * 原始 HTML：按字面量转义显示，绝不当 HTML 输出。
     *
     * <p>marked 默认的 `html({ text })` 是 `return text`，原样输出，`<script>alert(1)</script>`
     * 与 `<img src=x onerror=...>` 都能直接穿透。这里转义而不是丢弃，是因为用户看到自己的
     * `<div>` 变成一行字，比它凭空消失更容易理解「原始 HTML 不被支持」。
     *
     * <p>为什么不用 DOMPurify：卡面限定新增依赖不超过 2 个（marked + highlight.js 已占满），
     * 而「不放行原始 HTML」这一条用转义就能达成，不需要再引一个净化库。
     */
    html({ text }: Tokens.HTML | Tokens.Tag) {
      return escapeHtml(text);
    },

    /** 代码块：命中已注册语言时交给 highlight.js 出带 `.hljs-*` 的 HTML，否则原样转义。 */
    code({ text, lang, escaped }: Tokens.Code) {
      const language = (lang ?? '').trim().split(/\s+/)[0].toLowerCase();
      const known = language !== '' && hljs.getLanguage(language) !== undefined;
      // escaped 为真说明分帧器已转义过，再交给 hljs 会把 `&lt;` 当源码重复处理
      if (escaped) {
        return `<pre><code class="language-${escapeHtml(language)}">${text}</code></pre>\n`;
      }
      const body = known ? hljs.highlight(text, { language, ignoreIllegals: true }).value : escapeHtml(text);
      const classes = known ? ` class="hljs language-${escapeHtml(language)}"` : '';
      return `<pre><code${classes}>${body}${body.endsWith('\n') ? '' : '\n'}</code></pre>\n`;
    },

    link({ href, title, text, tokens, autolink }: Tokens.Link) {
      const inner = autolink ? escapeHtml(text) : this.parser.parseInline(tokens);
      const safe = safeUrl(href);
      // 危险协议降级成纯文本：链接的文字还在、只是点不动，用户能看出这里原本有个链接
      if (safe === null) return inner;
      const titleAttr = title ? ` title="${escapeHtml(title)}"` : '';
      // rel 三个值各有用途：nofollow 告诉搜索引擎别把这些 UGC 链接当推荐；
      // noopener 防 window.opener 劫持（以后若加 target=_blank 就已经是安全的）；
      // ugc 是 Google 对用户生成内容的标记，站内链接同样带上不会有副作用。
      return `<a href="${escapeHtml(safe)}" rel="nofollow noopener ugc"${titleAttr}>${inner}</a>`;
    },

    image({ href, title, text }: Tokens.Image) {
      const safe = safeUrl(href);
      if (safe === null) return escapeHtml(text);
      const titleAttr = title ? ` title="${escapeHtml(title)}"` : '';
      return `<img src="${escapeHtml(safe)}" alt="${escapeHtml(text)}"${titleAttr}>`;
    },
  },
});

/** 把 Markdown 源文渲染成可直接塞进 `dangerouslySetInnerHTML` 的安全 HTML。 */
export function renderMarkdown(source: string): string {
  if (!source.trim()) return '';
  return marked.parse(source, { async: false });
}

/** 从 `<code class="language-java">` 里取出语言名；语言也可能写在父级 `<pre>` 的 class 上。 */
function languageOf(block: HTMLElement): string | undefined {
  const classes = `${block.className} ${block.parentElement?.className ?? ''}`;
  return /language-([\w+#-]+)/.exec(classes)?.[1]?.toLowerCase();
}

/**
 * 对容器里所有代码块跑一次高亮。
 *
 * <p>详情页的正文 HTML 由后端 commonmark + OWASP Sanitizer 渲染好，里面的 `<pre><code class="language-x">`
 * 已经是原文，只差着色这一步，所以这里直接改 DOM，不走 React。
 *
 * <p>**幂等**：开发模式下 `React.StrictMode` 会让 effect 跑两次。hljs 自己会用 `dataset.highlighted`
 * 挡住重复执行（只打一条 console.log），但第二次仍会打日志噪音，所以这里先自己判断一次。
 */
export function highlightCodeBlocks(root: ParentNode): void {
  root.querySelectorAll<HTMLElement>('pre code').forEach((block) => {
    if (block.dataset.highlighted === 'yes') return;
    const language = languageOf(block);
    // 语言未注册时 highlightElement 会 warn「Could not find the language」再原样返回，跳过它免得刷屏
    if (!language || hljs.getLanguage(language) === undefined) return;
    hljs.highlightElement(block);
  });
}
