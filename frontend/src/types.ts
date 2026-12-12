export type Role = 'STUDENT' | 'TA' | 'TEACHER' | 'ADMIN';

export interface Author { id: number; displayName: string; role: string; verified: boolean }
export interface Page<T> { items: T[]; total: number; page: number; size: number }

export interface Me {
  id: number; username: string; displayName: string; email: string; role: Role;
  verified: boolean; college?: string; className?: string;
  courses: { id: number; code: string; name: string; term: string; teacherName: string }[];
}

export interface QuestionSummary {
  id: number; title: string; excerpt: string; tags: string[]; courseId?: number;
  author: Author; score: number; answerCount: number; viewCount: number; accepted: boolean; createdAt: string;
}

export interface Comment { id: number; author: Author; parentId?: number; body: string; createdAt: string }

export interface Answer {
  id: number; body: string; bodyHtml: string; author: Author; score: number; accepted: boolean;
  endorsedBy?: Author; myVote: number; canEdit: boolean; canDelete: boolean; createdAt: string; comments: Comment[];
}

export interface QuestionDetail {
  id: number; title: string; body: string; bodyHtml: string; tags: string[];
  course?: { id: number; code: string; name: string };
  author: Author; score: number; answerCount: number; viewCount: number; acceptedAnswerId?: number;
  myVote: number; createdAt: string;
  permissions: { canEdit: boolean; canDelete: boolean; canAccept: boolean; canManage: boolean };
  comments: Comment[]; answers: Answer[];
}

export interface Course {
  id: number; code: string; name: string; term: string;
  teacherId: number; teacherName: string; myRole: string | null;
}

export interface CourseMember { userId: number; displayName: string; role: string }

export interface SearchResult extends QuestionSummary { bountyOpen: boolean }
export interface LeaderboardEntry { rank: number; userId: number; displayName: string; verified: boolean; score: number }
export interface Notification { id: number; type: string; title: string; link: string; read: boolean; createdAt: string }
export interface ReputationProfile {
  userId: number; displayName: string; reputation: number; availablePoints?: number; frozenPoints?: number;
  badges: { code: string; name: string; description: string; awardedAt: string }[];
}

/**
 * 管理员看到的一行用户。学号已脱敏，明文只返回给本人（`/auth/me`）。
 *
 * `status` 来自后端 `UserView.status`（`UserStatus` 枚举），不是前端本地状态——
 * 禁用成功后刷新页面，「已禁用」标记依然在。
 */
export interface AdminUserRow {
  id: number; maskedUsername: string; displayName: string; role: Role;
  verified: boolean; college?: string; className?: string; createdAt: string;
  status: 'ACTIVE' | 'DISABLED';
}

/** 声誉流水一行。仅本人与管理员可读取（`GET /v1/users/{id}/reputation/ledger`）。 */
export interface LedgerEntry {
  id: number; reason: string; reasonLabel: string; delta: number;
  refType: string; refId: number; createdAt: string;
}
