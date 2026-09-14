import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { PublicationRequestsPage } from './PublicationRequestsPage'
import { adminFetch } from './api'

vi.mock('./api', () => ({ adminFetch: vi.fn(), AdminUnauthorizedError: class extends Error {} }))
const request = { examId: 'exam-1', name: 'Reading practice', code: 'reading-1', owningClassId: 'class-1' }
function response(body: unknown, status = 200) { return new Response(JSON.stringify(body), { status }) }
function show() { render(<MemoryRouter><PublicationRequestsPage /></MemoryRouter>) }
afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.mocked(adminFetch).mockReset() })

describe('publication requests', () => {
  it('requires content review and confirmation before approving public visibility', async () => {
    vi.mocked(adminFetch)
      .mockResolvedValueOnce(response({ requests: [request] }))
      .mockResolvedValueOnce(response({ papers: [{ examId: 'exam-1', examVersionId: 'version-1', publishedAt: '2026-09-13' }] }))
      .mockResolvedValueOnce(response({ name: request.name, sections: [] }))
      .mockResolvedValueOnce(response({ outcome: 'Approved' }))
      .mockResolvedValueOnce(response({ requests: [] }))
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true)
    show()
    await screen.findByRole('button', { name: 'Review Reading practice' })
    expect(screen.queryByRole('button', { name: 'Approve for public library' })).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Review Reading practice' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Approve for public library' }))
    await screen.findByText('Approved. The paper is now in the public practice library.')
    expect(confirm).toHaveBeenCalledOnce()
    expect(adminFetch).toHaveBeenCalledWith('/api/admin/catalog/publication-requests/exam-1/approve', { method: 'POST' })
  })

  it('does not reject when confirmation is cancelled', async () => {
    vi.mocked(adminFetch).mockResolvedValue(response({ requests: [request] }))
    vi.spyOn(window, 'confirm').mockReturnValue(false)
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Reject request' }))
    expect(adminFetch).toHaveBeenCalledTimes(1)
  })

  it('keeps failures visible and allows a retry', async () => {
    vi.mocked(adminFetch).mockResolvedValueOnce(response({}, 500)).mockResolvedValueOnce(response({ requests: [] }))
    show()
    expect((await screen.findByRole('alert')).textContent).toContain('Could not load publication requests')
    await waitFor(() => expect((screen.getByRole('button', { name: 'Refresh' }) as HTMLButtonElement).disabled).toBe(false))
    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }))
    await screen.findByText('No pending publication requests.')
  })
})
