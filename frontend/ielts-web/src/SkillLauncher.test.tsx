import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { SkillLauncher, type LauncherMode } from './SkillLauncher'
import type { AttemptHistoryEntry } from './candidateAuth'
import type { ExamSummary } from './examTypes'

function section(type: string, questionCount = 40) {
  return { type, durationSeconds: 3600, partCount: 4, questionCount }
}

function exam(name: string, ...sections: ReturnType<typeof section>[]): ExamSummary {
  return {
    examId: `id-${name}`,
    code: name.toUpperCase().replace(/\s+/g, '-'),
    name,
    examVersionId: `version-${name}`,
    versionNumber: 1,
    sections,
  }
}

const library = [
  exam('Reading only', section('Reading')),
  exam('Listening only', section('Listening')),
  exam('Speaking only', section('Speaking', 11)),
  exam('Two-section trial', section('Listening'), section('Reading')),
  exam('A whole sitting', section('Listening'), section('Reading'), section('Writing')),
  exam('Writing single prompt', { type: 'Writing', durationSeconds: 3600, partCount: 1, questionCount: 1 }),
]

function historyEntry(exam: ExamSummary, status: string, sectionType = 'Reading', testSessionId: string | null = null): AttemptHistoryEntry {
  return {
    attemptId: `${exam.examVersionId}-${sectionType}-${status}`,
    examId: exam.examId,
    examVersionId: exam.examVersionId,
    sectionType,
    status,
    createdAt: '2026-09-11T10:00:00Z',
    startedAtUtc: '2026-09-11T10:01:00Z',
    submittedAtUtc: status === 'Submitted' || status === 'Expired' ? '2026-09-11T11:00:00Z' : null,
    testSessionId,
  }
}

function renderLibrary(selectedSkill: LauncherMode, exams = library, history?: AttemptHistoryEntry[]) {
  render(
    <SkillLauncher
      exams={exams}
      candidateName=""
      selectedSkill={selectedSkill}
      busy={false}
      message=""
      onCandidateNameChange={vi.fn()}
      onSelectSkill={vi.fn()}
      onStart={vi.fn()}
      onStartFullTest={vi.fn()}
      history={history}
    />,
  )
}

describe('SkillLauncher', () => {
  // Every exam used to be listed under every skill, greyed out. With a library
  // of any size that buries the papers the tab can actually start.
  it('lists only the papers the chosen skill can start', () => {
    renderLibrary('Reading')

    expect(screen.getByRole('heading', { name: 'Reading only' })).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Listening only' })).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Speaking only' })).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Writing single prompt' })).toBeNull()
  })

  it('offers a start button for every paper it lists, and no dead ones', () => {
    renderLibrary('Listening')

    const buttons = screen.getAllByRole('button', { name: /^Start Listening$/ })
    expect(buttons).toHaveLength(3)
    expect(buttons.every((button) => !(button as HTMLButtonElement).disabled)).toBe(true)
    expect(screen.queryByRole('button', { name: 'Not available' })).toBeNull()
  })

  it('keeps papers without all three core skills out of the full test tab', () => {
    renderLibrary('Full')

    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Reading only' })).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Two-section trial' })).toBeNull()
  })

  it('says the skill has nothing published rather than showing an empty page', () => {
    renderLibrary('Writing', [exam('Reading only', section('Reading'))])

    expect(screen.getByText('No published exam has a Writing section yet.')).toBeTruthy()
  })


  it('filters visible papers by search text', async () => {
    renderLibrary('Reading')

    await userEvent.type(screen.getByLabelText('Search papers'), 'whole')

    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Reading only' })).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Two-section trial' })).toBeNull()
  })

  it('shows signed-in status filters from optional attempt history', async () => {
    const readingOnly = library[0]
    const wholeSitting = library[4]
    renderLibrary('Reading', library, [
      historyEntry(readingOnly, 'Submitted'),
      historyEntry(wholeSitting, 'InProgress'),
    ])

    await userEvent.selectOptions(screen.getByLabelText('Completion status'), 'completed')

    expect(screen.getByRole('heading', { name: 'Reading only' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'A whole sitting' })).toBeNull()
    expect(screen.queryByRole('heading', { name: 'Two-section trial' })).toBeNull()

    await userEvent.selectOptions(screen.getByLabelText('Completion status'), 'in-progress')

    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Reading only' })).toBeNull()
  })


  it('requires all full-test sections to be finished in the same test session for completed filtering', async () => {
    const wholeSitting = library[4]
    renderLibrary('Full', library, [
      historyEntry(wholeSitting, 'Submitted', 'Listening', 'session-a'),
      historyEntry(wholeSitting, 'Submitted', 'Reading', 'session-b'),
      historyEntry(wholeSitting, 'Submitted', 'Writing', 'session-c'),
    ])

    await userEvent.selectOptions(screen.getByLabelText('Completion status'), 'completed')

    expect(screen.queryByRole('heading', { name: 'A whole sitting' })).toBeNull()
    expect(screen.getByText('No papers match this search or status filter.')).toBeTruthy()
  })

  it('shows a full test as completed when one non-null session finished all core skills', async () => {
    const wholeSitting = library[4]
    renderLibrary('Full', library, [
      historyEntry(wholeSitting, 'Submitted', 'Listening', 'session-one'),
      historyEntry(wholeSitting, 'Submitted', 'Reading', 'session-one'),
      historyEntry(wholeSitting, 'Expired', 'Writing', 'session-one'),
    ])

    await userEvent.selectOptions(screen.getByLabelText('Completion status'), 'completed')

    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
  })

  it('uses careful Writing labels for a single-prompt paper', () => {
    renderLibrary('Writing')

    expect(screen.getByRole('heading', { name: 'Writing single prompt' })).toBeTruthy()
    expect(screen.getByText('Practise the Writing prompts available in this paper.')).toBeTruthy()
    expect(screen.getByText('1 writing prompt')).toBeTruthy()
    expect(screen.getByText('1 writing response')).toBeTruthy()
    expect(screen.queryByText(/Task 1 and Task 2/)).toBeNull()
  })

  it('uses exact duration text instead of rounded minute counts', () => {
    renderLibrary('Listening', [exam('Short sound check', { type: 'Listening', durationSeconds: 90, partCount: 1, questionCount: 1 })])

    expect(screen.getByText('1 min 30 sec')).toBeTruthy()
  })

  it('still says the library is empty when it is', () => {
    renderLibrary('Reading', [])

    expect(screen.getByText('No published practice exam is available.')).toBeTruthy()
  })
})
