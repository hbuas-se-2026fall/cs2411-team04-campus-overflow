import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { useAuth } from '../auth';
import { EmptyState } from '../components/EmptyState';
import type { LeaderboardEntry } from '../types';

const PERIODS = [['week', '本周'], ['month', '本月'], ['term', '本学期'], ['all', '总榜']] as const;

export function LeaderboardPage() {
  const { me } = useAuth();
  const [period, setPeriod] = useState<string>('week');
  const [rows, setRows] = useState<LeaderboardEntry[]>([]);

  useEffect(() => {
    api.leaderboard(period).then(setRows).catch(() => setRows([]));
  }, [period]);

  return (
    <div className="form-page">
      <h1>声誉排行榜</h1>
      <div className="tabs">
        {PERIODS.map(([value, label]) => (
          <button key={value} className={period === value ? 'active' : ''} onClick={() => setPeriod(value)}>
            {label}
          </button>
        ))}
      </div>
      <table className="board">
        <thead><tr><th>名次</th><th>用户</th><th>声誉</th></tr></thead>
        <tbody>
          {rows.map((r) => (
            <tr key={r.userId} className={me?.id === r.userId ? 'is-me' : ''}>
              <td>
                {r.rank <= 3
                  ? <span className={`rank-medal rank-${['gold', 'silver', 'bronze'][r.rank - 1]}`} aria-label={`第 ${r.rank} 名`}>{['🥇', '🥈', '🥉'][r.rank - 1]}</span>
                  : r.rank}
              </td>
              <td>
                <Link to={`/users/${r.userId}`}>{r.displayName}</Link>
                {r.verified && <span className="verified" title="已认证">✔</span>}
              </td>
              <td>{r.score}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {rows.length === 0 && (
        <EmptyState icon="🏆" title="这个周期还没有数据" hint="等同学们参与后，排行榜会在这里出现。" />
      )}
    </div>
  );
}
