import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'

const recovery = vi.hoisted(() => ({ queue: vi.fn(), list: vi.fn(), remove: vi.fn(), renderWorkspace: vi.fn() }))
vi.mock('./indexedDbAttemptQueue', () => ({ queueMutationBatch: recovery.queue, getQueuedMutationBatches: recovery.list, removeQueuedMutationBatch: recovery.remove }))
vi.mock('./annotationsDb', () => ({ getHighlights: async () => [], getNotes: async () => [], putHighlight: vi.fn(), putNote: vi.fn(), deleteHighlight: vi.fn(), deleteNote: vi.fn() }))
vi.mock('./ReadingWorkspace', () => ({
  ReadingWorkspace: ({ answers, onAnswer, disabled }: { answers: Record<string, string>; onAnswer: (id: string, value: string) => void; disabled: boolean }) => {
    recovery.renderWorkspace()
    return <input aria-label="Answer" value={answers.q1 ?? ''} disabled={disabled} onChange={(event) => onAnswer('q1', event.target.value)} />
  },
  QuestionInput: () => null,
}))

const exam = { examId: 'exam', examVersionId: 'version', code: 'READ', name: 'Reading test', versionNumber: 1, sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 1, questionCount: 1 }] }
const attempt = { attemptId: 'attempt', status: 'InProgress', sectionType: 'Reading', lastAcceptedSequence: 0, answers: {}, reviewFlags: {}, serverNowUtc: new Date(0).toISOString(), targetEndAtUtc: new Date(3600_000).toISOString(), snapshot: { examName: 'Reading test', sections: [{ id: 'reading', type: 'Reading', durationSeconds: 3600, parts: [{ id: 'p1', number: 1, title: 'Passage 1', questionGroups: [{ id: 'g1', title: '', instructions: '', contentJson: '{}', questions: [{ id: 'q1', number: 1, type: 'GapFill', definitionJson: '{}' }] }] }] }] } }
const json = (body: unknown) => new Response(JSON.stringify(body), { status: 200 })
let transmit: ReturnType<typeof vi.fn>

async function start() {
  await act(async () => { render(<MemoryRouter><App /></MemoryRouter>) })
  await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Start Reading' })))
}

