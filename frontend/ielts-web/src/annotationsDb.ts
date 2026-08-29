export type PassageHighlight = {
  id: string
  attemptId: string
  partId: string
  blockKey: string
  quote: string
  prefix: string
  suffix: string
  createdAt: string
}

export type AttemptNote = {
  id: string
  attemptId: string
  anchorId: string
  anchorLabel: string
  text: string
  createdAt: string
}

const databaseName = 'ielts-annotations'
const highlightStore = 'highlights'
const noteStore = 'notes'
const databaseVersion = 1

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(databaseName, databaseVersion)
    request.onerror = () => reject(request.error ?? new Error('Unable to open local annotation storage.'))
    request.onupgradeneeded = () => {
      const database = request.result
      if (!database.objectStoreNames.contains(highlightStore)) {
        const store = database.createObjectStore(highlightStore, { keyPath: 'id' })
        store.createIndex('attemptId', 'attemptId', { unique: false })
      }
      if (!database.objectStoreNames.contains(noteStore)) {
        const store = database.createObjectStore(noteStore, { keyPath: 'id' })
        store.createIndex('attemptId', 'attemptId', { unique: false })
      }
    }
    request.onsuccess = () => resolve(request.result)
  })
}

async function putRecord<T extends { attemptId: string }>(storeName: string, record: T): Promise<void> {
  const database = await openDatabase()
  try {
    await new Promise<void>((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readwrite')
      transaction.objectStore(storeName).put(record)
      transaction.onerror = () => reject(transaction.error ?? new Error('Unable to save annotation.'))
      transaction.oncomplete = () => resolve()
    })
  } finally {
    database.close()
  }
}

async function deleteRecord(storeName: string, id: string): Promise<void> {
  const database = await openDatabase()
  try {
    await new Promise<void>((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readwrite')
      transaction.objectStore(storeName).delete(id)
      transaction.onerror = () => reject(transaction.error ?? new Error('Unable to delete annotation.'))
      transaction.oncomplete = () => resolve()
    })
  } finally {
    database.close()
  }
}

async function getByAttempt<T extends { createdAt: string }>(storeName: string, attemptId: string): Promise<T[]> {
  const database = await openDatabase()
  try {
    return await new Promise((resolve, reject) => {
      const transaction = database.transaction(storeName, 'readonly')
      const request = transaction.objectStore(storeName).index('attemptId').getAll(attemptId)
      request.onerror = () => reject(request.error ?? new Error('Unable to read annotations.'))
      request.onsuccess = () => resolve((request.result as T[]).sort((left, right) => left.createdAt.localeCompare(right.createdAt)))
    })
  } finally {
    database.close()
  }
}

export function getHighlights(attemptId: string) {
  return getByAttempt<PassageHighlight>(highlightStore, attemptId)
}

export function putHighlight(highlight: PassageHighlight) {
  return putRecord(highlightStore, highlight)
}

export function deleteHighlight(id: string) {
  return deleteRecord(highlightStore, id)
}

export function getNotes(attemptId: string) {
  return getByAttempt<AttemptNote>(noteStore, attemptId)
}

export function putNote(note: AttemptNote) {
  return putRecord(noteStore, note)
}

export function deleteNote(id: string) {
  return deleteRecord(noteStore, id)
}
