import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { AdminUnauthorizedError, type WritingAnnotation } from './api'
import { EssayAnnotator } from './EssayAnnotator'

const existing: WritingAnnotation = {
  id: 'note-1',
  quote: 'weak phrase',
  prefix: '',
  suffix: '',
  comment: 'Be precise.',
  createdBy: 'Teacher',
  createdAt: '2026-01-01T00:00:00Z',
}

afterEach(() => cleanup())

describe('EssayAnnotator shared request adapter', () => {
  it('creates annotations through the injected marking request', async () => {
    const onChange = vi.fn()
    const request = vi.fn().mockResolvedValue(new Response(JSON.stringify({ annotation: existing }), { status: 200, headers: { 'Content-Type': 'application/json' } }))
    render(<EssayAnnotator submissionId="submission-1" essayText="This is a weak phrase." annotations={[]} onChange={onChange} onUnauthorized={vi.fn()} request={request} />)

    const text = screen.getByText(/This is a weak phrase/)
    const range = document.createRange()
    range.setStart(text.firstChild!, 10)
    range.setEnd(text.firstChild!, 21)
    window.getSelection()?.removeAllRanges()
    window.getSelection()?.addRange(range)
    fireEvent.mouseUp(text)
    await userEvent.type(await screen.findByLabelText('Your note'), 'Be precise.')
    await userEvent.click(screen.getByRole('button', { name: /Add note/ }))

    await waitFor(() => expect(request).toHaveBeenCalledTimes(1))
    expect(request).toHaveBeenCalledWith('/api/admin/marking/writing/submission-1/annotations', expect.objectContaining({ method: 'POST' }))
    expect(onChange).toHaveBeenCalledWith([existing])
  })

  it('deletes annotations through the injected marking request', async () => {
    const onChange = vi.fn()
    const request = vi.fn().mockResolvedValue(new Response(null, { status: 204 }))
    render(<EssayAnnotator submissionId="submission-1" essayText="weak phrase" annotations={[existing]} onChange={onChange} onUnauthorized={vi.fn()} request={request} />)

    await userEvent.click(screen.getByRole('button', { name: /Remove/ }))

    await waitFor(() => expect(request).toHaveBeenCalledWith('/api/admin/marking/writing/submission-1/annotations/note-1', { method: 'DELETE' }))
    expect(onChange).toHaveBeenCalledWith([])
  })

  it('uses the injected request unauthorized path instead of adminFetch', async () => {
    const unauthorized = vi.fn()
    const request = vi.fn().mockRejectedValue(new AdminUnauthorizedError())
    render(<EssayAnnotator submissionId="submission-1" essayText="weak phrase" annotations={[existing]} onChange={vi.fn()} onUnauthorized={unauthorized} request={request} />)

    await userEvent.click(screen.getByRole('button', { name: /Remove/ }))

    await waitFor(() => expect(unauthorized).toHaveBeenCalledTimes(1))
  })
})
