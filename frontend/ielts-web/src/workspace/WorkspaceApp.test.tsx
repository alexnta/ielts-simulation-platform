import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { WorkspaceApp } from './WorkspaceApp'

function ok(body: unknown) {
  return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
}


const teacherClass = {
  classId: 'class-1', name: 'Friday IELTS', role: 'Teacher', archived: false,
  assignments: [],
  members: [
    { actorKind: 'Staff', actorId: 'teacher-1', role: 'Teacher', candidateId: null, displayName: 'Teacher One', email: 'teacher@test', joinedAt: '2026-01-01T00:00:00Z' },
    { actorKind: 'Candidate', actorId: 'student-1', role: 'Student', candidateId: 'student-1', displayName: 'Student One', email: 'student@test', joinedAt: '2026-01-01T00:00:00Z' },
  ],
}

const ownerClass = { ...teacherClass, role: 'Owner' }
const studentClass = { ...teacherClass, role: 'Student', members: [] }

afterEach(() => cleanup())

beforeEach(() => {
  localStorage.clear()
  localStorage.setItem('ielts-candidate-token', 'candidate-token')
  localStorage.setItem('ielts-candidate-profile', JSON.stringify({ candidateId: 'student-1', email: 'student@test', displayName: 'Student One', createdAt: '2026-01-01T00:00:00Z', lastLoginAt: null }))
})

