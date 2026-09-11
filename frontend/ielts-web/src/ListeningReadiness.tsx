import { useEffect, useRef, useState } from 'react'
import type { KeyboardEvent } from 'react'
import { Play, Volume2 } from 'lucide-react'
import './listeningEnhancements.css'

export type ListeningReadinessProps = {
  title?: string
  onContinue: () => void
  onCancel: () => void
}

type BrowserAudioWindow = Window & typeof globalThis & {
  webkitAudioContext?: typeof AudioContext
}

type HiddenSibling = {
  element: Element
  ariaHidden: string | null
  inert: string | null
}

const focusableSelector = [
  'button:not([disabled])',
  'input:not([disabled])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  'a[href]',
  '[tabindex]:not([tabindex="-1"])',
].join(',')

export function ListeningReadiness({ title = 'Listening sound check', onContinue, onCancel }: ListeningReadinessProps) {
  const [volume, setVolume] = useState(0.8)
  const [playedTone, setPlayedTone] = useState(false)
  const [confirmedHeard, setConfirmedHeard] = useState(false)
  const [isPlayingTone, setIsPlayingTone] = useState(false)
  const [message, setMessage] = useState('Play the test sound and confirm you can hear it before starting the timed Listening section.')
  const [error, setError] = useState('')
  const [continuing, setContinuing] = useState(false)
  const backdropRef = useRef<HTMLDivElement | null>(null)
  const playButtonRef = useRef<HTMLButtonElement | null>(null)
  const audioContextRef = useRef<AudioContext | null>(null)
  const oscillatorRef = useRef<OscillatorNode | null>(null)
  const timeoutRef = useRef<number | undefined>(undefined)
  const previousFocusRef = useRef<HTMLElement | null>(null)
  const toneRunRef = useRef(0)
  const mountedRef = useRef(false)
  const continuingRef = useRef(false)

  useEffect(() => {
    mountedRef.current = true
    previousFocusRef.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    const hiddenSiblings = hideBackgroundSiblings(backdropRef.current)
    playButtonRef.current?.focus()
    return () => {
      mountedRef.current = false
      cleanupTone()
      restoreBackgroundSiblings(hiddenSiblings)
      previousFocusRef.current?.focus()
    }
  }, [])

  function cleanupTone() {
    toneRunRef.current += 1
    if (timeoutRef.current !== undefined) {
      window.clearTimeout(timeoutRef.current)
      timeoutRef.current = undefined
    }
    if (oscillatorRef.current) {
      try {
        oscillatorRef.current.stop()
      } catch {
        // Already stopped by the scheduled completion handler.
      }
      oscillatorRef.current.disconnect()
      oscillatorRef.current = null
    }
    if (audioContextRef.current) {
      void audioContextRef.current.close().catch(() => undefined)
      audioContextRef.current = null
    }
  }

  async function playTone() {
    cleanupTone()
    const runId = toneRunRef.current
    setError('')
    const AudioContextCtor = (window as BrowserAudioWindow).AudioContext ?? (window as BrowserAudioWindow).webkitAudioContext
    if (!AudioContextCtor) {
      setMessage('This browser does not expose Web Audio, so the Listening sound check cannot play here.')
      setError('Use a browser with Web Audio support before starting a timed Listening section.')
      setPlayedTone(false)
      setConfirmedHeard(false)
      return
    }

    try {
      const context = new AudioContextCtor()
      audioContextRef.current = context
      if (context.state === 'suspended') await context.resume()
      if (!mountedRef.current || runId !== toneRunRef.current) {
        void context.close().catch(() => undefined)
        return
      }
      const oscillator = context.createOscillator()
      const gain = context.createGain()
      oscillator.type = 'sine'
      oscillator.frequency.value = 880
      gain.gain.value = Math.max(0, Math.min(volume, 1))
      oscillator.connect(gain)
      gain.connect(context.destination)
      oscillatorRef.current = oscillator
      oscillator.start()
      setIsPlayingTone(true)
      setPlayedTone(true)
      setMessage('Test sound played. Confirm below only if you heard it clearly.')
      timeoutRef.current = window.setTimeout(() => {
        if (!mountedRef.current || runId !== toneRunRef.current) return
        try {
          oscillator.stop()
        } catch {
          // The oscillator may already be stopped if the dialog unmounted.
        }
        oscillator.disconnect()
        gain.disconnect()
        oscillatorRef.current = null
        setIsPlayingTone(false)
      }, 450)
    } catch {
      cleanupTone()
      if (!mountedRef.current || runId !== toneRunRef.current) return
      setIsPlayingTone(false)
      setPlayedTone(false)
      setConfirmedHeard(false)
      setMessage('The browser blocked the test sound or the audio device is unavailable.')
      setError('Check your device output and play the test sound again before continuing.')
    }
  }

  function continueIfReady() {
    if (!playedTone || !confirmedHeard || continuingRef.current || error) return
    continuingRef.current = true
    setContinuing(true)
    cleanupTone()
    onContinue()
  }

  function cancelReadiness() {
    if (continuingRef.current) return
    cleanupTone()
    onCancel()
  }

  function handleKeyDown(event: KeyboardEvent<HTMLElement>) {
    if (event.key === 'Escape') {
      event.preventDefault()
      cancelReadiness()
      return
    }
    if (event.key !== 'Tab') return
    const dialog = event.currentTarget
    const focusable = Array.from(dialog.querySelectorAll<HTMLElement>(focusableSelector))
    if (!focusable.length) return
    const first = focusable[0]
    const last = focusable[focusable.length - 1]
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault()
      last.focus()
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault()
      first.focus()
    }
  }

  return (
    <div ref={backdropRef} className="listening-readiness-backdrop" role="presentation">
      <section className="listening-readiness" role="dialog" aria-modal="true" aria-labelledby="listening-readiness-title" aria-describedby="listening-readiness-description" onKeyDown={handleKeyDown}>
        <div>
          <p className="readiness-eyebrow">Before you start</p>
          <h2 id="listening-readiness-title">{title}</h2>
          <p id="listening-readiness-description" className="readiness-copy">{message}</p>
        </div>

        <div className="readiness-tone-card">
          <button ref={playButtonRef} type="button" className="readiness-tone-button" onClick={() => void playTone()} aria-describedby="readiness-tone-status" disabled={continuing}>
            <Play size={18} aria-hidden="true" />
            {isPlayingTone ? 'Playing test sound' : playedTone ? 'Play test sound again' : 'Play test sound'}
          </button>
          <label className="readiness-volume">
            <Volume2 size={17} aria-hidden="true" />
            <span>Volume</span>
            <input
              type="range"
              min={0}
              max={1}
              step={0.05}
              value={volume}
              disabled={continuing}
              onChange={(event) => setVolume(Number(event.target.value))}
              aria-label="Sound check volume"
            />
          </label>
          <p id="readiness-tone-status" className="readiness-status" role="status">No exam audio is loaded during this check.</p>
        </div>

        <label className="readiness-confirmation">
          <input
            type="checkbox"
            checked={confirmedHeard}
            disabled={!playedTone || Boolean(error) || continuing}
            onChange={(event) => setConfirmedHeard(event.target.checked)}
          />
          <span>I heard the test sound clearly and am ready to start the timed Listening section.</span>
        </label>

        {error && <p className="readiness-error" role="alert">{error}</p>}

        <div className="readiness-actions">
          <button type="button" className="secondary" onClick={cancelReadiness} disabled={continuing}>Cancel</button>
          <button type="button" className="primary" onClick={continueIfReady} disabled={!playedTone || !confirmedHeard || Boolean(error) || continuing}>Continue to Listening</button>
        </div>
      </section>
    </div>
  )
}

function hideBackgroundSiblings(backdrop: HTMLDivElement | null): HiddenSibling[] {
  const parent = backdrop?.parentElement
  if (!parent) return []
  return Array.from(parent.children)
    .filter((element) => element !== backdrop)
    .map((element) => {
      const hidden = { element, ariaHidden: element.getAttribute('aria-hidden'), inert: element.getAttribute('inert') }
      element.setAttribute('aria-hidden', 'true')
      element.setAttribute('inert', '')
      return hidden
    })
}

function restoreBackgroundSiblings(hiddenSiblings: HiddenSibling[]) {
  hiddenSiblings.forEach(({ element, ariaHidden, inert }) => {
    if (ariaHidden === null) element.removeAttribute('aria-hidden')
    else element.setAttribute('aria-hidden', ariaHidden)
    if (inert === null) element.removeAttribute('inert')
    else element.setAttribute('inert', inert)
  })
}
