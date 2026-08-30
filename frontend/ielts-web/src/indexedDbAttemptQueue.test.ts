import 'fake-indexeddb/auto'
import { afterEach, describe, expect, it } from 'vitest'
import { IDBFactory } from 'fake-indexeddb'
import {
  getQueuedMutationBatches,
  queueMutationBatch,
  removeQueuedMutationBatch,
  type PendingMutationBatch,
} from './indexedDbAttemptQueue'

function batch(overrides: Partial<PendingMutationBatch> = {}): PendingMutationBatch {
  return {
    attemptId: 'attempt-1',
    clientInstanceId: 'this-tab',
    sequence: 1,
    answerMutations: [{ questionId: 'q1', value: 'True' }],
    reviewMutations: [],
    createdAt: '2026-08-30T00:00:00.000Z',
    ...overrides,
  }
}

// A fresh database per test; the module opens and closes its own connections.
afterEach(() => { globalThis.indexedDB = new IDBFactory() })

describe('the local recovery queue', () => {
  it('gives back what was put in, without the storage key leaking out', async () => {
    const saved = batch({ sequence: 3 })
    await queueMutationBatch(saved)

    const [read] = await getQueuedMutationBatches('attempt-1')

    expect(read).toEqual(saved)
    expect(read).not.toHaveProperty('key')
  })

  it('returns batches in sequence order however they were written', async () => {
    await queueMutationBatch(batch({ sequence: 5 }))
    await queueMutationBatch(batch({ sequence: 1 }))
    await queueMutationBatch(batch({ sequence: 3 }))

    const read = await getQueuedMutationBatches('attempt-1')

    expect(read.map((item) => item.sequence)).toEqual([1, 3, 5])
  })

  // The key is attempt + client + sequence, so re-saving the same batch has to
  // update it rather than pile up a second copy that would be sent twice.
  it('overwrites a batch with the same attempt, client and sequence', async () => {
    await queueMutationBatch(batch({ sequence: 2, answerMutations: [{ questionId: 'q1', value: 'First' }] }))
    await queueMutationBatch(batch({ sequence: 2, answerMutations: [{ questionId: 'q1', value: 'Second' }] }))

    const read = await getQueuedMutationBatches('attempt-1')

    expect(read).toHaveLength(1)
    expect(read[0].answerMutations[0].value).toBe('Second')
  })

  // Two tabs write the same sequence number independently; neither may stand on
  // the other, or one tab's answers vanish before they are ever sent.
  it('keeps two clients’ batches apart at the same sequence', async () => {
    await queueMutationBatch(batch({ sequence: 4, clientInstanceId: 'tab-a' }))
    await queueMutationBatch(batch({ sequence: 4, clientInstanceId: 'tab-b' }))

    const read = await getQueuedMutationBatches('attempt-1')

    expect(read).toHaveLength(2)
    expect(read.map((item) => item.clientInstanceId).sort()).toEqual(['tab-a', 'tab-b'])
  })

  it('reads only the attempt asked for', async () => {
    await queueMutationBatch(batch({ attemptId: 'attempt-1' }))
    await queueMutationBatch(batch({ attemptId: 'attempt-2' }))

    expect(await getQueuedMutationBatches('attempt-1')).toHaveLength(1)
    expect(await getQueuedMutationBatches('attempt-2')).toHaveLength(1)
    expect(await getQueuedMutationBatches('attempt-3')).toEqual([])
  })

  it('removes one batch and leaves the rest', async () => {
    await queueMutationBatch(batch({ sequence: 1 }))
    await queueMutationBatch(batch({ sequence: 2 }))

    await removeQueuedMutationBatch({ attemptId: 'attempt-1', clientInstanceId: 'this-tab', sequence: 1 })

    expect((await getQueuedMutationBatches('attempt-1')).map((item) => item.sequence)).toEqual([2])
  })

  it('removing something that is not there is not an error', async () => {
    await expect(removeQueuedMutationBatch({
      attemptId: 'attempt-1', clientInstanceId: 'this-tab', sequence: 99,
    })).resolves.toBeUndefined()
  })

  it('survives a round trip of every mutation shape the exam produces', async () => {
    const rich = batch({
      sequence: 7,
      answerMutations: [
        { questionId: 'q1', value: 'True' },
        { questionId: 'q2', value: '' },
        { questionId: 'q3', value: ['B', 'D'] },
      ],
      reviewMutations: [{ questionId: 'q1', isFlagged: true }, { questionId: 'q2', isFlagged: false }],
    })
    await queueMutationBatch(rich)

    expect((await getQueuedMutationBatches('attempt-1'))[0]).toEqual(rich)
  })
})
