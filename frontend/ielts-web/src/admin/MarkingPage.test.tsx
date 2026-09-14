import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MarkingPage } from './MarkingPage'
import { adminFetch, type WritingQueueAttempt, type WritingQueuePage, type WritingSubmissionDetails } from './api'

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>()
  return { ...actual, adminFetch: vi.fn() }
})

const examA = '10000000-0000-0000-0000-000000000001'
const examB = '10000000-0000-0000-0000-000000000002'
const examOptions = [
  { id: examA, label: 'IELTS-001 — Academic Practice' },
  { id: examB, label: 'IELTS-002 — General Training Practice' },
]

function attempt(number: number, examId = examA): WritingQueueAttempt {
  return {
    attemptId: `attempt-${number}`,
    examId,
    examVersionId: `version-${number}`,
    examCode: examId === examA ? 'IELTS-001' : 'IELTS-002',
    examName: examId === examA ? 'Academic Practice' : 'General Training Practice',
    candidateId: `candidate-${number}`,
    candidateName: `Candidate ${number}`,
    candidateEmail: `candidate${number}@ielts.test`,
    submittedAtUtc: '2026-09-11T08:00:00Z',
    status: 'PendingReview',
    taskCount: 2,
    markedTaskCount: 0,
    tasks: [
      {
        id: `task-${number}-1`,
        taskNumber: 1,
        wordCount: 180,
        submittedAtUtc: '2026-09-11T08:00:00Z',
        status: 'PendingReview',
        overallBand: null,
        markedAtUtc: null,
        markedBy: null,
      },
    ],
  }
}

function pageBody(partial: Partial<WritingQueuePage>): WritingQueuePage {
  return {
    attempts: [],
    page: 0,
    size: 25,
    totalCount: 0,
    examOptions,
    ...partial,
  }
}

function ok(body: WritingQueuePage) {
  return Promise.resolve(new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  }))
}


function submissionDetails(): WritingSubmissionDetails {
  return {
    id: 'task-1-1',
    attemptId: 'attempt-1',
    examId: examA,
    examVersionId: 'version-1',
    questionId: 'question-1',
    taskNumber: 1,
    wordCount: 180,
    submittedAtUtc: '2026-09-11T08:00:00Z',
    status: 'PendingReview',
    overallBand: null,
    markedAtUtc: null,
    markedBy: null,
    essayText: 'This is my essay.',
    mode: null,
    taskAchievement: null,
    coherenceCohesion: null,
    lexicalResource: null,
    grammaticalRange: null,
    feedback: null,
    examCode: 'IELTS-001',
    examName: 'Academic Practice',
    candidateId: 'candidate-1',
    candidateName: 'Candidate 1',
    candidateEmail: 'candidate1@ielts.test',
    attemptTasks: attempt(1).tasks,
    criterionFeedback: null,
    annotations: [],
  }
}

function jsonResponse(body: unknown, status = 200) {
  return Promise.resolve(new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  }))
}

function deferredResponse() {
  let resolve!: (value: Response) => void
  const promise = new Promise<Response>((done) => { resolve = done })
  return { promise, resolve }
}

function mockedAdminFetch() {
  return vi.mocked(adminFetch)
}

function requestedUrls() {
  return mockedAdminFetch().mock.calls.map(([url]) => String(url))
}

function renderPage() {
  render(<MemoryRouter><MarkingPage /></MemoryRouter>)
}

afterEach(() => {
  vi.useRealTimers()
  cleanup()
  vi.clearAllMocks()
})

