// @vitest-environment jsdom
import { act, cleanup, renderHook } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAutosave } from './useAutosave'

describe('bounded autosave scheduling', () => {
  beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(0) })
  afterEach(() => { cleanup(); vi.useRealTimers() })

  it('debounces edits but checkpoints continuous typing within five seconds', () => {
    const save = vi.fn()
    const { rerender } = renderHook(({ sequence }) => useAutosave('a', true, sequence, 0, save), { initialProps: { sequence: 1 } })
    for (let sequence = 2; sequence <= 10; sequence++) {
      act(() => vi.advanceTimersByTime(500))
      rerender({ sequence })
    }
    expect(save).not.toHaveBeenCalled()
    act(() => vi.advanceTimersByTime(500))
    expect(save).toHaveBeenCalledTimes(1)
    rerender({ sequence: 11 })
    act(() => vi.advanceTimersByTime(699))
    expect(save).toHaveBeenCalledTimes(1)
    act(() => vi.advanceTimersByTime(1))
    expect(save).toHaveBeenCalledTimes(2)
  })

  it('does not schedule accepted, disabled or unchanged checkpoints repeatedly', () => {
    const save = vi.fn()
    const { rerender } = renderHook(({ enabled, accepted }) => useAutosave('a', enabled, 1, accepted, save), { initialProps: { enabled: true, accepted: 0 } })
    act(() => vi.advanceTimersByTime(700))
    act(() => vi.advanceTimersByTime(20_000))
    expect(save).toHaveBeenCalledTimes(1)
    rerender({ enabled: true, accepted: 1 })
    act(() => vi.advanceTimersByTime(10_000))
    rerender({ enabled: false, accepted: 0 })
    act(() => vi.advanceTimersByTime(10_000))
    expect(save).toHaveBeenCalledTimes(1)
  })

  it('flushes before the deadline margin and saves final-window edits without the normal debounce', () => {
    const save = vi.fn()
    const { rerender } = renderHook(({ sequence }) => useAutosave('a', true, sequence, 0, save, 1500), { initialProps: { sequence: 1 } })
    act(() => vi.advanceTimersByTime(499))
    expect(save).not.toHaveBeenCalled()
    act(() => vi.advanceTimersByTime(1))
    expect(save).toHaveBeenCalledTimes(1)
    act(() => vi.advanceTimersByTime(900))
    rerender({ sequence: 2 })
    act(() => vi.advanceTimersByTime(0))
    expect(save).toHaveBeenCalledTimes(2)
  })

  it('cancels a pending checkpoint when the attempt changes or unmounts', () => {
    const save = vi.fn()
    const { rerender, unmount } = renderHook(({ id, sequence }) => useAutosave(id, true, sequence, 0, save), { initialProps: { id: 'a', sequence: 1 } })
    act(() => vi.advanceTimersByTime(500))
    rerender({ id: 'b', sequence: 0 })
    act(() => vi.advanceTimersByTime(1000))
    expect(save).not.toHaveBeenCalled()
    rerender({ id: 'b', sequence: 1 })
    unmount()
    act(() => vi.advanceTimersByTime(5000))
    expect(save).not.toHaveBeenCalled()
  })
})
