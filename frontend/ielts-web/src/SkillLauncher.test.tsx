import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { SkillLauncher, type LauncherMode } from './SkillLauncher'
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
  exam('A whole sitting', section('Listening'), section('Reading'), section('Writing')),
]

function renderLibrary(selectedSkill: LauncherMode, exams = library) {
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
  })

  it('offers a start button for every paper it lists, and no dead ones', () => {
    renderLibrary('Listening')

    const buttons = screen.getAllByRole('button', { name: /^Start Listening$/ })
    expect(buttons).toHaveLength(2)
    expect(buttons.every((button) => !(button as HTMLButtonElement).disabled)).toBe(true)
    expect(screen.queryByRole('button', { name: 'Not available' })).toBeNull()
  })

  // Two sections is the minimum the full-test session can advance through.
  it('keeps a single-skill paper out of the full test tab', () => {
    renderLibrary('Full')

    expect(screen.getByRole('heading', { name: 'A whole sitting' })).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Reading only' })).toBeNull()
  })

  it('says the skill has nothing published rather than showing an empty page', () => {
    renderLibrary('Writing', [exam('Reading only', section('Reading'))])

    expect(screen.getByText('No published exam has a Writing section yet.')).toBeTruthy()
  })

  it('still says the library is empty when it is', () => {
    renderLibrary('Reading', [])

    expect(screen.getByText('No published practice exam is available.')).toBeTruthy()
  })
})
