import { useEffect, useEffectEvent, useRef } from 'react'

/** Checkpoint after a typing pause, or within five seconds of continuous edits. */
export function useAutosave(
  attemptId: string | undefined,
  enabled: boolean,
  sequence: number,
  acceptedSequence: number,
  save: () => void,
  deadlineMs?: number,
) {
  const pendingSince = useRef<{ attemptId: string; at: number } | null>(null)
  const saveLatest = useEffectEvent(save)

  useEffect(() => {
    if (!attemptId || !enabled || sequence <= acceptedSequence) {
      pendingSince.current = null
      return
    }
    if (pendingSince.current?.attemptId !== attemptId) {
      pendingSince.current = { attemptId, at: Date.now() }
    }
    const remaining = Math.max(0, 5000 - (Date.now() - pendingSince.current.at))
    // Avoid holding a final-window edit for the ordinary typing debounce.
    // This is best-effort delivery, never an extension of the server deadline.
    const beforeDeadline = deadlineMs !== undefined && Number.isFinite(deadlineMs)
      ? Math.max(0, deadlineMs - Date.now() - 1000) : Infinity
    const timer = window.setTimeout(() => {
      pendingSince.current = null
      saveLatest()
    }, Math.min(700, remaining, beforeDeadline))
    return () => window.clearTimeout(timer)
  }, [attemptId, enabled, sequence, acceptedSequence, deadlineMs])
}
