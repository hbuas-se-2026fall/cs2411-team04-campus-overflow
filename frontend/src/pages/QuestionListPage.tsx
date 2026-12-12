import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api, describeError } from '../api';
import { useAuth } from '../auth';
import { ErrorState } from '../components/ErrorState';
import { EmptyState } from '../components/EmptyState';
import { SkeletonList } from '../components/Skeleton';
import type { Page, QuestionSummary, SearchResult } from '../types';

/** 每页条数默认值与上下界，与后端 `PageRequest`（`MAX_SIZE = 50`）保持一致。 */
const DEFAULT_SIZE = 20;
const MAX_SIZE = 50;

/**
 * 页码上限。
 *
 * <p>`size` 有 50 的硬上限，`page` 却没有天然的，`?page=999999999` 会先被原样发到后端算一次
 * 巨大的 offset 再被越界纠正回来——那一次请求是白花的。给个够用的上界（每页 20 条时已是 20 万条数据），
 * 超出的直接夹到上界，请求仍然合法但不会离谱。
 */
const MAX_PAGE = 10_000;

/** 搜索输入的防抖间隔（毫秒）。见下方 `debouncedKeyword` 的说明。 */
const SEARCH_DEBOUNCE_MS = 300;

/**
 * 从 URL 里读一个正整数，缺失或非法时退回默认值。
 *
 * <p>URL 是用户可直接编辑的输入源，`?page=abc`、`?page=-3`、`?size=9999` 都必须夹到合法范围，
 * 否则要么请求打出 400，要么一次拉回几百条。
 */
function positiveInt(raw: string | null, fallback: number, max = Number.MAX_SAFE_INTEGER): number {
  const value = Number(raw);
  if (!Number.isFinite(value) || value < 1) return fallback;
  return Math.min(Math.floor(value), max);
}

