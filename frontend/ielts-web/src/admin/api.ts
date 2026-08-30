const api = import.meta.env.VITE_API_URL ?? ''
const tokenStorageKey = 'ielts-admin-token'

export class AdminUnauthorizedError extends Error {
  constructor() {
    super('Admin session expired')
  }
}

export function getAdminToken() {
  return localStorage.getItem(tokenStorageKey)
}

export function setAdminToken(token: string | null) {
  if (token) localStorage.setItem(tokenStorageKey, token)
  else localStorage.removeItem(tokenStorageKey)
}

export type AdminClaims = {
  sub: string
  email: string
  role: 'Admin' | 'Editor'
  tokenVersion: number
}

export function getAdminClaims(): AdminClaims | null {
  const token = getAdminToken()
  if (!token) return null
  try {
    const payload = token.split('.')[1]
    if (!payload) return null
    const decoded = JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/'))) as Partial<AdminClaims>
    if (!decoded.sub || !decoded.email || (decoded.role !== 'Admin' && decoded.role !== 'Editor')) return null
    return { sub: decoded.sub, email: decoded.email, role: decoded.role, tokenVersion: decoded.tokenVersion ?? 0 }
  } catch {
    return null
  }
}

export async function adminFetch(path: string, init?: RequestInit) {
  const token = getAdminToken()
  // A FormData body must set its own Content-Type, because only the browser
  // knows the multipart boundary. Declaring JSON over it makes the server read
  // the upload as an empty request.
  const isMultipart = init?.body instanceof FormData
  const response = await fetch(`${api}${path}`, {
    ...init,
    headers: {
      ...(isMultipart ? {} : { 'Content-Type': 'application/json' }),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init?.headers,
    },
  })
  if (response.status === 401) {
    setAdminToken(null)
    throw new AdminUnauthorizedError()
  }
  return response
}

export type AdminExamSummary = {
  examId: string
  code: string
  name: string
  examVersionId: string
  versionNumber: number
  status: 'Draft' | 'Published'
  contentHash: string
  publishedAt: string | null
  questionCount: number
  missingAnswerKeyCount: number
}

export type AdminQuestionDetails = {
  id: string
  number: number
  type: string
  definitionJson: string
  acceptedAnswers: string[]
  missingAnswerKey: boolean
}

export type AdminGroupDetails = {
  id: string
  title: string
  instructions: string
  contentJson: string
  questions: AdminQuestionDetails[]
}

export type AdminPartDetails = {
  id: string
  number: number
  title: string
  questionGroups: AdminGroupDetails[]
}

export type AdminVersionDetails = {
  examId: string
  code: string
  name: string
  examVersionId: string
  versionNumber: number
  status: 'Draft' | 'Published'
  sections: {
    id: string
    type: string
    durationSeconds: number
    parts: AdminPartDetails[]
  }[]
}

export type AdminUserSummary = {
  id: string
  email: string
  role: 'Admin' | 'Editor'
  isActive: boolean
  createdAt: string
  lastLoginAt: string | null
}

export type WritingTaskStatus = 'PendingReview' | 'Marked'

/** One essay in the queue: the unit a marker gives a band to. */
export type WritingQueueTask = {
  id: string
  taskNumber: number
  wordCount: number
  submittedAtUtc: string
  status: WritingTaskStatus
  overallBand: number | null
  markedAtUtc: string | null
  markedBy: string | null
}

/**
 * The queue groups by attempt, because Task 2 is weighted double against Task 1
 * and the candidate sees a Writing band only once both are marked. A walk-in
 * sitting has no candidate, so the name and email are null.
 */
export type WritingQueueAttempt = {
  attemptId: string
  examId: string
  examVersionId: string
  examCode: string | null
  examName: string | null
  candidateId: string | null
  candidateName: string | null
  candidateEmail: string | null
  submittedAtUtc: string
  status: WritingTaskStatus | 'PartiallyMarked'
  taskCount: number
  markedTaskCount: number
  tasks: WritingQueueTask[]
}

/** A marker's note against a quoted piece of an essay. */
export type WritingAnnotation = {
  id: string
  quote: string
  prefix: string
  suffix: string
  comment: string
  createdBy: string
  createdAt: string
}

/** One optional comment per criterion. Null when the marker wrote none at all. */
export type CriterionFeedback = {
  taskAchievement: string | null
  coherenceCohesion: string | null
  lexicalResource: string | null
  grammaticalRange: string | null
}

export type WritingSubmissionDetails = {
  id: string
  attemptId: string
  examId: string
  examVersionId: string
  questionId: string
  taskNumber: number
  wordCount: number
  submittedAtUtc: string
  status: WritingTaskStatus
  overallBand: number | null
  markedAtUtc: string | null
  markedBy: string | null
  essayText: string
  mode: 'Criteria' | 'Overall' | null
  taskAchievement: number | null
  coherenceCohesion: number | null
  lexicalResource: number | null
  grammaticalRange: number | null
  feedback: string | null
  examCode: string | null
  examName: string | null
  candidateId: string | null
  candidateName: string | null
  candidateEmail: string | null
  attemptTasks: WritingQueueTask[]
  criterionFeedback: CriterionFeedback | null
  annotations: WritingAnnotation[]
}

/** Half-band steps from 0 to 9, the only values IELTS reports. */
export const bandOptions = Array.from({ length: 19 }, (_, index) => index * 0.5)
