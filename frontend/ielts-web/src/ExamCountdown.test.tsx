// @vitest-environment jsdom
import { act, cleanup, render, renderHook, screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ExamCountdown } from './ExamCountdown'
import { useAttemptDeadline } from './useAttemptDeadline'

describe('isolated exam countdown', () => {
  beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(0) })
  afterEach(() => { cleanup(); vi.useRealTimers() })

  it('ticks without rerendering the exam parent or announcing every second', () => {
    const parentRender = vi.fn()
    function Exam() {
      parentRender()
      return <ExamCountdown targetEndAtUtc={new Date(65_000).toISOString()} serverOffsetMs={5000} />
    }
    render(<Exam />)
    expect(screen.getByRole('timer').textContent).toContain('1:00')
    act(() => vi.advanceTimersByTime(2000))
    expect(screen.getByRole('timer').textContent).toContain('0:58')
    expect(screen.getByRole('timer').getAttribute('aria-live')).toBe('off')
    expect(parentRender).toHaveBeenCalledTimes(1)
  })

  it('locks at the corrected deadline without submitting or ticking the parent', () => {
    const renders = vi.fn()
    const end = new Date(10_000).toISOString()
    const { result, rerender } = renderHook(({ offset }) => {
      renders()
      return useAttemptDeadline('InProgress', end, offset)
    }, { initialProps: { offset: 0 } })
    act(() => vi.advanceTimersByTime(5000))
    expect(result.current).toBe(false)
    expect(renders).toHaveBeenCalledTimes(1)
    rerender({ offset: 4000 })
    act(() => vi.advanceTimersByTime(1000))
    expect(result.current).toBe(true)
  })

  it('does not expire an already finished attempt', () => {
    const { result } = renderHook(() => useAttemptDeadline('Submitted', new Date(0).toISOString(), 0))
    expect(result.current).toBe(false)
  })
})