export function QuestionListPage() {
  const { me } = useAuth();
  // page 与 size 放 URL（#63 卡面要求）：刷新、分享链接、浏览器前进后退都能复原同一页
  const [searchParams, setSearchParams] = useSearchParams();
  const page = positiveInt(searchParams.get('page'), 1, MAX_PAGE);
  const size = positiveInt(searchParams.get('size'), DEFAULT_SIZE, MAX_SIZE);

  const [data, setData] = useState<Page<QuestionSummary | SearchResult> | null>(null);
  const [tags, setTags] = useState<{ name: string; questionCount: number }[]>([]);
  const [keyword, setKeyword] = useState('');
  // 真正参与请求的关键词。输入框每敲一下只改 keyword，300ms 后才同步到这里触发请求：
  // 否则打「红黑树」三个字会连发三次请求，中间的「红」「红黑」结果还会盖掉最终结果
  const [debouncedKeyword, setDebouncedKeyword] = useState('');
  const [activeTag, setActiveTag] = useState<string | undefined>();
  const [sort, setSort] = useState('newest');
  const [unanswered, setUnanswered] = useState(false);
  const [bounty, setBounty] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // 递增即重跑下面的 effect，「重试」按钮靠它重新发请求
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    api.popularTags().then(setTags).catch(() => undefined);
  }, []);

  useEffect(() => {
    const timer = setTimeout(() => setDebouncedKeyword(keyword), SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [keyword]);

  useEffect(() => {
    // 切页/换筛选时上一次请求可能还在路上，回来晚了就会用旧结果覆盖新结果
    let alive = true;
    setLoading(true);
    const searching =
      debouncedKeyword.trim() !== '' || activeTag || unanswered || bounty || sort !== 'newest';
    const promise = searching
      ? api.search(debouncedKeyword.trim(), { tag: activeTag, sort, unanswered, bounty, page, size })
      : api.questions(page, size);
    promise
      .then((result) => {
        if (!alive) return;
        setData(result);
        setError('');
        // URL 里的页码可能超出实际页数（用户手改、或筛选后总数变少），纠正回去而不是停在空白页
        const pages = Math.max(1, Math.ceil(result.total / result.size));
        if (result.total > 0 && page > pages) {
          const next = new URLSearchParams(searchParams);
          next.set('page', String(pages));
          next.set('size', String(size));
          setSearchParams(next, { replace: true });
        }
      })
      .catch((e) => {
        if (!alive) return;
        setError(describeError(e));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [
    page,
    size,
    debouncedKeyword,
    activeTag,
    sort,
    unanswered,
    bounty,
    reloadKey,
    searchParams,
    setSearchParams,
  ]);

  /** 写回页码，同时把 size 一起落进 URL，保证刷新后条件完整。 */
  const goPage = (target: number) => {
    const next = new URLSearchParams(searchParams);
    next.set('page', String(target));
    next.set('size', String(size));
    setSearchParams(next);
  };

  /**
   * 改筛选条件时回到第 1 页。
   *
   * <p>不重置的话，用户停在第 3 页时勾选「仅看未回答」，很可能直接落到空列表上，
   * 看起来像筛选没生效。
   */
  const changeFilter = (apply: () => void) => {
    apply();
    if (page !== 1) goPage(1);
  };

  /** 重试 = 先清掉错误块，再让加载 effect 重跑；只递增 key 的话错误块会原样停着，看着像按钮失灵。 */
  const retry = () => {
    setError('');
    setReloadKey((k) => k + 1);
  };

  const totalPages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  // 骨架屏只用于「还没有任何数据」的首次加载。已经有列表时再切页/改筛选只让旧列表留着，
  // 否则每敲一个字符列表都会消失再出现一次，比她想要的「加载中反馈」更打扰
  const showSkeleton = loading && data === null;

  return (
    <>
      {!me && (
        <section className="welcome">
          <div>
            <h1>CampusOverflow</h1>
            <p>把课程里的问题讲清楚：提问、回答、投票，找到一起学习的同学。</p>
          </div>
          <div className="welcome-actions">
            <Link className="primary" to="/ask">我要提问</Link>
            <Link className="ghost" to="/courses">浏览课程</Link>
          </div>
        </section>
      )}
      <div className="layout">
      <section>
        <div className="toolbar">
          <input placeholder="搜索问题（支持中文全文检索）" value={keyword}
                 onChange={(e) => changeFilter(() => setKeyword(e.target.value))} />
          <select value={sort} onChange={(e) => changeFilter(() => setSort(e.target.value))}>
            <option value="newest">最新</option>
            <option value="active">最近活跃</option>
            <option value="hot">得分最高</option>
            <option value="relevance">相关度</option>
          </select>
          <label className="check">
            <input type="checkbox" checked={unanswered}
                   onChange={(e) => changeFilter(() => setUnanswered(e.target.checked))} />
            仅看未回答
          </label>
          <label className="check">
            <input type="checkbox" checked={bounty}
                   onChange={(e) => changeFilter(() => setBounty(e.target.checked))} />
            仅看悬赏
          </label>
          {me && <Link className="primary" to="/ask">我要提问</Link>}
        </div>

        {activeTag && (
          <p className="muted">
            标签筛选：<b>{activeTag}</b>{' '}
            <button onClick={() => changeFilter(() => setActiveTag(undefined))}>清除</button>
          </p>
        )}

        {error ? (
          <ErrorState message={error} onRetry={retry} />
        ) : showSkeleton ? (
          <SkeletonList items={5} />
        ) : (
          <>
            <ul className="qlist">
              {data?.items.map((q) => (
                <li key={q.id}>
                  <div className="stats">
                    <span><b>{q.score}</b> 票</span>
                    <span className={q.accepted ? 'accepted' : ''}><b>{q.answerCount}</b> 回答</span>
                    <span>{q.viewCount} 浏览</span>
                  </div>
                  <div className="qmain">
                    <Link className="qtitle" to={`/questions/${q.id}`}>{q.title}</Link>
                    <p className="excerpt">{q.excerpt}</p>
                    <div className="tagrow">
                      {'bountyOpen' in q && q.bountyOpen && (
                        <span className="tag bounty-badge">悬赏</span>
                      )}
                      {q.tags.map((t) => (
                        <button key={t} className="tag" onClick={() => changeFilter(() => setActiveTag(t))}>
                          {t}
                        </button>
                      ))}
                      <span className="muted">
                        {q.author.displayName} · {new Date(q.createdAt).toLocaleString('zh-CN')}
                      </span>
                    </div>
                  </div>
                </li>
              ))}
            </ul>

            {data && data.items.length === 0 && (
              <EmptyState
                icon="🔍"
                title="没有匹配的问题"
                hint="换个关键词，或清除筛选后再试。"
                action={<button onClick={() => changeFilter(() => { setKeyword(''); setActiveTag(undefined); setUnanswered(false); setBounty(false); })}>清除筛选</button>}
              />
            )}

            {data && data.total > 0 && (
              <nav className="pager" aria-label="分页">
                <button onClick={() => goPage(page - 1)} disabled={page <= 1}>上一页</button>
                <span className="muted">
                  第 {page} / {totalPages} 页（共 {data.total} 条）
                </span>
                <button onClick={() => goPage(page + 1)} disabled={page >= totalPages}>下一页</button>
              </nav>
            )}
          </>
        )}
      </section>

      <aside>
        <div className="side-title">
          <h3>热门标签</h3>
          <small>本周热门</small>
        </div>
        <div className="tagrow">
          {tags.map((t) => (
            <button key={t.name} className="tag" onClick={() => changeFilter(() => setActiveTag(t.name))}>
              {t.name}<span className="count">{t.questionCount}</span>
            </button>
          ))}
        </div>
      </aside>
      </div>
    </>
  );
}
