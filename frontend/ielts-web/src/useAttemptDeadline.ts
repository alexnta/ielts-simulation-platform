import { useEffect, useState } from 'react'
import { isTimeUp } from './examClock'

/** Parent updates on clock corrections and expiry, not every displayed second. */
export function useAttemptDeadline(status: string | undefined, targetEndAtUtc: string | undefined, serverOffsetMs: number) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    let timer: number | undefined
    const check = () => {
      const current = Date.now()
      setNow(current)
      window.clearTimeout(timer)
      const remaining = targetEndAtUtc ? Date.parse(targetEndAtUtc) - current - serverOffsetMs : 0
      if (status === 'InProgress' && Number.isFinite(remaining) && remaining > 0) {
        timer = window.setTimeout(check, Math.min(remaining, 2_147_483_647))
      }
    }
    check()
    window.addEventListener('pageshow', check)
    document.addEventListener('visibilitychange', check)
    return () => {
      window.clearTimeout(timer)
      window.removeEventListener('pageshow', check)
      document.removeEventListener('visibilitychange', check)
    }
  }, [status, targetEndAtUtc, serverOffsetMs])
  return isTimeUp(status, targetEndAtUtc, now + serverOffsetMs)
}
