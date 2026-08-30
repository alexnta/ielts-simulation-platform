/**
 * The countdown, apart from the component that draws it.
 *
 * <p>A browser's clock is not a clock the exam can be run against: a machine set
 * ten minutes fast would show a candidate ten minutes less time than they have,
 * and one set slow would let them believe they still had time after the server
 * had already stopped accepting answers. Everything here works from the server's
 * clock, measured against the browser's rather than assumed equal to it.
 *
 * <p>Kept in its own module because it is the part of the exam that has to be
 * right and the part a UI test cannot easily reach.
 */

/**
 * How far this browser's clock is from the server's, in milliseconds, positive
 * when the server is ahead. The reply is timestamped somewhere between the
 * request leaving and the response arriving; the midpoint is the closest guess,
 * which keeps a slow connection from being read as a wrong clock.
 *
 * <p>Returns null when the server said nothing usable, so a caller keeps the
 * offset it already measured rather than falling back to the browser's clock —
 * which is the thing being corrected for.
 */
export function measureServerOffset(
  serverNowUtc: string | undefined | null,
  sentAtMs: number,
  receivedAtMs: number,
): number | null {
  if (!serverNowUtc) return null
  const serverMs = Date.parse(serverNowUtc)
  if (Number.isNaN(serverMs)) return null
  return serverMs - (sentAtMs + (receivedAtMs - sentAtMs) / 2)
}

/**
 * Whole seconds left, never negative. Rounded up so a candidate is not shown
 * 0:00 while the server would still take an answer.
 */
export function secondsRemaining(targetEndAtUtc: string | null | undefined, nowMs: number): number {
  if (!targetEndAtUtc) return 0
  const endMs = Date.parse(targetEndAtUtc)
  if (Number.isNaN(endMs)) return 0
  return Math.max(0, Math.ceil((endMs - nowMs) / 1000))
}

/**
 * Whether the clock has run out on an attempt the client still believes is
 * running. True means stop taking answers and wait: the server ends the attempt
 * and marks it, and the client's job is only to notice.
 */
export function isTimeUp(
  status: string | undefined,
  targetEndAtUtc: string | null | undefined,
  nowMs: number,
): boolean {
  return status === 'InProgress' && Boolean(targetEndAtUtc) && secondsRemaining(targetEndAtUtc, nowMs) === 0
}

/** A paper that has ended, whether the candidate submitted it or the clock did. */
export function isFinished(status: string | undefined): boolean {
  return status === 'Submitted' || status === 'Expired'
}

export function formatRemaining(seconds: number): string {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
