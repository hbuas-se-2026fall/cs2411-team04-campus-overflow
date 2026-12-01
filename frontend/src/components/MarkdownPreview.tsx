import { useMemo } from 'react';
import { renderMarkdown } from '../markdown';

/**
 * Markdown 实时预览面板。
 *
 * <p>渲染出的 HTML 已经过本项目的 `renderMarkdown` 处理：原始 HTML 被转义、链接与图片走协议白名单、
 * 代码块由 highlight.js 着色。因此这里可以安全地 `dangerouslySetInnerHTML`——与详情页正文不同，
 * 那是后端 commonmark + OWASP Sanitizer 渲染后直接下发的，两者都不把用户输入当 HTML 信任。
 */
export function MarkdownPreview({ source, empty }: { source: string; empty: string }) {
  const html = useMemo(() => renderMarkdown(source), [source]);
  if (!html.trim()) return <p className="muted">{empty}</p>;
  return <div className="markdown-body" dangerouslySetInnerHTML={{ __html: html }} />;
}
