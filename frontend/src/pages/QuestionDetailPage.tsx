import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, describeError } from '../api';
import { useAuth } from '../auth';
import { ErrorState } from '../components/ErrorState';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { Skeleton } from '../components/Skeleton';
import { EmptyState } from '../components/EmptyState';
import { EmptyState } from '../components/EmptyState';
import type { Comment, QuestionDetail } from '../types';

/**
 * Markdown 预览按需加载。
 *
 * <p>AskPage 被刻意做成懒加载，就是为了不把 marked + highlight.js（约 115 kB）塞进首屏；
 * 详情页如果静态 import MarkdownPreview，这条懒加载就白做了。编辑态才需要预览，
 * 所以这里再包一层 React.lazy。
 */
const LazyMarkdownPreview = lazy(() =>
  import('../components/MarkdownPreview').then((m) => ({ default: m.MarkdownPreview })));

export function QuestionDetailPage() {
  const { id } = useParams();
  const questionId = Number(id);
  const { me } = useAuth();
  const navigate = useNavigate();
  const [q, setQ] = useState<QuestionDetail | null>(null);
  const [related, setRelated] = useState<{ id: number; title: string }[]>([]);
  const [draft, setDraft] = useState('');
  const [editingQuestion, setEditingQuestion] = useState(false);
  const [questionDraft, setQuestionDraft] = useState({ title: '', body: '', tags: '' });
  const [editingAnswerId, setEditingAnswerId] = useState<number | null>(null);
  const [answerDraft, setAnswerDraft] = useState('');
  const [saving, setSaving] = useState(false);
  const [editError, setEditError] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [pendingDelete, setPendingDelete] = useState<{ kind: 'question' | 'answer'; id: number } | null>(null);
  const [deleting, setDeleting] = useState(false);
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
    if (!loading && !error) return <EmptyState icon="❓" title="没有找到这个问题" hint="它可能已被删除，或者链接有误。" action={<Link className="primary" to="/">返回首页</Link>} />;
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

  /** 把问题切到编辑态，草稿取当前展示的原始 Markdown（不是 bodyHtml）。 */
  const startEditQuestion = () => {
    setEditError('');
    setQuestionDraft({ title: q.title, body: q.body, tags: q.tags.join(' ') });
    setEditingQuestion(true);
  };

  const cancelEditQuestion = () => {
    setEditingQuestion(false);
    setEditError('');
  };

  const saveQuestion = async () => {
    setSaving(true);
    setEditError('');
    try {
      await api.editQuestion(q.id, {
        courseId: q.course?.id,
        title: questionDraft.title.trim(),
        body: questionDraft.body,
        tags: questionDraft.tags.split(/[,，\s]+/).filter(Boolean),
      });
      setEditingQuestion(false);
      await load();
    } catch (e) {
      setEditError(describeError(e));
    } finally {
      setSaving(false);
    }
  };

  const startEditAnswer = (id: number, body: string) => {
    setEditError('');
    setAnswerDraft(body);
    setEditingAnswerId(id);
  };

  const cancelEditAnswer = () => {
    setEditingAnswerId(null);
    setEditError('');
  };

  const saveAnswer = async (id: number) => {
    setSaving(true);
    setEditError('');
    try {
      await api.editAnswer(id, answerDraft);
      setEditingAnswerId(null);
      await load();
    } catch (e) {
      setEditError(describeError(e));
    } finally {
      setSaving(false);
    }
  };

  const confirmDelete = async () => {
    if (!pendingDelete) return;
    setDeleting(true);
    setError('');
    try {
      if (pendingDelete.kind === 'question') {
        await api.deleteQuestion(pendingDelete.id);
        setPendingDelete(null);
        navigate('/');
        return;
      }
      await api.deleteAnswer(pendingDelete.id);
      setPendingDelete(null);
      await load();
    } catch (e) {
      setError(describeError(e));
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="layout">
      <article ref={bodyRef}>
        <nav className="breadcrumbs" aria-label="面包屑">
          <Link to="/">首页</Link> / <Link to="/">问题</Link> / <span>{q.title.slice(0, 20)}{q.title.length > 20 ? '…' : ''}</span>
        </nav>
        <div className="question-head">
          <h1>{q.title}</h1>
          <p className="muted meta">
            {q.author.displayName} · {new Date(q.createdAt).toLocaleString('zh-CN')} · {q.viewCount} 次浏览
            {q.course && <> · 课程 {q.course.name}</>}
          </p>
        </div>

        <div className="post">
          <div className="votebox">
            <button disabled={!me} onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === 1 ? 0 : 1))}>▲</button>
            <b>{q.score}</b>
            <button disabled={!me} onClick={() => act(() => api.vote('QUESTION', q.id, q.myVote === -1 ? 0 : -1))}>▼</button>
          </div>
          <div className="body">
            {editingQuestion ? (
              <div className="edit-form">
                <label>标题
                  <input maxLength={150} value={questionDraft.title}
                         onChange={(e) => setQuestionDraft({ ...questionDraft, title: e.target.value })} />
                </label>
                <div className="md-split">
                  <label>正文（Markdown）
                    <textarea rows={12} maxLength={30000} value={questionDraft.body}
                              onChange={(e) => setQuestionDraft({ ...questionDraft, body: e.target.value })} />
                  </label>
                  <div className="md-pane">
                    <div className="md-pane-title">预览</div>
                    <Suspense fallback={<p className="muted">预览加载中…</p>}>
                      <LazyMarkdownPreview source={questionDraft.body}
                                           empty="在左侧输入内容，这里会实时渲染 Markdown。" />
                    </Suspense>
                  </div>
                </div>
                <label>标签（1–5 个，用空格或逗号分隔）
                  <input value={questionDraft.tags}
                         onChange={(e) => setQuestionDraft({ ...questionDraft, tags: e.target.value })} />
                </label>
                {editError && <p className="error">{editError}</p>}
                <div className="actions">
                  <button className="primary" disabled={saving} onClick={saveQuestion}>
                    {saving ? '保存中…' : '保存'}
                  </button>
                  <button disabled={saving} onClick={cancelEditQuestion}>取消</button>
                </div>
              </div>
            ) : (
              <>
                {/* 正文由后端渲染并经 commonmark + OWASP Sanitizer 双重净化 */}
                <div dangerouslySetInnerHTML={{ __html: q.bodyHtml }} />
                <div className="tagrow">{q.tags.map((t) => <span key={t} className="tag">{t}</span>)}</div>
              </>
            )}
            <CommentList comments={q.comments} targetType="QUESTION" targetId={q.id} onDone={load} canComment={!!me}
                         currentUserId={me?.id} onError={setError} />
            {canManage && (
              <button className="link" onClick={() => {
                const points = Number(prompt('悬赏积分（10–500）', '50'));
                if (points) act(() => api.bounty(q.id, points, 7));
              }}>发起悬赏
              </button>
            )}
            {q.permissions.canEdit && !editingQuestion && (
              <button className="link" onClick={startEditQuestion}>编辑问题</button>
            )}
            {q.permissions.canDelete && !editingQuestion && (
              <button className="link" onClick={() => setPendingDelete({ kind: 'question', id: q.id })}>
                删除问题
              </button>
            )}
          </div>
        </div>

        <h2>{q.answerCount} 个回答</h2>
        {q.answers.map((a) => (
          <div className={`post ${q.acceptedAnswerId === a.id ? 'is-accepted' : ''} ${a.endorsedBy ? 'is-endorsed' : ''}`} key={a.id} id={`answer-${a.id}`}>
            <div className="votebox">
              <button disabled={!me} onClick={() => act(() => api.vote('ANSWER', a.id, a.myVote === 1 ? 0 : 1))}>▲</button>
              <b>{a.score}</b>
              <button disabled={!me} onClick={() => act(() => api.vote('ANSWER', a.id, a.myVote === -1 ? 0 : -1))}>▼</button>
              {q.acceptedAnswerId === a.id && <span className="check-mark" title="已采纳">✔</span>}
            </div>
            <div className="body">
              {q.acceptedAnswerId === a.id && <span className="badge-accepted">已采纳</span>}
              {a.endorsedBy && <span className="badge-endorsed">教师认证</span>}
              {editingAnswerId === a.id ? (
                <div className="edit-form">
                  <div className="md-split">
                    <label>回答正文（Markdown）
                      <textarea rows={10} maxLength={30000} value={answerDraft}
                                onChange={(e) => setAnswerDraft(e.target.value)} />
                    </label>
                    <div className="md-pane">
                      <div className="md-pane-title">预览</div>
                      <Suspense fallback={<p className="muted">预览加载中…</p>}>
                        <LazyMarkdownPreview source={answerDraft}
                                             empty="在左侧输入内容，这里会实时渲染 Markdown。" />
                      </Suspense>
                    </div>
                  </div>
                  {editError && <p className="error">{editError}</p>}
                  <div className="actions">
                    <button className="primary" disabled={saving} onClick={() => saveAnswer(a.id)}>
                      {saving ? '保存中…' : '保存'}
                    </button>
                    <button disabled={saving} onClick={cancelEditAnswer}>取消</button>
                  </div>
                </div>
              ) : (
                <div dangerouslySetInnerHTML={{ __html: a.bodyHtml }} />
              )}
              <p className="muted">
                {a.author.displayName}
                {a.endorsedBy && <span className="endorsed">教师认证 · {a.endorsedBy.displayName}</span>}
                · {new Date(a.createdAt).toLocaleString('zh-CN')}
              </p>
              <div className="actions">
                {q.permissions.canAccept && !q.acceptedAnswerId &&
                  <button onClick={() => act(() => api.accept(q.id, a.id))}>采纳此回答</button>}
                {canManage && !a.endorsedBy && <button onClick={() => act(() => api.endorse(a.id))}>教师认证</button>}
                {a.canEdit && editingAnswerId !== a.id && (
                  <button className="link" onClick={() => startEditAnswer(a.id, a.body)}>编辑回答</button>
                )}
                {a.canDelete && editingAnswerId !== a.id && (
                  <button className="link" onClick={() => setPendingDelete({ kind: 'answer', id: a.id })}>
                    删除回答
                  </button>
                )}
              </div>
              <CommentList comments={a.comments} targetType="ANSWER" targetId={a.id} onDone={load} canComment={!!me}
                           currentUserId={me?.id} onError={setError} />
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
          {related.length === 0 && <li><EmptyState icon="🔗" title="暂无相关问题" hint="换个标签或搜索关键词试试。" action={<Link className="primary" to="/ask">去提问</Link>} /></li>}
        </ul>
      </aside>

      <ConfirmDialog
        open={pendingDelete !== null}
        title={pendingDelete?.kind === 'question' ? '确认删除问题' : '确认删除回答'}
        message={pendingDelete?.kind === 'question'
          ? '删除后问题内容不可见（软删除），确定吗？'
          : '删除后回答内容不可见（软删除），确定吗？'}
        confirmLabel="删除"
        danger
        busy={deleting}
        onConfirm={() => { void confirmDelete(); }}
        onDismiss={() => { if (!deleting) setPendingDelete(null); }}
      />
    </div>
  );
}

function CommentList({ comments, targetType, targetId, onDone, canComment, currentUserId, onError }: {
  comments: Comment[];
  targetType: 'QUESTION' | 'ANSWER';
  targetId: number;
  onDone: () => void;
  canComment: boolean;
  currentUserId?: number;
  onError: (message: string) => void;
}) {
  const [text, setText] = useState('');
  const [open, setOpen] = useState(false);
  const [pendingComment, setPendingComment] = useState<Comment | null>(null);
  const [deletingComment, setDeletingComment] = useState(false);

  const pendingReplyCount = pendingComment
    ? comments.filter((c) => c.parentId === pendingComment.id).length
    : 0;

  /** 删除评论先打开组件确认框；后端级联软删二级回复。 */
  const remove = (comment: Comment) => setPendingComment(comment);

  const confirmRemove = async () => {
    if (!pendingComment) return;
    setDeletingComment(true);
    try {
      await api.deleteComment(pendingComment.id);
      setPendingComment(null);
      onDone();
    } catch (e) {
      onError(describeError(e));
    } finally {
      setDeletingComment(false);
    }
  };

  return (
    <div className="comments">
      {comments.map((c) => (
        <div className="comment" key={c.id}>
          <span>{c.body}</span>
          <span className="muted"> — {c.author.displayName}</span>
          {currentUserId !== undefined && currentUserId === c.author.id && (
            <button className="link comment-delete" onClick={() => remove(c)}>删除</button>
          )}
        </div>
      ))}
      <ConfirmDialog
        open={pendingComment !== null}
        title="确认删除评论"
        message={pendingReplyCount > 0
          ? `该评论有 ${pendingReplyCount} 条回复，删除后会一并隐藏（软删除），确定吗？`
          : '删除后评论不可见（软删除），确定吗？'}
        confirmLabel="删除"
        danger
        busy={deletingComment}
        onConfirm={() => { void confirmRemove(); }}
        onDismiss={() => { if (!deletingComment) setPendingComment(null); }}
      />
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
