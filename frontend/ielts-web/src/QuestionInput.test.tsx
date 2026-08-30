import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { QuestionInput } from './ReadingWorkspace'
import type { AnswerValue, Question } from './examTypes'

/**
 * The layer that turns what a candidate does into the answer that gets marked.
 * Everything here is a rule a real IELTS delivery has, and getting one wrong
 * costs a candidate a mark they earned.
 */
function question(type: string, definition: object = {}): Question {
  return { id: 'q-1', number: 7, type, definitionJson: JSON.stringify(definition) }
}

function renderInput(q: Question, value?: AnswerValue, disabled = false) {
  const onChange = vi.fn<(value: AnswerValue) => void>()
  render(<QuestionInput question={q} value={value} disabled={disabled} onChange={onChange} />)
  return onChange
}

describe('True/False/Not Given', () => {
  const tfng = question('TrueFalseNotGiven', { prompt: 'The chart shows a rise.' })

  it('offers the three answers and reports the one chosen', async () => {
    const onChange = renderInput(tfng)

    await userEvent.click(screen.getByRole('radio', { name: /^FALSE$/ }))

    expect(onChange).toHaveBeenCalledExactlyOnceWith('False')
  })

  it('clears the answer when the chosen option is clicked again', async () => {
    // Deselecting matters: leaving a question blank is a real choice, and an
    // answer picked by accident must be undoable without reloading.
    const onChange = renderInput(tfng, 'True')

    await userEvent.click(screen.getByRole('radio', { name: /^TRUE$/ }))

    expect(onChange).toHaveBeenCalledExactlyOnceWith('')
  })

  it('clears the answer from the keyboard as well as the mouse', async () => {
    const onChange = renderInput(tfng, 'Not Given')

    screen.getByRole('radio', { name: /^NOT GIVEN$/ }).focus()
    await userEvent.keyboard(' ')

    expect(onChange).toHaveBeenCalledExactlyOnceWith('')
  })

  it('takes nothing once the attempt can no longer be answered', async () => {
    const onChange = renderInput(tfng, undefined, true)

    const option = screen.getByRole<HTMLInputElement>('radio', { name: /^TRUE$/ })
    expect(option.disabled).toBe(true)
    await userEvent.click(option)

    expect(onChange).not.toHaveBeenCalled()
  })
})

describe('Choose TWO letters', () => {
  const multi = question('MultipleSelect', {
    prompt: 'Which TWO does the writer mention?',
    maxSelections: 2,
    options: [
      { id: 'A', label: 'Rainfall' },
      { id: 'B', label: 'Soil' },
      { id: 'C', label: 'Wind' },
    ],
  })

  it('reports the selection as a list, not a single value', async () => {
    const onChange = renderInput(multi, ['A'])

    await userEvent.click(screen.getByRole('checkbox', { name: 'C. Wind' }))

    expect(onChange).toHaveBeenCalledExactlyOnceWith(['A', 'C'])
  })

  it('locks the remaining options once the allowed number is chosen', async () => {
    // A third tick must not silently replace one of the two: the candidate has
    // to take one back themselves, exactly as on the real delivery.
    const onChange = renderInput(multi, ['A', 'B'])

    const third = screen.getByRole<HTMLInputElement>('checkbox', { name: 'C. Wind' })
    expect(third.disabled).toBe(true)
    await userEvent.click(third)

    expect(onChange).not.toHaveBeenCalled()
    expect(screen.getByText('2 of 2 selected')).toBeTruthy()
  })

  it('lets a chosen option be taken back while at the limit', async () => {
    const onChange = renderInput(multi, ['A', 'B'])

    await userEvent.click(screen.getByRole('checkbox', { name: 'B. Soil' }))

    expect(onChange).toHaveBeenCalledExactlyOnceWith(['A'])
  })
})

describe('Gap fill', () => {
  it('reports what was typed, one change at a time', async () => {
    const onChange = renderInput(question('GapFill', { prompt: 'Complete the sentence.' }), '')

    await userEvent.type(screen.getByRole('textbox'), 'ab')

    // Each keystroke is its own mutation; the component holds no draft of its own.
    expect(onChange).toHaveBeenNthCalledWith(1, 'a')
    expect(onChange).toHaveBeenNthCalledWith(2, 'b')
  })

  it('shows an existing answer rather than an empty box', () => {
    renderInput(question('GapFill'), 'limestone')

    expect(screen.getByRole<HTMLInputElement>('textbox').value).toBe('limestone')
  })
})

describe('an unknown question type', () => {
  it('says so instead of rendering a control that answers nothing', () => {
    renderInput(question('SomethingNewFromTheImporter'))

    expect(screen.getByText('This question type is not available.')).toBeTruthy()
  })
})