describe('candidate save status and scheduling', () => {
  beforeEach(() => {
    vi.useFakeTimers(); vi.setSystemTime(0); localStorage.clear()
    recovery.queue.mockReset().mockResolvedValue(undefined)
    recovery.list.mockReset().mockResolvedValue([])
    recovery.remove.mockReset().mockResolvedValue(undefined)
    recovery.renderWorkspace.mockClear()
    transmit = vi.fn().mockResolvedValue(json({ accepted: true, outcome: 'Accepted', status: 'InProgress', acceptedSequence: 1 }))
    vi.stubGlobal('fetch', vi.fn(async (input: string) => {
      if (input.endsWith('/answers/batch')) return transmit()
      if (input.endsWith('/api/time')) return json({ serverNowUtc: new Date(Date.now()).toISOString() })
      if (input.endsWith('/api/catalog/exams')) return json([exam])
      if (input.endsWith('/api/candidate/auth/config')) return json({ googleClientId: null })
      return json(attempt)
    }))
  })
  afterEach(() => { cleanup(); vi.useRealTimers(); vi.unstubAllGlobals() })

  it('starts a class paper through the existing engine even when absent from the public library', async () => {
    const baseFetch = fetch
    const requests = vi.fn((input: string, init?: RequestInit) => input.endsWith('/api/catalog/exams')
      ? Promise.resolve(json([])) : baseFetch(input, init))
    vi.stubGlobal('fetch', requests)
    await act(async () => { render(<MemoryRouter initialEntries={[{ pathname: '/', state: { classStart: { exam, skill: 'Reading' } } }]}><App /></MemoryRouter>) })
    expect(screen.getByLabelText('Answer')).toBeTruthy()
    expect(requests.mock.calls.filter(([path, init]) => path.endsWith('/api/attempts') && init?.method === 'POST')).toHaveLength(1)
  })

  it('resumes saved work rather than creating a parallel sitting from a class handoff', async () => {
    localStorage.setItem('ielts-prototype-attempt-id', 'attempt')
    const baseFetch = fetch
    const requests = vi.fn((input: string, init?: RequestInit) => baseFetch(input, init))
    vi.stubGlobal('fetch', requests)
    await act(async () => { render(<MemoryRouter initialEntries={[{ pathname: '/', state: { classStart: { exam, skill: 'Reading' } } }]}><App /></MemoryRouter>) })
    expect(screen.getByLabelText('Answer')).toBeTruthy()
    expect(requests.mock.calls.some(([path, init]) => path.endsWith('/api/attempts') && init?.method === 'POST')).toBe(false)
  })

  it('checkpoints locally before transmitting and does not mark newer edits saved from an older response', async () => {
    let acknowledge!: (response: Response) => void
    transmit.mockImplementation(() => new Promise<Response>((resolve) => { acknowledge = resolve }))
    await start()
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'first' } })
    await act(async () => vi.advanceTimersByTime(700))
    expect(recovery.queue).toHaveBeenCalledWith(expect.objectContaining({ sequence: 1, answerMutations: [{ questionId: 'q1', value: 'first' }] }))
    expect(screen.getByText(/Autosave:/).textContent).toContain('Saved on this device')
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'newer' } })
    await act(async () => acknowledge(json({ accepted: true, outcome: 'Accepted', status: 'InProgress', acceptedSequence: 1 })))
    expect(screen.getByText(/Autosave:/).textContent).not.toContain('Saved to server')
    expect(screen.getByLabelText('Answer')).toHaveProperty('value', 'newer')
  })

  it('distinguishes durable local recovery from a failed server sync', async () => {
    transmit.mockRejectedValue(new TypeError('Network offline'))
    await start()
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'offline answer' } })
    await act(async () => vi.advanceTimersByTime(700))
    expect(screen.getByText(/Autosave:/).textContent).toContain('Saved on this device')
    expect(screen.getByText(/Autosave:/).textContent).toContain('use Save to retry')
    expect(recovery.remove).not.toHaveBeenCalled()
  })

  it('never claims local durability or sends a batch when IndexedDB fails', async () => {
    recovery.queue.mockRejectedValue(new Error('Quota exceeded'))
    await start()
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'answer' } })
    await act(async () => vi.advanceTimersByTime(700))
    expect(screen.getByText(/Autosave:/).textContent).toContain('Local recovery storage is unavailable')
    expect(transmit).not.toHaveBeenCalled()
  })

  it('checkpoints a final-window edit before the deadline poll can replace answers', async () => {
    await start()
    act(() => vi.setSystemTime(3599_500))
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'last second' } })
    await act(async () => vi.advanceTimersByTime(0))
    expect(recovery.queue).toHaveBeenCalledWith(expect.objectContaining({ answerMutations: [{ questionId: 'q1', value: 'last second' }] }))
    expect(transmit).toHaveBeenCalledTimes(1)
  })

  it('does not restore an exited attempt from an in-flight expiry response', async () => {
    await start()
    const fetchBeforeExpiry = fetch
    let finish!: (response: Response) => void
    vi.stubGlobal('fetch', vi.fn((input: string) => input.endsWith('/api/attempts/attempt')
      ? new Promise<Response>((resolve) => { finish = resolve }) : fetchBeforeExpiry(input)))
    await act(async () => vi.advanceTimersByTime(3600_000))
    fireEvent.click(screen.getByRole('button', { name: /exit/i }))
    await act(async () => finish(json({ ...attempt, status: 'Expired' })))
    expect(screen.queryByLabelText('Answer')).toBeNull()
    expect(screen.getByRole('button', { name: 'Start Reading' })).toBeTruthy()
  })

  it('retries a saved full session after an offline startup without creating a new attempt', async () => {
    localStorage.setItem('ielts-test-session-id', 'saved-session')
    const baseFetch = fetch
    const sessionFetch = vi.fn().mockRejectedValueOnce(new TypeError('Offline')).mockResolvedValue(json({
      sessionId: 'saved-session', sections: ['Listening', 'Reading', 'Writing'], currentIndex: 1,
      currentSection: 'Reading', status: 'InProgress', attemptIds: ['listening', 'attempt'], currentAttemptId: 'attempt',
    }))
    const requests = vi.fn((input: string, init?: RequestInit) => input.endsWith('/api/test-sessions/saved-session')
      ? sessionFetch() : baseFetch(input, init))
    vi.stubGlobal('fetch', requests)
    await act(async () => { render(<MemoryRouter><App /></MemoryRouter>) })
    expect(screen.queryByLabelText('Answer')).toBeNull()
    await act(async () => { window.dispatchEvent(new Event('online')) })
    expect(sessionFetch).toHaveBeenCalledTimes(2)
    expect(screen.getByLabelText('Answer')).toBeTruthy()
    expect(localStorage.getItem('ielts-test-session-id')).toBe('saved-session')
    expect(requests.mock.calls.some(([, init]) => init?.method === 'POST')).toBe(false)
  })

  it('recognizes a duplicate acknowledgment after a lost accepted response', async () => {
    transmit.mockRejectedValueOnce(new TypeError('Response lost')).mockResolvedValue(json({ accepted: false, outcome: 'Duplicate', status: 'InProgress', acceptedSequence: 1 }))
    await start()
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'preserved' } })
    await act(async () => vi.advanceTimersByTime(700))
    await act(async () => { window.dispatchEvent(new Event('online')) })
    expect(screen.getByText(/Autosave:/).textContent).toContain('Saved to server')
    expect(screen.getByLabelText('Answer')).toHaveProperty('value', 'preserved')
  })

  it('checkpoints current edits on reconnect instead of overwriting them with a server snapshot', async () => {
    await start()
    fireEvent.change(screen.getByLabelText('Answer'), { target: { value: 'new unsaved edit' } })
    await act(async () => { window.dispatchEvent(new Event('online')) })
    expect(recovery.queue).toHaveBeenCalledWith(expect.objectContaining({ answerMutations: [{ questionId: 'q1', value: 'new unsaved edit' }] }))
    expect(screen.getByLabelText('Answer')).toHaveProperty('value', 'new unsaved edit')
  })

  it('does not render the question workspace again for idle countdown ticks', async () => {
    await start()
    recovery.renderWorkspace.mockClear()
    await act(async () => vi.advanceTimersByTime(3000))
    expect(recovery.renderWorkspace).not.toHaveBeenCalled()
  })
})