describe('WorkspaceApp role controls and invitations', () => {
  it('uses the main portal brand and navigation without hiding the explicit staff session', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(ok([]))
    render(<MemoryRouter initialEntries={['/classes']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    expect(screen.getByText('IELTS Simulation')).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'Your learning workspace', level: 1 })).toBeTruthy()
    expect(screen.getByRole('link', { name: 'My classes' }).getAttribute('aria-current')).toBe('page')
    expect(screen.getByRole('link', { name: 'Practice library' }).getAttribute('href')).toBe('/')
    expect(screen.getByRole('link', { name: 'My results' }).getAttribute('href')).toBe('/#my-attempts')
    expect(screen.getByRole('checkbox', { name: 'Use staff account' })).toBeTruthy()
    await screen.findByText('No classes yet. Create one as a teacher, accept an invite, or join with a code.')
  })

  it('shows Teacher-only invite controls for students, not teacher promotion controls', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const path = String(input)
      if (path.endsWith('/api/workspace/classes/class-1')) return ok(teacherClass)
      if (path.endsWith('/api/workspace/classes/class-1/invitations')) return ok([])
      return ok([])
    })

    render(<MemoryRouter initialEntries={['/classes/class-1?tab=members']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    expect(await screen.findByRole('heading', { name: 'Invite members' })).toBeTruthy()
    const inviteRole = screen.getByLabelText('Role') as HTMLSelectElement
    expect([...inviteRole.options].map((option) => option.value)).toEqual(['Student'])
    expect(screen.queryByRole('option', { name: 'Teacher' })).toBeNull()
  })

  it('lets an Owner invite either Teacher or Student', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const path = String(input)
      if (path.endsWith('/api/workspace/classes/class-1')) return ok(ownerClass)
      if (path.endsWith('/api/workspace/classes/class-1/invitations')) return ok([])
      return ok([])
    })

    render(<MemoryRouter initialEntries={['/classes/class-1?tab=members']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    const inviteRole = await screen.findByLabelText('Role') as HTMLSelectElement
    expect([...inviteRole.options].map((option) => option.value)).toEqual(['Teacher', 'Student'])
  })

  it('hides teacher workspace surfaces from students', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => String(input).endsWith('/api/workspace/classes/class-1') ? ok(studentClass) : ok([]))

    render(<MemoryRouter initialEntries={['/classes/class-1']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    expect(await screen.findByText('Assignments')).toBeTruthy()
    expect(screen.queryByText('Papers')).toBeNull()
    expect(screen.queryByText('Members')).toBeNull()
  })

  it('previews an invitation from the URL fragment and accepts only after the explicit button click', async () => {
    window.location.hash = '#token=invite-token'
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const path = String(input)
      if (path.endsWith('/api/workspace/invitations/preview')) return ok({ classId: 'class-1', className: 'Friday IELTS', role: 'Student', expiresAt: '2026-01-01T00:00:00Z' })
      if (path.endsWith('/api/workspace/invitations/accept')) return ok({ classId: 'class-1', className: 'Friday IELTS', role: 'Student', expiresAt: '2026-01-01T00:00:00Z' })
      return ok([])
    })

    render(<MemoryRouter initialEntries={['/classes/invite']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    expect(await screen.findByText('Friday IELTS')).toBeTruthy()
    expect(fetchMock.mock.calls.filter(([url]) => String(url).endsWith('/api/workspace/invitations/accept'))).toHaveLength(0)
    await userEvent.click(screen.getByRole('button', { name: 'Accept invitation' }))
    await waitFor(() => expect(fetchMock.mock.calls.filter(([url]) => String(url).endsWith('/api/workspace/invitations/accept'))).toHaveLength(1))
    expect(JSON.parse(fetchMock.mock.calls.find(([url]) => String(url).endsWith('/api/workspace/invitations/preview'))?.[1]?.body as string)).toEqual({ token: 'invite-token' })
    expect(JSON.parse(fetchMock.mock.calls.find(([url]) => String(url).endsWith('/api/workspace/invitations/accept'))?.[1]?.body as string)).toEqual({ token: 'invite-token' })
  })
  it('ignores stale class list responses after an identity switch', async () => {
    localStorage.setItem('ielts-admin-token', 'staff-token')
    let releaseCandidate!: (response: Response) => void
    const candidateList = new Promise<Response>((resolve) => { releaseCandidate = resolve })
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (_input, init) => {
      const auth = (init?.headers as Record<string, string> | undefined)?.Authorization
      if (auth === 'Bearer candidate-token') return await candidateList
      return ok([{ classId: 'staff-class', name: 'Staff Class', role: 'Teacher', archived: false, studentCount: 0, assignmentCount: 0, createdAt: '2026-01-01T00:00:00Z' }])
    })

    render(<MemoryRouter initialEntries={['/classes']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)
    await userEvent.click(await screen.findByLabelText('Use staff account'))
    expect(await screen.findByText('Staff Class')).toBeTruthy()
    releaseCandidate(ok([{ classId: 'student-class', name: 'Stale Student Class', role: 'Student', archived: false, studentCount: 0, assignmentCount: 0, createdAt: '2026-01-01T00:00:00Z' }]))
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(screen.queryByText('Stale Student Class')).toBeNull()
  })

  it('opens teacher report details through the report endpoint instead of the attempt snapshot endpoint', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const path = String(input)
      if (path.endsWith('/api/workspace/classes/class-1')) return ok({ ...teacherClass, assignments: [{ examId: 'exam-1', examVersionId: 'version-1', examCode: 'R1', examName: 'Reading 1', assignedAt: '2026-01-01T00:00:00Z' }] })
      if (path.endsWith('/api/workspace/classes/class-1/results')) return ok({ classroom: { classId: 'class-1', name: 'Friday IELTS' }, roster: teacherClass.members, assignments: [{ examId: 'exam-1', examVersionId: 'version-1', examCode: 'R1', examName: 'Reading 1', assignedAt: '2026-01-01T00:00:00Z' }], cells: [{ candidateId: 'student-1', examVersionId: 'version-1', attemptId: 'attempt-1', status: 'Graded', submittedAtUtc: '2026-01-01T00:00:00Z', band: 7, correctCount: 30, objectiveQuestionCount: 40 }] })
      if (path.endsWith('/api/reports/attempts/attempt-1')) return ok({ attemptId: 'attempt-1', sectionType: 'Reading', correctCount: 30, objectiveQuestionCount: 40, answeredCount: 39, band: 7, bandConversionVersion: 1, isBandProvisional: true, gradedAtUtc: '2026-01-01T00:00:00Z', writing: null })
      if (path.includes('/api/attempts/')) throw new Error('attempt snapshot endpoint must not be used from workspace results')
      return ok([])
    })

    render(<MemoryRouter initialEntries={['/classes/class-1?tab=results']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    await userEvent.click(await screen.findByRole('button', { name: '7' }))
    expect(await screen.findByText('Reading report')).toBeTruthy()
    expect(screen.getByText('30 correct · 39 answered · 40 objective questions.')).toBeTruthy()
  })


  it('keeps archived classes reviewable but locks editing and starts', async () => {
    const archived = {
      ...teacherClass,
      archived: true,
      assignments: [{ examId: 'exam-1', examVersionId: 'version-1', examCode: 'R1', examName: 'Reading 1', assignedAt: '2026-01-01T00:00:00Z' }],
    }
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const path = String(input)
      if (path.endsWith('/api/workspace/classes/class-1')) return ok(archived)
      if (path.endsWith('/api/workspace/classes/class-1/results')) return ok({ classroom: { classId: 'class-1', name: 'Friday IELTS' }, roster: teacherClass.members, assignments: archived.assignments, cells: [] })
      return ok({ papers: [] })
    })

    render(<MemoryRouter initialEntries={['/classes/class-1']}><Routes><Route path="/classes/*" element={<WorkspaceApp />} /></Routes></MemoryRouter>)

    expect(await screen.findByText(/This class is archived/)).toBeTruthy()
    expect(screen.getByText('Results')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Mark Writing' })).toBeTruthy()
    expect(screen.queryByText('Papers')).toBeNull()
    expect(screen.queryByText('Members')).toBeNull()
    expect(screen.queryByRole('button', { name: /Start Reading/ })).toBeNull()
    expect(screen.queryByRole('button', { name: /Unassign/ })).toBeNull()
  })

})
