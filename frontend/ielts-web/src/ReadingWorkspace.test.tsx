import { useState } from 'react'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { AnswerValue, Group, Section } from './examTypes'
import { ReadingWorkspace } from './ReadingWorkspace'
import { parseNoteCompletion } from './questionGroupKinds'

afterEach(cleanup)

// Same persisted shape as the London Underground group: the notes live in
// instructions, while each single-blank GapFill repeats a sentence in its prompt.
function notesGroup(): Group {
  return {
    id: 'notes', title: 'short answer', contentJson: '{}',
    instructions: 'Complete the notes below. Choose ONE WORD ONLY from the passage for each answer.\n\nTHE RAILWAY\n\nThe problem\n• The (1) ......... grew rapidly.\n• The streets were busy.\n\nThe solution\n• New homes were built in the (2) .........\n• (3) ......... supported the idea.\n• The company needed (4) .........\n• Articles appeared in the (5) .........\n\nConstruction\n• The tunnel was covered with (6) .........',
    questions: Array.from({ length: 6 }, (_, i) => ({
      id: `q${i + 1}`, number: i + 1, type: 'GapFill',
      definitionJson: JSON.stringify({ prompt: `Repeated question ${i + 1}`, blankId: `blank-${i + 1}`, blanks: [{ id: `blank-${i + 1}`, label: 'Answer' }] }),
    })),
  }
}

function setup(group = notesGroup(), disabled = false) {
  const onAnswer = vi.fn()
  const onReview = vi.fn()
  const section: Section = { id: 'reading', type: 'Reading', durationSeconds: 3600,
    parts: [{ id: 'p1', number: 1, title: 'Passage 1', questionGroups: [group] }] }
  function Harness() {
    const [answers, setAnswers] = useState<Record<string, AnswerValue>>({ q2: 'saved answer' })
    const [flags, setFlags] = useState<Record<string, boolean>>({})
    return <ReadingWorkspace section={section} answers={answers} reviewFlags={flags} disabled={disabled}
      highlights={[]} notes={[]} onCreateHighlight={vi.fn()} onRemoveHighlight={vi.fn()} onAddNote={vi.fn()} onRemoveNote={vi.fn()}
      onAnswer={(id, value) => { onAnswer(id, value); setAnswers((old) => ({ ...old, [id]: value })) }}
      onReview={(id, flagged) => { onReview(id, flagged); setFlags((old) => ({ ...old, [id]: flagged })) }} />
  }
  render(<Harness />)
  return { onAnswer, onReview, region: screen.getByRole('region', { name: 'Reading questions' }) }
}

