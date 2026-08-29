import type { AnswerValue } from './examTypes'

export type PendingMutationBatch = {
  attemptId: string
  clientInstanceId: string
  sequence: number
  answerMutations: { questionId: string; value: AnswerValue }[]
  reviewMutations: { questionId: string; isFlagged: boolean }[]
  createdAt: string
}

const databaseName = 'ielts-attempt-recovery'
const storeName = 'pending-mutations'
const databaseVersion = 1

function batchKey(batch: Pick<PendingMutationBatch, 'attemptId' | 'clientInstanceId' | 'sequence'>) {
  return `${batch.attemptId}:${batch.clientInstanceId}:${batch.sequence}`
}

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(databaseName, databaseVersion)
    request.onerror = () => reject(request.error ?? new Error('Unable to open local recovery storage.'))
    request.onupgradeneeded = () => {
      const database = request.result
      const store = database.createObjectStore(storeName, { keyPath: 'key' })
      store.createIndex('attemptId', 'attemptId', { unique: false })
    }
    request.onsuccess = () => resolve(request.result)
  })
}

export async function queueMutationBatch(batch: PendingMutationBatch) {
  const database = await openDatabase()
  try {
    await new Promise<void>((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readwrite')
      transaction.objectStore(storeName).put({ ...batch, key: batchKey(batch) })
      transaction.onerror = () => reject(transaction.error ?? new Error('Unable to save local changes.'))
      transaction.oncomplete = () => resolve()
    })
  } finally {
    database.close()
  }
}

export async function getQueuedMutationBatches(attemptId: string): Promise<PendingMutationBatch[]> {
  const database = await openDatabase()
  try {
    return await new Promise((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readonly')
      const request = transaction.objectStore(storeName).index('attemptId').getAll(attemptId)
      request.onerror = () => reject(request.error ?? new Error('Unable to read local changes.'))
      request.onsuccess = () => resolve((request.result as (PendingMutationBatch & { key: string })[])
        .map(({ key: _key, ...batch }) => batch)
        .sort((left, right) => left.sequence - right.sequence))
    })
  } finally {
    database.close()
  }
}

export async function removeQueuedMutationBatch(batch: Pick<PendingMutationBatch, 'attemptId' | 'clientInstanceId' | 'sequence'>) {
  const database = await openDatabase()
  try {
    await new Promise<void>((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readwrite')
      transaction.objectStore(storeName).delete(batchKey(batch))
      transaction.onerror = () => reject(transaction.error ?? new Error('Unable to clear local changes.'))
      transaction.oncomplete = () => resolve()
    })
  } finally {
    database.close()
  }
}
