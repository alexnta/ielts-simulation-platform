import { candidateToken, withCandidateAuth } from '../candidateAuth'
import { getAdminToken } from '../admin/api'
import type { ExamSummary } from '../examTypes'
import type { ImportCreateDraftRequest, ImportDraftRevision, ImportDraftSource, ImportOutcome, ImportPageAdapter } from '../admin/ImportPage'

const api = import.meta.env.VITE_API_URL ?? ''

export type WorkspaceIdentity = 'candidate' | 'staff'
export type WorkspaceRole = 'Owner' | 'Teacher' | 'Student' | string

export class WorkspaceUnauthorizedError extends Error {
  constructor() { super('Workspace sign-in required') }
}

export type WorkspaceClassSummary = {
  classId: string
  name: string
  role: WorkspaceRole
  archived: boolean
  studentCount: number
  assignmentCount: number
  createdAt: string
}

export type RosterEntry = {
  actorKind: string
  actorId: string
  role: WorkspaceRole
  candidateId: string | null
  displayName: string | null
  email: string | null
  joinedAt: string
}

export type AssignedExam = {
  examId: string
  examVersionId: string
  examCode: string | null
  examName: string | null
  assignedAt: string
}

export type WorkspaceClassDetails = {
  classId: string
  name: string
  role: WorkspaceRole
  archived: boolean
  assignments: AssignedExam[]
  members: RosterEntry[]
}

export type InvitationCreated = { invitationId: string; token: string; role: WorkspaceRole; expiresAt: string }
export type InvitationSummary = { invitationId: string; role: WorkspaceRole; issuedByKind: string; issuedById: string; expiresAt: string; acceptedAt: string | null; revokedAt: string | null }
export type InvitationPreview = { classId: string; className: string; role: WorkspaceRole; expiresAt: string }
export type ResultCell = { candidateId: string; examVersionId: string; attemptId: string | null; status: string; submittedAtUtc: string | null; band: number | null; correctCount: number | null; objectiveQuestionCount: number | null }
export type ClassResults = { classroom: { classId: string; name: string }; roster: RosterEntry[]; assignments: AssignedExam[]; cells: ResultCell[] }
export type WorkspacePaperSummary = ExamSummary & { visibility?: string; owningClassId?: string | null; publicRequestState?: string | null; publishedAt?: string | null }
export type AttemptReport = { attemptId: string; sectionType: string; correctCount: number; objectiveQuestionCount: number; answeredCount: number; band: number | null; bandConversionVersion: number; isBandProvisional: boolean; gradedAtUtc: string; writing: { overallBand?: number; tasks?: { taskNumber: number; overallBand: number; feedback: string | null; wordCount: number }[] } | null }

export function hasWorkspaceToken(identity: WorkspaceIdentity) {
  return identity === 'staff' ? Boolean(getAdminToken()) : Boolean(candidateToken())
}

export async function workspaceFetch(path: string, init: RequestInit = {}, identity: WorkspaceIdentity = 'candidate') {
  const isMultipart = init.body instanceof FormData
  const token = identity === 'staff' ? getAdminToken() : candidateToken()
  const headers = {
    ...(isMultipart ? {} : { 'Content-Type': 'application/json' }),
    ...(identity === 'candidate' ? withCandidateAuth() : token ? { Authorization: `Bearer ${token}` } : {}),
    ...(init.headers as Record<string, string> | undefined),
  }
  const response = await fetch(`${api}${path}`, { ...init, headers })
  if (response.status === 401) throw new WorkspaceUnauthorizedError()
  return response
}

export async function readError(response: Response, fallback: string) {
  try {
    const body = await response.json() as { error?: string; outcome?: string }
    return body.error ?? body.outcome ?? fallback
  } catch { return fallback }
}

async function json<T>(path: string, init: RequestInit = {}, identity: WorkspaceIdentity = 'candidate'): Promise<T> {
  const response = await workspaceFetch(path, init, identity)
  if (!response.ok) throw new Error(await readError(response, `Request failed (${response.status}).`))
  return await response.json() as T
}