describe('Reading note completion', () => {
  it('renders six inputs inside the notes without duplicating the question cards', () => {
    const { region } = setup()
    expect(within(region).getByRole('heading', { name: 'Questions 1–6' })).toBeTruthy()
    expect(within(region).getAllByRole('textbox')).toHaveLength(6)
    const input = within(region).getByRole('textbox', { name: 'Question 1 answer' })
    expect(input.closest('p')?.textContent).toContain('grew rapidly.')
    expect(input.closest('p')?.textContent).toContain('\n• The streets were busy.')
    expect(region.textContent).not.toContain('Repeated question')
    expect(region.textContent).not.toContain('short answer')
    expect(region.textContent).toContain('ONE WORD ONLY')
    expect(region.querySelectorAll('.reading-question')).toHaveLength(0)
  })

  it('restores answers, uses original question ids, and clears answers through the existing callback', async () => {
    const { onAnswer } = setup()
    const input = screen.getByRole<HTMLInputElement>('textbox', { name: 'Question 2 answer' })
    expect(input.value).toBe('saved answer')
    await userEvent.clear(input)
    expect(onAnswer).toHaveBeenLastCalledWith('q2', '')
    await userEvent.type(input, 'town')
    expect(onAnswer).toHaveBeenLastCalledWith('q2', 'town')
    expect(screen.getByRole('button', { name: 'Question 2, answered, current question' })).toBeTruthy()
  })

  it('keeps per-question review controls and navigation flags', async () => {
    const { onReview } = setup()
    const review = screen.getByRole('button', { name: 'Mark question 3 for review' })
    await userEvent.click(review)
    expect(onReview).toHaveBeenLastCalledWith('q3', true)
    expect(review.getAttribute('aria-pressed')).toBe('true')
    expect(screen.getByRole('button', { name: /Question 3, not answered, marked for review/ })).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Remove review flag for question 3' }))
    expect(onReview).toHaveBeenLastCalledWith('q3', false)
  })

  it('scrolls to and focuses the selected inline input from the question palette', async () => {
    const scrollIntoView = vi.fn()
    const original = HTMLElement.prototype.scrollIntoView
    HTMLElement.prototype.scrollIntoView = scrollIntoView
    try {
      setup()
      await userEvent.click(screen.getByRole('button', { name: 'Question 5, not answered' }))
      await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('textbox', { name: 'Question 5 answer' })))
      expect(scrollIntoView).toHaveBeenCalled()
    } finally {
      HTMLElement.prototype.scrollIntoView = original
    }
  })

  it('locks inline answers and flags when the attempt is disabled', async () => {
    const { onAnswer, onReview } = setup(notesGroup(), true)
    const input = screen.getByRole<HTMLInputElement>('textbox', { name: 'Question 1 answer' })
    const review = screen.getByRole<HTMLButtonElement>('button', { name: 'Mark question 1 for review' })
    expect(input.disabled).toBe(true)
    expect(review.disabled).toBe(true)
    await userEvent.type(input, 'x')
    await userEvent.click(review)
    expect(onAnswer).not.toHaveBeenCalled()
    expect(onReview).not.toHaveBeenCalled()
  })

  it('maps by explicit number, not question array position', () => {
    const group = notesGroup()
    group.questions.reverse()
    const { onAnswer } = setup(group)
    fireEvent.change(screen.getByRole('textbox', { name: 'Question 1 answer' }), { target: { value: 'correct id' } })
    expect(onAnswer).toHaveBeenCalledWith('q1', 'correct id')
  })

  it.each([
    ['missing marker', (g: Group) => { g.instructions = g.instructions.replace('(6) .........', 'something') }],
    ['duplicate marker', (g: Group) => { g.instructions = g.instructions.replace('(6)', '(1)') }],
    ['unknown marker', (g: Group) => { g.instructions = g.instructions.replace('(6)', '(99)') }],
    ['duplicate question number', (g: Group) => { g.questions[5].number = 1 }],
    ['mixed question types', (g: Group) => { g.questions[0].type = 'UnknownType' }],
    ['question image', (g: Group) => { g.questions[0].definitionJson = JSON.stringify({ prompt: 'See the diagram', image: { url: '/media/map.png', alt: 'Map' } }) }],
    ['multiple blanks', (g: Group) => { g.questions[0].definitionJson = JSON.stringify({ blanks: [{ id: 'a' }, { id: 'b' }] }) }],
    ['ordinary short answers', (g: Group) => { g.instructions = 'Answer the questions below. ONE WORD ONLY.' }],
  ] as const)('keeps the existing cards for %s rather than hiding questions', (_name, change) => {
    const group = notesGroup()
    change(group)
    const { region } = setup(group)
    expect(region.querySelectorAll('.reading-question')).toHaveLength(6)
    expect(within(region).getAllByRole('textbox')).toHaveLength(group.questions.filter((q) => q.type === 'GapFill').length)
  })

  it('rejects duplicate question ids without attempting inline conversion', () => {
    const group = notesGroup()
    group.questions[5].id = 'q1'
    expect(parseNoteCompletion(group)).toBeNull()
  })

  it('keeps the existing structured summary word-bank renderer', () => {
    const group = notesGroup()
    group.questions = [{ id: 'q1', number: 1, type: 'GapFill', definitionJson: JSON.stringify({ summaryTemplate: 'The train reaches {{gap1}}.', blankIndex: 0, wordBank: ['town', 'village'] }) }]
    group.instructions = 'Choose a word from the box.'
    const { region, onAnswer } = setup(group)
    expect(within(region).queryAllByRole('textbox')).toHaveLength(0)
    fireEvent.change(within(region).getByRole('combobox', { name: 'Blank 1' }), { target: { value: 'town' } })
    expect(onAnswer).toHaveBeenCalledWith('q1', 'town')
  })
})
