import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, describeError } from '../api';
import { useAuth } from '../auth';
import { ErrorState } from '../components/ErrorState';
import { Skeleton } from '../components/Skeleton';
import type { QuestionDetail } from '../types';

export function QuestionDetailPage() {
  const { id } = useParams();
  const questionId = Number(id);
  const { me } = useAuth();
  const navigate = useNavigate();
  const [q, setQ] = useState<QuestionDetail | null>(null);
  const [related, setRelated] = useState<{ id: number; title: string }[]>([]);
  const [draft, setDraft] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // 递增即重跑加载 effect，「重试」按钮靠它重新发请求
  const [reloadKey, setReloadKey] = useState(0);
  const bodyRef = useRef<HTMLElement | null>(null);

  const load = useCallback(() => {
    setLoading(true);
    return api.question(questionId)
      .then((detail) => { setQ(detail); setError(''); })
      .catch((e) => setError(describeError(e)))
      .finally(() => setLoading(false));
  }, [questionId]);

  useEffect(() => {
    load();
    api.related(questionId).then(setRelated).catch(() => undefined);
  }, [load, questionId, reloadKey]);

  // 后端下发的 bodyHtml 里已有 <pre><code class="language-x">，这里只补前端着色。
  // 依赖 q：首次拿到数据、投票后重新拉取、新增回答都要重新着色。
  //
  // 动态 import 而不是顶层 import：`markdown.ts` 连带 marked + highlight.js 约 115 kB，
  // 只有正文里真有代码块的页面才需要它。放顶层的话列表页（访问量最大）也要为首屏付这笔钱。
  // 失败时静默降级——没有着色不影响阅读，不值得为它弹错误。
  useEffect(() => {
    if (!q || !bodyRef.current) return;
    const root = bodyRef.current;
    let alive = true;
    import('../markdown')
      .then(({ highlightCodeBlocks }) => {
        if (alive) highlightCodeBlocks(root);
      })
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [q]);

  const act = (fn: () => Promise<unknown>) => fn().then(load).catch((e) => setError(describeError(e)));

  /** 重试 = 先清掉错误块再让加载 effect 重跑；只递增 key 的话错误块会原样停着，看着像按钮失灵。 */
  const retry = () => {
    setError('');
    setReloadKey((k) => k + 1);
  };

  if (!q) {
    if (error) return <ErrorState message={error} onRetry={retry} />;
    if (!loading && !error) return <p className="muted">没有找到这个问题。</p>;
    return (
      <div className="skeleton-page">
        <Skeleton lines={1} />
        <Skeleton lines={1} />
        <Skeleton lines={6} />
        <Skeleton lines={4} />
        <Skeleton lines={4} />
      </div>
    );
  }

  const canManage = q.permissions.canManage;

  return (
    <div className="layout">
      <article ref={bodyRef}>
        <h1>{q.title}</h1>
        <p className="muted">
          {q.author.displayName} · {new Date(q.createdAt).toLocaleString('zh-CN')} · {q.viewCount} 次浏览
          {q.course && <> · 课程 {q.course.name}</>}
        </p>

        <div className="post">
          <div className="votebox">
            <button disabled={!me} onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === 1 ? 0 : 1))}>▲</button>
            <b>{q.score}</b>
            <button disabled={!me} onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === -1 ? 0 : -1))}>▼</button>
          </div>
          <div className="body">
            {/* 正文由后端渲染并经 commonmark + OWASP Sanitizer 双重净化 */}
            <div dangerouslySetInnerHTML={{ __html: q.bodyHtml }} />
            <div className="tagrow">{q.tags.map((t) => <span key={t} className="tag">{t}</span>)}</div>
            <CommentList comments={q.comments} targetType="QUESTION" targetId={q.id} onDone={load} canComment={!!me} />
            {canManage && (
              <button className="link" onClick={() => {
                const points = Number(prompt('悬赏积分（10–500）', '50'));
                if (points) act(() => api.bounty(q.id, points, 7));
              }}>发起悬赏
              </button>
            )}
            {q.permissions.canDelete && (
              <button className="link" onClick={() => {
                if (!confirm('删除后内容不可见（软删除），确定吗？')) return;
                api.deleteQuestion(q.id).then(() => navigate('/')).catch((e) => setError(e.message));
              }}>删除问题
              </button>
            )}
          </div>
        </div>

        <h2>{q.answerCount} 个回答</h2>
        {q.answers.map((a) => (
          <div className={`post ${q.acceptedAnswerId === a.id ? 'is-accepted' : ''}`} key={a.id} id={`answer-${a.id}`}>
            <div className="votebox">
              <button disabled={!me} onClick={() => act(() => api.vote('ANSWER', a.id, a.myVote === 1 ? 0 : 1))}>▲</button>
              <b>{a.score}</b>
              <button disabled={!me} onClick={() => act(() => api.vote('ANSWER', a.id, a.myVote === -1 ? 0 : -1))}>▼</button>
              {q.acceptedAnswerId === a.id && <span className="check-mark" title="已采纳">✔</span>}
            </div>
            <div className="body">
              <div dangerouslySetInnerHTML={{ __html: a.bodyHtml }} />
              <p className="muted">
                {a.author.displayName}
                {a.endorsedBy && <span className="endorsed">教师认证 · {a.endorsedBy.displayName}</span>}
                · {new Date(a.createdAt).toLocaleString('zh-CN')}
              </p>
              <div className="actions">
                {q.permissions.canAccept && !q.acceptedAnswerId &&
                  <button onClick={() => act(() => api.accept(q.id, a.id))}>采纳此回答</button>}
                {canManage && !a.endorsedBy && <button onClick={() => act(() => api.endorse(a.id))}>教师认证</button>}
              </div>
              <CommentList comments={a.comments} targetType="ANSWER" targetId={a.id} onDone={load} canComment={!!me} />
            </div>
          </div>
        ))}

        {me ? (
          <section className="answer-form">
            <h3>写回答</h3>
            <textarea rows={8} value={draft} onChange={(e) => setDraft(e.target.value)}
                      placeholder="支持 Markdown，代码请使用 ``` 包裹" />
            <button className="primary" onClick={() => act(async () => {
              await api.answer(q.id, draft);
              setDraft('');
            })}>提交回答
            </button>
          </section>
        ) : <p className="muted"><Link to="/login">登录</Link>后可以回答与投票。</p>}
        {error && <p className="error">{error}</p>}
      </article>

      <aside>
        <h3>相关问题</h3>
        <ul className="plain">
          {related.map((r) => <li key={r.id}><Link to={`/questions/${r.id}`}>{r.title}</Link></li>)}
          {related.length === 0 && <li className="muted">暂无</li>}
        </ul>
      </aside>
    </div>
  );
}

function CommentList({ comments, targetType, targetId, onDone, canComment }: {
  comments: { id: number; author: { displayName: string }; body: string; createdAt: string }[];
  targetType: 'QUESTION' | 'ANSWER';
  targetId: number;
  onDone: () => void;
  canComment: boolean;
}) {
  const [text, setText] = useState('');
  const [open, setOpen] = useState(false);
  return (
    <div className="comments">
      {comments.map((c) => (
        <div className="comment" key={c.id}>
          <span>{c.body}</span>
          <span className="muted"> — {c.author.displayName}</span>
        </div>
      ))}
      {canComment && (open ? (
        <div className="comment-form">
          <input value={text} onChange={(e) => setText(e.target.value)} placeholder="评论，可用 @昵称 提醒他人" />
          <button onClick={() => api.comment(targetType, targetId, text).then(() => { setText(''); setOpen(false); onDone(); })}>
            发表
          </button>
        </div>
      ) : <button className="link" onClick={() => setOpen(true)}>添加评论</button>)}
    </div>
  );
}