describe('MarkingPage queue paging', () => {
  it('renders the server page metadata and requests the next page', async () => {
    mockedAdminFetch()
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(26)], page: 1, totalCount: 26 })))

    renderPage()

    expect(await screen.findByText('Candidate 1')).toBeTruthy()
    expect(screen.getByText(/Page 1 of 2/)).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Next' }))

    expect(await screen.findByText('Candidate 26')).toBeTruthy()
    expect(screen.getByText(/Page 2 of 2/)).toBeTruthy()
    expect(requestedUrls().at(-1)).toContain('page=1')
  })

  it('keeps page two selected after the initial search debounce settles', async () => {
    vi.useFakeTimers()
    mockedAdminFetch()
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(26)], page: 1, totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))

    renderPage()

    await act(async () => {
      await Promise.resolve()
      await Promise.resolve()
    })
    expect(screen.getByText('Candidate 1')).toBeTruthy()

    fireEvent.click(screen.getByRole('button', { name: 'Next' }))
    await act(async () => {
      await Promise.resolve()
      await Promise.resolve()
    })
    expect(screen.getByText('Candidate 26')).toBeTruthy()

    await act(async () => {
      await vi.advanceTimersByTimeAsync(300)
    })

    expect(screen.getByText(/Page 2 of 2/)).toBeTruthy()
    expect(requestedUrls().at(-1)).toContain('page=1')
  })

  it('resets pagination to the first page when the status filter changes', async () => {
    mockedAdminFetch()
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(26)], page: 1, totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(99)], totalCount: 1 })))

    renderPage()
    expect(await screen.findByText('Candidate 1')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Next' }))
    expect(await screen.findByText('Candidate 26')).toBeTruthy()

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'Marked')

    await waitFor(() => expect(requestedUrls().at(-1)).toContain('status=Marked'))
    expect(requestedUrls().at(-1)).toContain('page=0')
    expect(await screen.findByText('Candidate 99')).toBeTruthy()
  })

  it('ignores an older queue response that resolves after a newer filter request', async () => {
    const slowPage = deferredResponse()
    mockedAdminFetch()
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))
      .mockReturnValueOnce(slowPage.promise)
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(77)], totalCount: 1 })))

    renderPage()
    expect(await screen.findByText('Candidate 1')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Next' }))
    await waitFor(() => expect(mockedAdminFetch()).toHaveBeenCalledTimes(2))

    await userEvent.selectOptions(screen.getByLabelText('Status'), 'Marked')
    expect(await screen.findByText('Candidate 77')).toBeTruthy()

    slowPage.resolve(new Response(JSON.stringify(pageBody({ attempts: [attempt(26)], page: 1, totalCount: 26 })), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    }))

    await waitFor(() => expect(screen.queryByText('Candidate 26')).toBeNull())
    expect(screen.getByText('Candidate 77')).toBeTruthy()
  })

  it('uses the server exam facet even when the current page has no attempts', async () => {
    mockedAdminFetch().mockReturnValueOnce(ok(pageBody({ attempts: [], totalCount: 0, examOptions })))

    renderPage()

    expect(await screen.findByRole('option', { name: 'IELTS-002 — General Training Practice' })).toBeTruthy()
    expect(screen.getByText('Nothing to mark.')).toBeTruthy()
  })

  it('clamps an out-of-range page after the total count shrinks', async () => {
    mockedAdminFetch()
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 26 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [], page: 1, totalCount: 1 })))
      .mockReturnValueOnce(ok(pageBody({ attempts: [attempt(1)], totalCount: 1 })))

    renderPage()
    expect(await screen.findByText('Candidate 1')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Next' }))

    await waitFor(() => expect(mockedAdminFetch()).toHaveBeenCalledTimes(3))
    await waitFor(() => expect(requestedUrls().at(-1)).toContain('page=0'))
    expect(screen.queryByText(/Page 2 of 1/)).toBeNull()
    expect(screen.getByText(/Page 1 of 1/)).toBeTruthy()
  })
})


describe('MarkingPage shared adapter', () => {
  it('uses the injected request for queue, submission details and private prompt loading', async () => {
    const request = vi.fn()
      .mockReturnValueOnce(jsonResponse(pageBody({ attempts: [attempt(1)], totalCount: 1 })))
      .mockReturnValueOnce(jsonResponse(submissionDetails()))
      .mockReturnValueOnce(jsonResponse({
        sections: [{
          parts: [{
            questionGroups: [{
              questions: [{ id: 'question-1', definitionJson: JSON.stringify({ prompt: 'Write about the chart.' }) }],
            }],
          }],
        }],
      }))

    render(<MemoryRouter><MarkingPage request={request} backPath="/classes/class-1" classLabel="Class A" /></MemoryRouter>)

    expect(await screen.findByText('Candidate 1')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Back' }).getAttribute('href')).toBe('/classes/class-1')
    await userEvent.click(screen.getByRole('button', { name: /Task 1/ }))

    expect(await screen.findByText('Write about the chart.')).toBeTruthy()
    expect(request.mock.calls.map(([url]) => String(url))).toEqual([
      expect.stringContaining('/api/admin/marking/writing/page?'),
      '/api/admin/marking/writing/task-1-1',
      `/api/catalog/exams/${examA}/versions/version-1`,
    ])
  })

  it('locks the exam filter when a class workspace supplies a fixed exam', async () => {
    const request = vi.fn().mockReturnValue(jsonResponse(pageBody({ attempts: [], totalCount: 0 })))

    render(
      <MemoryRouter>
        <MarkingPage request={request} lockedExam={{ id: examB, label: 'IELTS-002 — General Training Practice' }} />
      </MemoryRouter>,
    )

    expect(await screen.findByText('IELTS-002 — General Training Practice')).toBeTruthy()
    expect(screen.queryByLabelText('Exam')).toBeNull()
    expect(String(request.mock.calls[0][0])).toContain(`examId=${examB}`)
  })
})
