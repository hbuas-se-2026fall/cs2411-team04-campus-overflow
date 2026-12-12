import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError, api, describeError } from '../api';
import { useAuth } from '../auth';
import { ErrorState } from '../components/ErrorState';
import { Skeleton } from '../components/Skeleton';
import type { Course } from '../types';

/** 课程内角色 → 中文标签。未知角色保留原值，避免后端新增角色时页面显示空白。 */
const ROLE_LABELS: Record<string, string> = {
  STUDENT: '学生',
  TA: '助教',
  TEACHER: '教师',
};

type Tab = 'all' | 'mine';

/**
 * 课程页 `/courses`：浏览全部课程、加入课程、查看已加入的课程。
 *
 * <p>`CourseView` 只有 `myRole` 没有成员数，而卡面要求显示成员数；这里复用已有的
 * `GET /courses/{id}/members` 逐门拉一次并计数。课程量是教学班级别（个位数），
 * 一次并发请求可以接受，也避免为展示一个数字改后端 DTO。
 */
export function CoursesPage() {
  const { me, loading: authLoading, refresh } = useAuth();
  const [tab, setTab] = useState<Tab>('all');
  const [courses, setCourses] = useState<Course[] | null>(null);
  const [memberCounts, setMemberCounts] = useState<Record<number, number | null>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [actionError, setActionError] = useState('');
  const [notice, setNotice] = useState('');
  const [joiningId, setJoiningId] = useState<number | null>(null);
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    if (authLoading) return;
    let alive = true;
    setLoading(true);
    setError('');
    api.courses()
      .then(async (list) => {
        // 成员数不在 CourseView 里，用现成的成员端点补；单门失败只把该门显示成「—」，
        // 不因为一个计数接口失败而让整个课程页报错。
        const counts = await Promise.all(list.map(async (course) => {
          try {
            const members = await api.courseMembers(course.id);
            return [course.id, members.length] as const;
          } catch {
            return [course.id, null] as const;
          }
        }));
        if (!alive) return;
        setCourses(list);
        setMemberCounts(Object.fromEntries(counts));
      })
      .catch((e) => {
        if (!alive) return;
        setCourses(null);
        setError(describeError(e));
      })
      .finally(() => {
        if (alive) setLoading(false);
      });
    return () => {
      alive = false;
    };
  }, [authLoading, me?.id, reloadKey]);

  const joinedCount = useMemo(() => (courses ?? []).filter((c) => c.myRole !== null).length, [courses]);
  const visibleCourses = tab === 'all' ? (courses ?? []) : (courses ?? []).filter((c) => c.myRole !== null);
  const showLoginHint = tab === 'mine' && !me;

  const join = async (course: Course) => {
    if (!me) return;
    setJoiningId(course.id);
    setActionError('');
    setNotice('');
    try {
      await api.joinCourse(course.id);
      // 让 Header / Profile 的 me.courses 也同步；reloadKey 再让本页拿到最新 myRole。
      await refresh();
      setNotice(`已加入「${course.name}」`);
      setReloadKey((k) => k + 1);
    } catch (e) {
      // 后端 join 对已加入会抛 ID-2005（不是幂等 204）。用户可能在另一个标签页先加入，
      // 或按钮请求重复到达；这里把它当成「已经加入」刷新页面，而不是弹一个红错误。
      if (e instanceof ApiError && e.code === 'ID-2005') {
        await refresh();
        setNotice(`你已经在「${course.name}」中`);
        setReloadKey((k) => k + 1);
      } else {
        setActionError(describeError(e));
      }
    } finally {
      setJoiningId(null);
    }
  };

  return (
    <div className="course-page">
      <div className="page-heading">
        <div>
          <h1>课程</h1>
          <p className="muted">浏览课程并加入，课程问答区会出现在提问页的关联课程里。</p>
        </div>
        {me && <Link className="muted" to="/profile">我的课程 →</Link>}
      </div>

      <div className="tabs course-tabs" role="tablist" aria-label="课程筛选">
        <button
          role="tab"
          aria-selected={tab === 'all'}
          className={tab === 'all' ? 'active' : ''}
          onClick={() => setTab('all')}
        >
          全部课程{courses ? `（${courses.length}）` : ''}
        </button>
        <button
          role="tab"
          aria-selected={tab === 'mine'}
          className={tab === 'mine' ? 'active' : ''}
          onClick={() => setTab('mine')}
        >
          我加入的{me ? `（${joinedCount}）` : ''}
        </button>
      </div>

      {notice && <p className="verified" role="status">{notice}</p>}
      {actionError && <p className="error" role="alert">{actionError}</p>}

      {loading ? (
        <div className="course-grid" aria-hidden="true">
          {Array.from({ length: 4 }, (_, index) => (
            <article className="course-card" key={index}>
              <Skeleton lines={4} />
            </article>
          ))}
        </div>
      ) : error ? (
        <ErrorState message={error} onRetry={() => { setError(''); setReloadKey((k) => k + 1); }} />
      ) : showLoginHint ? (
        <p className="muted">登录后可以查看并加入课程。<Link to="/login">去登录</Link></p>
      ) : visibleCourses.length === 0 ? (
        <p className="muted">
          {tab === 'mine' ? '你还没有加入任何课程，去「全部课程」看看。' : '暂时没有课程。'}
        </p>
      ) : (
        <div className="course-grid">
          {visibleCourses.map((course) => {
            const count = memberCounts[course.id];
            return (
              <article className="course-card" key={course.id}>
                <div className="course-card-head">
                  <div>
                    <span className="course-code">{course.code}</span>
                    <h2>{course.name}</h2>
                  </div>
                  {course.myRole && (
                    <span className="course-role">{ROLE_LABELS[course.myRole] ?? course.myRole}</span>
                  )}
                </div>
                <dl className="course-meta">
                  <div><dt>学期</dt><dd>{course.term}</dd></div>
                  <div><dt>教师</dt><dd>{course.teacherName}</dd></div>
                  <div><dt>成员</dt><dd>{count === undefined || count === null ? '—' : count}</dd></div>
                </dl>
                <div className="course-actions">
                  {!me ? (
                    <Link className="primary" to="/login">登录后加入</Link>
                  ) : course.myRole ? (
                    <span className="joined-badge">已加入</span>
                  ) : (
                    <button
                      className="primary"
                      disabled={joiningId === course.id}
                      onClick={() => join(course)}
                    >
                      {joiningId === course.id ? '加入中…' : '加入课程'}
                    </button>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </div>
  );
}