export const workspaceApi = {
  listClasses: (identity: WorkspaceIdentity) => json<WorkspaceClassSummary[]>('/api/workspace/classes', {}, identity),
  createClass: (name: string, identity: WorkspaceIdentity) => json<WorkspaceClassSummary>('/api/workspace/classes', { method: 'POST', body: JSON.stringify({ name }) }, identity),
  joinClass: (joinCode: string) => json<unknown>('/api/classes/join', { method: 'POST', body: JSON.stringify({ joinCode }) }, 'candidate'),
  classDetails: (classId: string, identity: WorkspaceIdentity) => json<WorkspaceClassDetails>(`/api/workspace/classes/${classId}`, {}, identity),
  classPapers: async (classId: string, identity: WorkspaceIdentity) => { const body = await json<{ papers?: WorkspacePaperSummary[] } | WorkspacePaperSummary[]>(`/api/workspace/classes/${classId}/papers`, {}, identity); return Array.isArray(body) ? body : body.papers ?? [] },
  publicPapers: () => json<WorkspacePaperSummary[]>('/api/catalog/exams'),
  versionDetails: (examId: string, versionId: string, identity: WorkspaceIdentity) => json<WorkspacePaperSummary>(`/api/catalog/exams/${examId}/versions/${versionId}`, {}, identity),
  assign: (classId: string, examId: string, examVersionId: string, identity: WorkspaceIdentity) => workspaceFetch(`/api/workspace/classes/${classId}/assignments`, { method: 'POST', body: JSON.stringify({ examId, examVersionId }) }, identity),
  unassign: (classId: string, examVersionId: string, identity: WorkspaceIdentity) => workspaceFetch(`/api/workspace/classes/${classId}/assignments/${examVersionId}`, { method: 'DELETE' }, identity),
  publishPrivate: (classId: string, examId: string, versionId: string, identity: WorkspaceIdentity) => json<{ outcome: string; errors?: string[] }>(`/api/workspace/classes/${classId}/papers/${examId}/versions/${versionId}/publish-private`, { method: 'POST' }, identity),
  requestPublic: (classId: string, examId: string, versionId: string, identity: WorkspaceIdentity) => json<{ outcome: string }>(`/api/workspace/classes/${classId}/papers/${examId}/versions/${versionId}/request-public`, { method: 'POST' }, identity),
  copyPublic: (classId: string, examId: string, versionId: string, identity: WorkspaceIdentity) => json<ImportOutcome>(`/api/workspace/classes/${classId}/papers/${examId}/versions/${versionId}/copy`, { method: 'POST' }, identity),
  results: (classId: string, identity: WorkspaceIdentity) => json<ClassResults>(`/api/workspace/classes/${classId}/results`, {}, identity),
  report: (attemptId: string, identity: WorkspaceIdentity) => json<AttemptReport>(`/api/reports/attempts/${attemptId}`, {}, identity),
  invite: (classId: string, role: WorkspaceRole, identity: WorkspaceIdentity) => json<InvitationCreated>(`/api/workspace/classes/${classId}/invitations`, { method: 'POST', body: JSON.stringify({ role }) }, identity),
  invitations: (classId: string, identity: WorkspaceIdentity) => json<InvitationSummary[]>(`/api/workspace/classes/${classId}/invitations`, {}, identity),
  revokeInvitation: (classId: string, invitationId: string, identity: WorkspaceIdentity) => workspaceFetch(`/api/workspace/classes/${classId}/invitations/${invitationId}`, { method: 'DELETE' }, identity),
  changeRole: (classId: string, member: RosterEntry, role: WorkspaceRole, identity: WorkspaceIdentity) => workspaceFetch(`/api/workspace/classes/${classId}/members/${member.actorKind}/${member.actorId}/role`, { method: 'PUT', body: JSON.stringify({ role }) }, identity),
  removeMember: (classId: string, member: RosterEntry, identity: WorkspaceIdentity) => workspaceFetch(`/api/workspace/classes/${classId}/members/${member.actorKind}/${member.actorId}`, { method: 'DELETE' }, identity),
  previewInvite: (token: string, identity: WorkspaceIdentity) => json<InvitationPreview>('/api/workspace/invitations/preview', { method: 'POST', body: JSON.stringify({ token }) }, identity),
  acceptInvite: (token: string, identity: WorkspaceIdentity) => json<InvitationPreview | WorkspaceClassSummary>('/api/workspace/invitations/accept', { method: 'POST', body: JSON.stringify({ token }) }, identity),
}

type SaveSourceResult = { importResult?: ImportOutcome & { error?: string }; revision?: ImportDraftRevision; error?: string } & Partial<ImportOutcome>

export function workspaceImportAdapter(classId: string, identity: WorkspaceIdentity): ImportPageAdapter {
  return {
    async loadDraft(examId, versionId) {
      return await json<ImportDraftSource>(`/api/workspace/classes/${classId}/papers/${examId}/versions/${versionId}/source`, {}, identity)
    },
    async saveDraft(examId, versionId, sourceJson, expectedRevision) {
      const body = await json<SaveSourceResult>(`/api/workspace/classes/${classId}/papers/${examId}/versions/${versionId}/source`, {
        method: 'PUT',
        body: JSON.stringify({ sourceJson, expectedRevision }),
      }, identity)
      const flattened = { ...(body.importResult ?? body), revision: body.revision, error: body.error ?? body.importResult?.error }
      return flattened as ImportOutcome & { revision?: ImportDraftRevision; error?: string }
    },
    async createDraft(request: ImportCreateDraftRequest) {
      const name = request.examName || request.examCode
      return await json<ImportOutcome & { error?: string }>('/api/workspace/classes/' + classId + '/papers/imports', {
        method: 'POST',
        body: JSON.stringify({ name, sourceJson: request.sourceJson }),
      }, identity)
    },
  }
}

export function workspaceMarkingRequest(classId: string, identity: WorkspaceIdentity) {
  return (path: string, init?: RequestInit) => {
    const rewritten = path.replace('/api/admin/marking', '/api/workspace/marking')
    const [base, queryString = ''] = rewritten.split('?')
    const query = new URLSearchParams(queryString)
    if (!query.has('classId')) query.set('classId', classId)
    return workspaceFetch(`${base}?${query.toString()}`, init, identity)
  }
}
