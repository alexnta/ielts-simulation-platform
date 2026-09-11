import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AttemptHistory } from './AttemptHistory'
import type { AttemptHistoryEntry } from './candidateAuth'
import type { ExamSummary } from './examTypes'

const exam: ExamSummary = {
  examId: 'exam-1',
  code: 'READ-1',
  name: 'Reading Practice 1',
  examVersionId: 'version-1',
  versionNumber: 1,
  sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 3, questionCount: 40 }],
}

function entry(status: string, attemptId = `attempt-${status}`): AttemptHistoryEntry {
  return {
    attemptId,
    examId: exam.examId,
    examVersionId: exam.examVersionId,
    sectionType: 'Reading',
    status,
    createdAt: '2026-09-11T10:00:00Z',
    startedAtUtc: '2026-09-11T10:05:00Z',
    submittedAtUtc: status === 'Submitted' || status === 'Expired' ? '2026-09-11T11:00:00Z' : null,
    testSessionId: null,
  }
}

describe('AttemptHistory', () => {
  it('offers resume for in-progress attempts when the shell provides a handler', async () => {
    const onResume = vi.fn()
    render(
      <AttemptHistory
        entries={[entry('InProgress', 'attempt-live')]}
        exams={[exam]}
        onOpenResult={vi.fn()}
        onResume={onResume}
      />,
    )

    await userEvent.click(screen.getByRole('button', { name: 'Resume' }))

    expect(onResume).toHaveBeenCalledWith('attempt-live')
  })

  it('keeps result links for finished attempts', async () => {
    const onOpenResult = vi.fn()
    render(
      <AttemptHistory
        entries={[entry('Expired', 'attempt-expired')]}
        exams={[exam]}
        onOpenResult={onOpenResult}
      />,
    )

    await userEvent.click(screen.getByRole('button', { name: 'See result' }))

    expect(onOpenResult).toHaveBeenCalledWith('attempt-expired')
  })
})
