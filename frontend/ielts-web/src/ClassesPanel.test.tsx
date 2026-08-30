import { describe, expect, it, vi, beforeEach } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { ClassesPanel } from './ClassesPanel'
import type { StudentClass } from './candidateAuth'
import type { ExamSummary } from './examTypes'

vi.mock('./candidateAuth', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./candidateAuth')>()),
  joinClass: vi.fn(),
}))

const { joinClass } = await import('./candidateAuth')

const readingExam: ExamSummary = {
  examId: 'exam-1',
  code: 'CAM-READING-TEST-01',
  name: 'Academic Reading Practice Test 1',
  examVersionId: 'version-1',
  versionNumber: 1,
  sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 3, questionCount: 40 }],
}

function aClass(overrides: Partial<StudentClass> = {}): StudentClass {
  return {
    classId: 'class-1',
    name: 'Evening Academic Group',
    archived: false,
    assignments: [{
      examId: 'exam-1',
      examVersionId: 'version-1',
      examCode: 'CAM-READING-TEST-01',
      examName: 'Academic Reading Practice Test 1',
      assignedAt: '2026-08-30T10:00:00Z',
    }],
    ...overrides,
  }
}

function renderPanel(classes: StudentClass[], onStart = vi.fn(), onJoined = vi.fn()) {
  render(
    <ClassesPanel
      classes={classes}
      exams={[readingExam]}
      busy={false}
      onJoined={onJoined}
      onStart={onStart}
    />,
  )
  return { onStart, onJoined }
}

describe('ClassesPanel', () => {
  beforeEach(() => {
    vi.mocked(joinClass).mockReset()
  })

  it('starts the paper the teacher set, in the skill it holds', async () => {
    const { onStart } = renderPanel([aClass()])

    await userEvent.click(screen.getByRole('button', { name: 'Start Reading' }))

    expect(onStart).toHaveBeenCalledWith(readingExam, 'Reading')
  })

  // A version can be withdrawn or replaced after being set. A button that fails
  // is worse than saying so.
  it('says a paper it cannot find is unavailable rather than offering a dead button', () => {
    renderPanel([aClass({
      assignments: [{
        examId: 'gone', examVersionId: 'withdrawn', examCode: 'GONE',
        examName: 'Withdrawn paper', assignedAt: '2026-08-30T10:00:00Z',
      }],
    })])

    expect(screen.getByText('Not available right now')).toBeTruthy()
    expect(screen.queryByRole('button', { name: /^Start/ })).toBeNull()
  })

  it('does not offer to start anything in an archived class', () => {
    renderPanel([aClass({ archived: true })])

    expect((screen.getByRole('button', { name: 'Start Reading' }) as HTMLButtonElement).disabled).toBe(true)
    expect(screen.getByText('Archived')).toBeTruthy()
  })

  it('tells a student in no class what to do about it', () => {
    renderPanel([])

    expect(screen.getByText('You are not in a class yet. Enter the code your teacher gave you.')).toBeTruthy()
  })

  it('reloads the list after joining, and shows why a code was refused', async () => {
    vi.mocked(joinClass).mockResolvedValueOnce({ ok: false, error: 'That class code is not open for joining.' })
    const { onJoined } = renderPanel([])

    await userEvent.type(screen.getByLabelText('Class code'), 'ABC123')
    await userEvent.click(screen.getByRole('button', { name: 'Join class' }))

    expect(screen.getByRole('alert').textContent).toBe('That class code is not open for joining.')
    expect(onJoined).not.toHaveBeenCalled()

    vi.mocked(joinClass).mockResolvedValueOnce({ ok: true })
    await userEvent.click(screen.getByRole('button', { name: 'Join class' }))

    expect(onJoined).toHaveBeenCalledOnce()
  })
})
