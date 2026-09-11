import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ComponentProps } from 'react'
import { SubmitDialog } from './SubmitDialog'

function renderDialog(overrides: Partial<ComponentProps<typeof SubmitDialog>> = {}) {
  const props: ComponentProps<typeof SubmitDialog> = {
    sectionType: 'Reading',
    unansweredCount: 1,
    flaggedCount: 2,
    busy: false,
    onClose: vi.fn(),
    onSubmit: vi.fn(),
    onReview: vi.fn(),
    ...overrides,
  }
  render(<SubmitDialog {...props} />)
  return props
}

describe('SubmitDialog', () => {
  it('announces unanswered and flagged counts with submit and review choices', () => {
    renderDialog()

    expect(screen.getByRole('dialog', { name: 'Submit Reading test?' })).toBeTruthy()
    expect(screen.getByText('1 unanswered question')).toBeTruthy()
    expect(screen.getByText('2 questions marked for review')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Review answers' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Submit test' })).toBeTruthy()
  })

  it('uses plural-safe zero and one labels', () => {
    renderDialog({ unansweredCount: 0, flaggedCount: 1 })

    expect(screen.getByText('0 unanswered questions')).toBeTruthy()
    expect(screen.getByText('1 question marked for review')).toBeTruthy()
  })


  it('marks sibling background content inert while mounted and restores it on cleanup', () => {
    const props: ComponentProps<typeof SubmitDialog> = {
      sectionType: 'Reading',
      unansweredCount: 0,
      flaggedCount: 0,
      busy: false,
      onClose: vi.fn(),
      onSubmit: vi.fn(),
      onReview: vi.fn(),
    }
    const { container, unmount } = render(<><button>Background action</button><SubmitDialog {...props} /></>)
    const background = container.querySelector('button') as HTMLButtonElement

    expect(background.textContent).toBe('Background action')
    expect(background.inert).toBe(true)
    expect(background.getAttribute('aria-hidden')).toBe('true')

    unmount()
    expect(background.inert).toBeFalsy()
    expect(background.hasAttribute('aria-hidden')).toBe(false)
  })

  it('focuses the review action, traps Tab, and restores the trigger on close', async () => {
    const user = userEvent.setup()
    const trigger = document.createElement('button')
    trigger.textContent = 'Trigger'
    document.body.append(trigger)
    trigger.focus()
    const props = renderDialog()

    const review = screen.getByRole('button', { name: 'Review answers' })
    const submit = screen.getByRole('button', { name: 'Submit test' })
    const close = screen.getByRole('button', { name: 'Keep working' })
    expect(document.activeElement).toBe(review)

    await user.tab({ shift: true })
    expect(document.activeElement).toBe(close)
    await user.tab()
    expect(document.activeElement).toBe(review)
    await user.tab()
    expect(document.activeElement).toBe(submit)

    await user.click(close)
    expect(props.onClose).toHaveBeenCalledOnce()
    expect(document.activeElement).toBe(trigger)
    trigger.remove()
  })

  it('closes through the review action so the root can focus the question palette', async () => {
    const user = userEvent.setup()
    const props = renderDialog()

    await user.click(screen.getByRole('button', { name: 'Review answers' }))

    expect(props.onReview).toHaveBeenCalledOnce()
    expect(props.onClose).toHaveBeenCalledOnce()
    expect(props.onSubmit).not.toHaveBeenCalled()
  })

  it('lets Escape and backdrop close only when it is not busy', async () => {
    const user = userEvent.setup()
    const props = renderDialog()

    await user.keyboard('{Escape}')
    expect(props.onClose).toHaveBeenCalledOnce()

    await user.click(screen.getByTestId('submit-dialog-backdrop'))
    expect(props.onClose).toHaveBeenCalledTimes(2)
  })

  it('keeps the dialog open while submission is busy', async () => {
    const user = userEvent.setup()
    const props = renderDialog({ busy: true })

    await user.keyboard('{Escape}')
    await user.click(screen.getByTestId('submit-dialog-backdrop'))

    expect(props.onClose).not.toHaveBeenCalled()
    expect(screen.getByRole('button', { name: 'Submitting...' }).hasAttribute('disabled')).toBe(true)
  })
})
