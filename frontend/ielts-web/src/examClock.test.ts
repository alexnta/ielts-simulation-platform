import { describe, expect, it } from 'vitest'
import {
  formatRemaining,
  isFinished,
  isTimeUp,
  measureServerOffset,
  secondsRemaining,
} from './examClock'

/**
 * The exam clock. Every one of these protects time a candidate is entitled to,
 * or stops them being shown time they no longer have, so they are asserted here
 * rather than left to a manual look at a running test.
 */
describe('measureServerOffset', () => {
  it('reports how far ahead the server is, allowing for the round trip', () => {
    // Sent at 1000, answered at 1200: the server read its clock around 1100.
    const offset = measureServerOffset('2026-08-30T00:00:01.100Z', 1000, 1200)

    expect(offset).toBe(Date.parse('2026-08-30T00:00:01.100Z') - 1100)
  })

  it('does not read a slow connection as a wrong clock', () => {
    const serverNow = '2026-08-30T00:00:00.000Z'
    const serverMs = Date.parse(serverNow)

    // Two requests, same true offset, wildly different round trips.
    const quick = measureServerOffset(serverNow, serverMs - 10, serverMs + 10)
    const slow = measureServerOffset(serverNow, serverMs - 2000, serverMs + 2000)

    expect(quick).toBe(0)
    expect(slow).toBe(0)
  })

  it('keeps the offset already measured when the server says nothing usable', () => {
    // Null, not zero: zero would mean "the browser clock is right", which is
    // exactly the assumption this whole module exists to avoid.
    expect(measureServerOffset(undefined, 0, 10)).toBeNull()
    expect(measureServerOffset('', 0, 10)).toBeNull()
    expect(measureServerOffset('not a timestamp', 0, 10)).toBeNull()
  })
})

describe('secondsRemaining', () => {
  const deadline = '2026-08-30T10:00:00.000Z'
  const deadlineMs = Date.parse(deadline)

  it('counts down to the deadline', () => {
    expect(secondsRemaining(deadline, deadlineMs - 60_000)).toBe(60)
  })

  it('rounds up, so nobody is shown 0:00 while the server would still take an answer', () => {
    expect(secondsRemaining(deadline, deadlineMs - 1)).toBe(1)
  })

  it('never goes negative once the deadline has passed', () => {
    expect(secondsRemaining(deadline, deadlineMs)).toBe(0)
    expect(secondsRemaining(deadline, deadlineMs + 600_000)).toBe(0)
  })

  it('shows nothing for an attempt with no deadline', () => {
    expect(secondsRemaining(null, deadlineMs)).toBe(0)
    expect(secondsRemaining(undefined, deadlineMs)).toBe(0)
  })

  it('is measured against the corrected clock, not the browser clock', () => {
    // A browser running ten minutes fast. Uncorrected it would show ten minutes
    // less time than the candidate actually has; corrected it shows the truth.
    const browserNow = deadlineMs - 60_000 + 600_000
    const correction = -600_000

    expect(secondsRemaining(deadline, browserNow)).toBe(0)
    expect(secondsRemaining(deadline, browserNow + correction)).toBe(60)
  })
})

describe('isTimeUp', () => {
  const deadline = '2026-08-30T10:00:00.000Z'
  const deadlineMs = Date.parse(deadline)

  it('is true the moment the clock reaches zero on a running attempt', () => {
    expect(isTimeUp('InProgress', deadline, deadlineMs - 1000)).toBe(false)
    expect(isTimeUp('InProgress', deadline, deadlineMs)).toBe(true)
  })

  it('is false once the server has ended the attempt, whichever way it ended', () => {
    // The banner is for the gap between the clock running out and the server
    // catching up; after that the result takes over.
    expect(isTimeUp('Expired', deadline, deadlineMs + 5000)).toBe(false)
    expect(isTimeUp('Submitted', deadline, deadlineMs + 5000)).toBe(false)
  })

  it('is false for an attempt that has not started', () => {
    expect(isTimeUp('Created', null, deadlineMs)).toBe(false)
    expect(isTimeUp(undefined, undefined, deadlineMs)).toBe(false)
  })
})

describe('isFinished', () => {
  it('treats a paper the clock ended as finished, the same as one that was submitted', () => {
    // Running out of time is how most candidates finish a section, and it is
    // marked the same way, so it has to reach the same screen.
    expect(isFinished('Expired')).toBe(true)
    expect(isFinished('Submitted')).toBe(true)
  })

  it('is false while the attempt can still take answers', () => {
    expect(isFinished('InProgress')).toBe(false)
    expect(isFinished('Created')).toBe(false)
    expect(isFinished(undefined)).toBe(false)
  })
})

describe('formatRemaining', () => {
  it('pads the seconds so the timer does not jump about', () => {
    expect(formatRemaining(3600)).toBe('60:00')
    expect(formatRemaining(65)).toBe('1:05')
    expect(formatRemaining(9)).toBe('0:09')
    expect(formatRemaining(0)).toBe('0:00')
  })
})
