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
  const response = await fetch(`${api}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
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
