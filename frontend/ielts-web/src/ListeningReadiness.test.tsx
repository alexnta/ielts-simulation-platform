import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { useState } from 'react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ListeningReadiness } from './ListeningReadiness'

class FakeAudioContext {
  state = 'running'
  destination = {}
  oscillator = { type: 'sine', frequency: { value: 0 }, connect: vi.fn(), start: vi.fn(), stop: vi.fn(), disconnect: vi.fn() }
  gain = { gain: { value: 0 }, connect: vi.fn(), disconnect: vi.fn() }
  createOscillator = vi.fn(() => this.oscillator)
  createGain = vi.fn(() => this.gain)
  resume = vi.fn(() => Promise.resolve())
  close = vi.fn(() => Promise.resolve())
}

describe('ListeningReadiness', () => {
  let context: FakeAudioContext

  beforeEach(() => {
    context = new FakeAudioContext()
    vi.stubGlobal('AudioContext', vi.fn(() => context))
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('requires the browser-generated test tone and explicit heard confirmation before continuing', async () => {
    const onContinue = vi.fn()
    render(<ListeningReadiness onContinue={onContinue} onCancel={vi.fn()} />)

    const continueButton = screen.getByRole('button', { name: /Continue to Listening/i })
    expect(continueButton.hasAttribute('disabled')).toBe(true)

    fireEvent.click(screen.getByRole('button', { name: /Play test sound/i }))
    expect(context.createOscillator).toHaveBeenCalled()
    expect(context.oscillator.start).toHaveBeenCalled()
    expect(screen.getByLabelText(/I heard the test sound clearly/i).hasAttribute('disabled')).toBe(false)

    fireEvent.click(screen.getByLabelText(/I heard the test sound clearly/i))
    expect(continueButton.hasAttribute('disabled')).toBe(false)
    fireEvent.click(continueButton)
    expect(onContinue).toHaveBeenCalledTimes(1)
  })

  it('cleans up audio resources when cancelled', async () => {
    const user = userEvent.setup()
    const onCancel = vi.fn()
    render(<ListeningReadiness onContinue={vi.fn()} onCancel={onCancel} />)

    await user.click(screen.getByRole('button', { name: /Play test sound/i }))
    await user.click(screen.getByRole('button', { name: /Cancel/i }))

    expect(context.oscillator.stop).toHaveBeenCalled()
    expect(context.close).toHaveBeenCalled()
    expect(onCancel).toHaveBeenCalledTimes(1)
  })

  it('blocks continuing and explains when Web Audio is unsupported', async () => {
    const user = userEvent.setup()
    vi.unstubAllGlobals()
    vi.stubGlobal('AudioContext', undefined)
    vi.stubGlobal('webkitAudioContext', undefined)
    render(<ListeningReadiness onContinue={vi.fn()} onCancel={vi.fn()} />)

    await user.click(screen.getByRole('button', { name: /Play test sound/i }))

    expect(screen.getByRole('alert').textContent).toMatch(/Web Audio support/i)
    expect(screen.getByRole('button', { name: /Continue to Listening/i }).hasAttribute('disabled')).toBe(true)
    expect(screen.getByLabelText(/I heard the test sound clearly/i).hasAttribute('disabled')).toBe(true)
  })

  it('marks the tone as no longer playing after the generated beep finishes', async () => {
    const user = userEvent.setup()
    render(<ListeningReadiness onContinue={vi.fn()} onCancel={vi.fn()} />)

    await user.click(screen.getByRole('button', { name: /Play test sound/i }))
    await act(async () => {
      await new Promise((resolve) => window.setTimeout(resolve, 520))
    })

    await waitFor(() => expect(screen.getByRole('button', { name: /Play test sound again/i })).toBeTruthy())
    expect(context.oscillator.stop).toHaveBeenCalled()
  })

  it('traps focus, restores focus, marks background inert and cancels on Escape', async () => {
    const user = userEvent.setup()
    const onCancel = vi.fn()

    function Harness() {
      const [open, setOpen] = useState(false)
      return (
        <div>
          <button type="button" onClick={() => setOpen(true)}>Library start button</button>
          {open && (
            <ListeningReadiness
              onContinue={vi.fn()}
              onCancel={() => {
                onCancel()
                setOpen(false)
              }}
            />
          )}
        </div>
      )
    }

    render(<Harness />)
    const previousButton = screen.getByRole('button', { name: /Library start button/i })
    await user.click(previousButton)
    expect(previousButton.getAttribute('inert')).toBe('')
    expect(previousButton.getAttribute('aria-hidden')).toBe('true')

    const dialog = screen.getByRole('dialog')
    const cancelButton = screen.getByRole('button', { name: /Cancel/i })
    cancelButton.focus()
    await user.tab({ shift: true })
    expect(dialog.contains(document.activeElement)).toBe(true)

    await user.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(onCancel).toHaveBeenCalledTimes(1)
    expect(previousButton.getAttribute('inert')).toBeNull()
    expect(previousButton.getAttribute('aria-hidden')).toBeNull()
    expect(document.activeElement).toBe(previousButton)
  })

  it('prevents double continue after the sound check is confirmed', async () => {
    const user = userEvent.setup()
    const onContinue = vi.fn()
    render(<ListeningReadiness onContinue={onContinue} onCancel={vi.fn()} />)

    await user.click(screen.getByRole('button', { name: /Play test sound/i }))
    await user.click(screen.getByLabelText(/I heard the test sound clearly/i))
    const continueButton = screen.getByRole('button', { name: /Continue to Listening/i })
    await user.dblClick(continueButton)

    expect(onContinue).toHaveBeenCalledTimes(1)
    expect(continueButton.hasAttribute('disabled')).toBe(true)
  })

  it('does not start a tone after cancellation while AudioContext resume is pending', async () => {
    let resumeContext!: () => void
    context.state = 'suspended'
    context.resume = vi.fn(() => new Promise<void>((resolve) => { resumeContext = resolve }))
    const user = userEvent.setup()
    const onCancel = vi.fn()
    render(<ListeningReadiness onContinue={vi.fn()} onCancel={onCancel} />)

    await user.click(screen.getByRole('button', { name: /Play test sound/i }))
    await user.click(screen.getByRole('button', { name: /Cancel/i }))
    await act(async () => { resumeContext() })

    expect(onCancel).toHaveBeenCalledTimes(1)
    expect(context.oscillator.start).not.toHaveBeenCalled()
  })

})
