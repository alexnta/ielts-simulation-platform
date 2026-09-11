import { beforeEach, describe, expect, it, vi } from 'vitest'
import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, RouterProvider, Routes, createMemoryRouter } from 'react-router-dom'
import { ResultPage } from './ResultPage'
import type { Attempt } from './examTypes'

vi.mock('./ResultView', () => ({
  ResultView: ({ attemptId, onReview }: { attemptId: string; onReview: (outcomes: { questionId: string; number: number; outcome: 'Correct' }[]) => void }) => (
    <div>
      <div>Loaded report shell for {attemptId}</div>
      <button onClick={() => onReview([{ questionId: `q-${attemptId}`, number: 1, outcome: 'Correct' }])}>Review mocked answers</button>
    </div>
  ),
}))

vi.mock('./ReviewView', () => ({
  ReviewView: ({ attempt }: { attempt: Attempt }) => <div>Reviewing answers for {attempt.attemptId}</div>,
}))

function attempt(attemptId: string, examName = 'Mock exam'): Attempt {
  return {
    attemptId,
    candidateName: 'Candidate',
    status: 'Submitted',
    sectionType: 'Reading',
    serverNowUtc: '2026-09-11T10:00:00Z',
    answers: {},
    reviewFlags: {},
    lastAcceptedSequence: 0,
    snapshot: { examName, sections: [] },
  }
}

function renderRoute(path = '/results/attempt-1') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/results/:attemptId" element={<ResultPage />} />
        <Route path="/" element={<div>Practice library route</div>} />
      </Routes>
    </MemoryRouter>,
  )
}

function deferredResponse() {
  let resolve!: (value: Response) => void
  const promise = new Promise<Response>((done) => { resolve = done })
  return { promise, resolve }
}

describe('ResultPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    localStorage.clear()
  })

  it('keeps 404 and 403 result failures privacy-preserving and non-retryable', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('', { status: 404 })))
    renderRoute()

    expect(await screen.findByRole('heading', { name: 'That result is not available' })).toBeTruthy()
    expect(screen.getByText('The test may have been sat on another device, or under a different account.')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull()
  })

  it('shows a retry action for network errors and reloads without stale failure text', async () => {
    const fetchMock = vi.fn()
      .mockRejectedValueOnce(new TypeError('offline'))
      .mockResolvedValueOnce(Response.json(attempt('attempt-1')))
    vi.stubGlobal('fetch', fetchMock)
    renderRoute()

    expect(await screen.findByRole('heading', { name: 'We could not load your result' })).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))

    expect(await screen.findByText('Loaded report shell for attempt-1')).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'We could not load your result' })).toBeNull()
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('shows a retry action for 5xx and 429 responses', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response('', { status: 503 }))
      .mockResolvedValueOnce(new Response('', { status: 429 }))
    vi.stubGlobal('fetch', fetchMock)
    const { unmount } = renderRoute()

    expect(await screen.findByRole('heading', { name: 'We could not load your result' })).toBeTruthy()
    unmount()
    renderRoute('/results/attempt-2')
    expect(await screen.findByRole('heading', { name: 'We could not load your result' })).toBeTruthy()
  })

  it('aborts and ignores an older result request when the route attempt changes', async () => {
    const first = deferredResponse()
    const fetchMock = vi.fn()
      .mockReturnValueOnce(first.promise)
      .mockResolvedValueOnce(Response.json(attempt('attempt-2', 'Second exam')))
    vi.stubGlobal('fetch', fetchMock)

    const router = createMemoryRouter([
      { path: '/results/:attemptId', element: <ResultPage /> },
    ], { initialEntries: ['/results/attempt-1'] })
    render(<RouterProvider router={router} />)

    expect(screen.getByText('Loading your result...')).toBeTruthy()
    await act(async () => { await router.navigate('/results/attempt-2') })

    expect(await screen.findByText('Loaded report shell for attempt-2')).toBeTruthy()
    first.resolve(Response.json(attempt('attempt-1', 'First exam')))

    await waitFor(() => expect(screen.queryByText('Loaded report shell for attempt-1')).toBeNull())
    const firstCallInit = fetchMock.mock.calls[0][1] as RequestInit
    expect(firstCallInit.signal).toBeInstanceOf(AbortSignal)
    expect((firstCallInit.signal as AbortSignal).aborted).toBe(true)
  })

  it('does not carry review mode across an attempt route change', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json(attempt('attempt-1', 'First exam')))
      .mockResolvedValueOnce(Response.json(attempt('attempt-2', 'Second exam')))
    vi.stubGlobal('fetch', fetchMock)

    const router = createMemoryRouter([
      { path: '/results/:attemptId', element: <ResultPage /> },
    ], { initialEntries: ['/results/attempt-1'] })
    render(<RouterProvider router={router} />)

    expect(await screen.findByText('Loaded report shell for attempt-1')).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Review mocked answers' }))
    expect(screen.getByText('Reviewing answers for attempt-1')).toBeTruthy()

    await act(async () => { await router.navigate('/results/attempt-2') })

    expect(await screen.findByText('Loaded report shell for attempt-2')).toBeTruthy()
    expect(screen.queryByText('Reviewing answers for attempt-1')).toBeNull()
    expect(screen.queryByText('Reviewing answers for attempt-2')).toBeNull()
  })

})
