import { describe, expect, it } from 'vitest'
import { planReplay, restoredStateFrom } from './attemptRecovery'
import type { PendingMutationBatch } from './indexedDbAttemptQueue'

function batch(overrides: Partial<PendingMutationBatch> = {}): PendingMutationBatch {
  return {
    attemptId: 'attempt-1',
    clientInstanceId: 'this-tab',
    sequence: 1,
    answerMutations: [],
    reviewMutations: [],
    createdAt: '2026-08-30T00:00:00.000Z',
    ...overrides,
  }
}

const sequences = (batches: PendingMutationBatch[]) => batches.map((item) => item.sequence)

describe('planReplay', () => {
  it('replays only what the server has not accepted', () => {
    const plan = planReplay(
      [batch({ sequence: 1 }), batch({ sequence: 2 }), batch({ sequence: 3 })],
      'this-tab',
      2,
    )

    expect(sequences(plan.replay)).toEqual([3])
    expect(sequences(plan.discard)).toEqual([1, 2])
  })

  // Left where they are on purpose. Another tab is still responsible for its own
  // batches, and replaying them here would resurrect answers this tab may have
  // since changed.
  it('never touches another client’s batches', () => {
    const plan = planReplay(
      [batch({ sequence: 5, clientInstanceId: 'other-tab' }), batch({ sequence: 5 })],
      'this-tab',
      1,
    )

    expect(sequences(plan.foreign)).toEqual([5])
    expect(plan.foreign[0].clientInstanceId).toBe('other-tab')
    expect(sequences(plan.replay)).toEqual([5])
    expect(plan.replay[0].clientInstanceId).toBe('this-tab')
  })

  // A later batch is meant to overwrite an earlier one. Sent out of order, the
  // earlier answer would be the one left standing.
  it('replays oldest first whatever order storage returned them in', () => {
    const plan = planReplay(
      [batch({ sequence: 9 }), batch({ sequence: 4 }), batch({ sequence: 7 })],
      'this-tab',
      3,
    )

    expect(sequences(plan.replay)).toEqual([4, 7, 9])
  })

  // The boundary that decides whether an answer is lost or duplicated: a batch
  // at exactly lastAcceptedSequence is already on the server.
  it('treats the last accepted sequence as accepted, not pending', () => {
    const plan = planReplay([batch({ sequence: 4 })], 'this-tab', 4)

    expect(plan.replay).toHaveLength(0)
    expect(sequences(plan.discard)).toEqual([4])
  })

  it('replays everything when the server has accepted nothing', () => {
    const plan = planReplay([batch({ sequence: 1 }), batch({ sequence: 2 })], 'this-tab', 0)

    expect(sequences(plan.replay)).toEqual([1, 2])
    expect(plan.discard).toHaveLength(0)
  })

  it('plans nothing from an empty queue', () => {
    expect(planReplay([], 'this-tab', 0)).toEqual({ replay: [], discard: [], foreign: [] })
  })

  it('accounts for every batch exactly once', () => {
    const pending = [
      batch({ sequence: 1 }),
      batch({ sequence: 2, clientInstanceId: 'other-tab' }),
      batch({ sequence: 3 }),
    ]
    const plan = planReplay(pending, 'this-tab', 1)

    expect(plan.replay.length + plan.discard.length + plan.foreign.length).toBe(pending.length)
  })
})

describe('restoredStateFrom', () => {
  it('puts back the answers and flags that never reached the server', () => {
    const restored = restoredStateFrom([
      batch({
        sequence: 2,
        answerMutations: [{ questionId: 'q1', value: 'True' }],
        reviewMutations: [{ questionId: 'q1', isFlagged: true }],
      }),
    ])

    expect(restored.answers).toEqual({ q1: 'True' })
    expect(restored.reviewFlags).toEqual({ q1: true })
    expect(restored.sequence).toBe(2)
  })

  // The candidate changed their mind; the last thing they typed is what they
  // meant, whatever order the batches come back in.
  it('lets the newest value for a question win, whatever order they arrive in', () => {
    const restored = restoredStateFrom([
      batch({ sequence: 3, answerMutations: [{ questionId: 'q1', value: 'Final' }] }),
      batch({ sequence: 1, answerMutations: [{ questionId: 'q1', value: 'First' }] }),
      batch({ sequence: 2, answerMutations: [{ questionId: 'q1', value: 'Middle' }] }),
    ])

    expect(restored.answers.q1).toBe('Final')
    expect(restored.sequence).toBe(3)
  })

  it('restores a cleared answer rather than dropping the mutation', () => {
    const restored = restoredStateFrom([
      batch({ sequence: 1, answerMutations: [{ questionId: 'q1', value: 'True' }] }),
      batch({ sequence: 2, answerMutations: [{ questionId: 'q1', value: '' }] }),
    ])

    // Deselecting is an empty string, not an absent key: the server accepts it
    // as an answer being taken back, and losing it would put the old one back.
    expect(restored.answers).toHaveProperty('q1', '')
  })

  it('keeps a flag that was turned off', () => {
    const restored = restoredStateFrom([
      batch({ sequence: 1, reviewMutations: [{ questionId: 'q1', isFlagged: true }] }),
      batch({ sequence: 2, reviewMutations: [{ questionId: 'q1', isFlagged: false }] }),
    ])

    expect(restored.reviewFlags.q1).toBe(false)
  })

  it('merges mutations across batches without losing either question', () => {
    const restored = restoredStateFrom([
      batch({ sequence: 1, answerMutations: [{ questionId: 'q1', value: 'A' }] }),
      batch({ sequence: 2, answerMutations: [{ questionId: 'q2', value: 'B' }] }),
    ])

    expect(restored.answers).toEqual({ q1: 'A', q2: 'B' })
  })

  it('reports sequence zero for nothing pending', () => {
    expect(restoredStateFrom([])).toEqual({ answers: {}, reviewFlags: {}, sequence: 0 })
  })
})
