import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QuestionNavBar } from './QuestionNavBar'

const groups = [
  { id: 'p1', label: 'Passage 1', questions: [{ id: 'q1', number: 1 }, { id: 'q2', number: 2 }] },
  { id: 'p2', label: 'Passage 2', questions: [{ id: 'q3', number: 3 }] },
]

function renderBar(currentQuestionId: string, onQuestion = vi.fn()) {
  render(
    <QuestionNavBar
      groups={groups}
      answers={{ q1: 'True' }}
      reviewFlags={{ q2: true }}
      currentQuestionId={currentQuestionId}
      onQuestion={onQuestion}
    />,
  )
  return onQuestion
}

describe('QuestionNavBar', () => {
  // The state has to be readable without seeing the colour, which is the
  // accessibility rule this bar exists under.
  it('says answered, flagged and current in each tile’s label', () => {
    renderBar('q1')

    expect(screen.getByLabelText(/Question 1, answered, current question/)).toBeTruthy()
    expect(screen.getByLabelText(/Question 2, not answered, marked for review/)).toBeTruthy()
    expect(screen.getByLabelText(/Question 3, not answered/)).toBeTruthy()
  })

  it('jumps to the question whose tile is pressed', async () => {
    const onQuestion = renderBar('q1')
    await userEvent.click(screen.getByLabelText(/Question 3/))

    expect(onQuestion).toHaveBeenCalledWith('q3')
  })

  // Stepping has to cross a passage boundary: the last question of one passage
  // is followed by the first of the next, not by nothing.
  it('steps forward across groups', async () => {
    const onQuestion = renderBar('q2')
    await userEvent.click(screen.getByRole('button', { name: /Go to question 3/ }))

    expect(onQuestion).toHaveBeenCalledWith('q3')
  })

  it('steps backward across groups', async () => {
    const onQuestion = renderBar('q3')
    await userEvent.click(screen.getByRole('button', { name: /Go to question 2/ }))

    expect(onQuestion).toHaveBeenCalledWith('q2')
  })

  it('disables Previous on the first question and Next on the last', () => {
    const { unmount } = render(
      <QuestionNavBar
        groups={groups} answers={{}} reviewFlags={{}}
        currentQuestionId="q1" onQuestion={vi.fn()}
      />,
    )
    expect(screen.getByRole('button', { name: /first question/ }).hasAttribute('disabled')).toBe(true)
    unmount()

    renderBar('q3')
    expect(screen.getByRole('button', { name: /last question/ }).hasAttribute('disabled')).toBe(true)
  })
})
