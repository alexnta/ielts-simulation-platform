import { useEffect, useState } from 'react'
import { TriangleAlert } from 'lucide-react'
import { formatRemaining, secondsRemaining } from './examClock'

export function ExamCountdown({ targetEndAtUtc, serverOffsetMs }: { targetEndAtUtc?: string; serverOffsetMs: number }) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const tick = () => setNow(Date.now())
    const timer = window.setInterval(tick, 1000)
    document.addEventListener('visibilitychange', tick)
    return () => { window.clearInterval(timer); document.removeEventListener('visibilitychange', tick) }
  }, [])
  const seconds = secondsRemaining(targetEndAtUtc, now + serverOffsetMs)
  const critical = seconds > 0 && seconds <= 120
  const warning = seconds > 0 && seconds <= 300
  const announcement = seconds === 0 ? 'Time is up.' : critical ? 'Less than two minutes remaining.' : warning ? 'Five minutes or less remaining.' : ''
  return (
    <>
      <strong className={critical ? 'timer critical' : warning ? 'timer warning' : 'timer'} role="timer" aria-live="off">
        {critical && <TriangleAlert size={17} aria-hidden="true" />}
        {' '}Time left {formatRemaining(seconds)}
      </strong>
      <span className="sr-only" role="status">{announcement}</span>
    </>
  )
}
