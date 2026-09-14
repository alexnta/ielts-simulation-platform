import { afterEach, describe, expect, it, vi } from 'vitest'
import { workspaceFetch, workspaceImportAdapter, workspaceMarkingRequest } from './api'

afterEach(() => {
  vi.restoreAllMocks()
  localStorage.clear()
})

describe('workspace API adapters', () => {
  it('keeps candidate and staff bearer tokens isolated until staff mode is explicit', async () => {
    localStorage.setItem('ielts-candidate-token', 'candidate-token')
    localStorage.setItem('ielts-admin-token', 'staff-token')
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{}'))

    await workspaceFetch('/api/workspace/classes')
    await workspaceFetch('/api/workspace/classes', {}, 'staff')

    expect(fetchMock.mock.calls[0][1]?.headers).toMatchObject({ Authorization: 'Bearer candidate-token' })
    expect(fetchMock.mock.calls[1][1]?.headers).toMatchObject({ Authorization: 'Bearer staff-token' })
  })

  it('passes expectedRevision and flattens workspace save source responses', async () => {
    localStorage.setItem('ielts-admin-token', 'staff-token')
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response(JSON.stringify({
      importResult: { outcome: 'Replaced', code: 'CLS-1', questionCount: 2, versionNumber: 3, examId: 'exam-1', examVersionId: 'version-1' },
      revision: 'rev-2',
    }), { status: 200, headers: { 'Content-Type': 'application/json' } }))

    const result = await workspaceImportAdapter('class-1', 'staff').saveDraft('exam-1', 'version-1', '{"id":"CLS-1"}', 'rev-1')

    expect(JSON.parse(fetchMock.mock.calls[0][1]?.body as string)).toMatchObject({ sourceJson: '{"id":"CLS-1"}', expectedRevision: 'rev-1' })
    expect(result).toMatchObject({ outcome: 'Replaced', examId: 'exam-1', examVersionId: 'version-1', revision: 'rev-2' })
  })

  it('maps admin marking paths to workspace marking and appends the class id', async () => {
    localStorage.setItem('ielts-candidate-token', 'candidate-token')
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{}'))

    await workspaceMarkingRequest('class-1', 'candidate')('/api/admin/marking/writing/page?status=PendingReview')

    expect(fetchMock.mock.calls[0][0]).toBe('/api/workspace/marking/writing/page?status=PendingReview&classId=class-1')
  })
})
