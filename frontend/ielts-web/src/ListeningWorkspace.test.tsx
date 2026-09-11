import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { AudioController } from './ListeningWorkspace'

function installMediaMocks(playImpl: () => Promise<void> = () => Promise.resolve()) {
  const play = vi.fn(playImpl)
  const pause = vi.fn(function (this: HTMLMediaElement) {
    Object.defineProperty(this, 'paused', { configurable: true, value: true })
    this.dispatchEvent(new Event('pause'))
  })
  const load = vi.fn()
  Object.defineProperty(HTMLMediaElement.prototype, 'play', { configurable: true, value: play })
  Object.defineProperty(HTMLMediaElement.prototype, 'pause', { configurable: true, value: pause })
  Object.defineProperty(HTMLMediaElement.prototype, 'load', { configurable: true, value: load })
  Object.defineProperty(HTMLMediaElement.prototype, 'paused', { configurable: true, value: true, writable: true })
  Object.defineProperty(HTMLMediaElement.prototype, 'duration', { configurable: true, value: 125 })
  return { play, pause, load }
}

describe('AudioController', () => {
  beforeEach(() => {
    installMediaMocks()
  })

  it('announces buffering, readiness and playing state without changing timer authority', async () => {
    const onPlaybackChange = vi.fn()
    render(<AudioController media={{ url: '/media/p1.mp3', title: 'Part 1 recording' }} disabled={false} partTitle="Part 1" onPlaybackChange={onPlaybackChange} />)
    const audio = document.querySelector('audio') as HTMLAudioElement

    expect(screen.getByText(/Loading audio metadata/i)).toBeTruthy()
    fireEvent(audio, new Event('waiting'))
    expect(screen.getByText(/Buffering audio/i)).toBeTruthy()
    fireEvent(audio, new Event('canplay'))
    expect(screen.getByText(/Audio is ready/i)).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: /^Play audio$/i }))
    fireEvent(audio, new Event('playing'))

    expect(screen.getByText(/Audio is playing/i)).toBeTruthy()
    expect(onPlaybackChange).toHaveBeenLastCalledWith(true, 'Part 1 recording')
  })

  it('shows browser play rejection and lets the candidate retry loading without replaying from the start', async () => {
    const { load } = installMediaMocks(() => Promise.reject(new Error('blocked')))
    render(<AudioController media={{ url: '/media/p1.mp3', title: 'Part 1 recording', allowReplay: false }} disabled={false} partTitle="Part 1" />)
    const audio = document.querySelector('audio') as HTMLAudioElement
    audio.currentTime = 42

    await userEvent.click(screen.getByRole('button', { name: /^Play audio$/i }))

    await waitFor(() => expect(screen.getByRole('alert').textContent).toMatch(/blocked playback/i))
    await userEvent.click(screen.getByRole('button', { name: /Retry loading audio/i }))

    expect(load).toHaveBeenCalledTimes(1)
    expect(audio.currentTime).toBe(42)
    expect(screen.getByRole('button', { name: /Replay audio from the start/i }).hasAttribute('disabled')).toBe(true)
  })

  it('honors pause, seek and replay prohibitions', async () => {
    render(<AudioController media={{ url: '/media/p1.mp3', title: 'Locked recording', allowPause: false, allowSeek: false, allowReplay: false }} disabled={false} partTitle="Part 1" />)
    const audio = document.querySelector('audio') as HTMLAudioElement
    audio.currentTime = 12
    fireEvent(audio, new Event('playing'))

    await userEvent.click(screen.getByRole('button', { name: /Audio is playing/i }))
    expect(HTMLMediaElement.prototype.pause).not.toHaveBeenCalled()
    expect(audio.currentTime).toBe(12)
    expect(screen.getByLabelText(/Seeking is disabled/i).hasAttribute('disabled')).toBe(true)
    expect(screen.getByRole('button', { name: /Replay audio from the start/i }).hasAttribute('disabled')).toBe(true)
  })

  it('does not offer reload retry after locked audio has progressed because it would restart playback', () => {
    const { load } = installMediaMocks()
    render(<AudioController media={{ url: '/media/p1.mp3', title: 'Locked recording', allowSeek: false, allowReplay: false }} disabled={false} partTitle="Part 1" />)
    const audio = document.querySelector('audio') as HTMLAudioElement
    audio.currentTime = 38
    fireEvent(audio, new Event('timeupdate'))
    fireEvent(audio, new Event('error'))

    expect(screen.getByRole('alert').textContent).toMatch(/reloading would restart audio/i)
    expect(screen.queryByRole('button', { name: /Retry loading audio/i })).toBeNull()
    expect(load).not.toHaveBeenCalled()
  })

  it('resets transient feedback when the audio source changes', () => {
    const { rerender } = render(<AudioController media={{ url: '/media/shared.mp3', title: 'Part 1' }} disabled={false} partTitle="Part 1" />)
    const firstAudio = document.querySelector('audio') as HTMLAudioElement
    fireEvent(firstAudio, new Event('stalled'))
    expect(screen.getByRole('alert').textContent).toMatch(/stalled/i)

    rerender(<AudioController media={{ url: '/media/shared.mp3', title: 'Part 2' }} disabled={false} partTitle="Part 2" />)

    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.getByText(/Loading audio metadata/i)).toBeTruthy()
  })
})
