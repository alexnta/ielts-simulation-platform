export function assertDisposableTarget() {
  const base = (__ENV.BASE_URL || '').trim()
  const acknowledged = (__ENV.IELTS_LOAD_TARGET || '').trim() === 'disposable'
  if (!base) {
    throw new Error('BASE_URL is required. Start an isolated stack first, then set BASE_URL to it.')
  }
  if (!acknowledged) {
    throw new Error('Refusing to write load-test attempts without IELTS_LOAD_TARGET=disposable.')
  }
  if (/^https:\/\/ielts\.taile07cc0\.ts\.net\/?$/i.test(base)) {
    throw new Error('Refusing to run against the known live tailnet deployment.')
  }
  return base.replace(/\/+$/, '')
}

export function chooseWorkload() {
  const workload = (__ENV.WORKLOAD || 'autosave').trim().toLowerCase()
  const allowed = ['autosave', 'long-writing', 'reconnect-replay', 'submission-burst']
  if (!allowed.includes(workload)) {
    throw new Error(`WORKLOAD must be one of ${allowed.join(', ')}.`)
  }
  return workload
}

export function batchPayload({ attemptId, clientInstanceId, sequence, answerValues, reviewFlags }) {
  const payload = {
    attemptId,
    clientInstanceId,
    sequence,
    answerMutations: Object.entries(answerValues).map(([questionId, value]) => ({ questionId, value })),
    reviewMutations: Object.entries(reviewFlags).map(([questionId, isFlagged]) => ({ questionId, isFlagged })),
    createdAt: new Date().toISOString(),
  }
  assertBatchShape(payload)
  return payload
}

export function assertBatchShape(payload) {
  if (!payload || typeof payload !== 'object') throw new Error('batch payload must be an object')
  if (!payload.clientInstanceId || typeof payload.clientInstanceId !== 'string') throw new Error('clientInstanceId is required')
  if (!Number.isInteger(payload.sequence) || payload.sequence < 1) throw new Error('sequence must be a positive integer')
  if (!Array.isArray(payload.answerMutations)) throw new Error('answerMutations must be an array')
  if (!Array.isArray(payload.reviewMutations)) throw new Error('reviewMutations must be an array')
  const answerIds = new Set()
  for (const mutation of payload.answerMutations) {
    if (!mutation.questionId || answerIds.has(mutation.questionId)) throw new Error('answerMutations must have unique questionId values')
    answerIds.add(mutation.questionId)
    if (mutation.value === undefined || mutation.value === null) throw new Error('answer mutation values must be explicit')
  }
  const reviewIds = new Set()
  for (const mutation of payload.reviewMutations) {
    if (!mutation.questionId || reviewIds.has(mutation.questionId)) throw new Error('reviewMutations must have unique questionId values')
    reviewIds.add(mutation.questionId)
    if (typeof mutation.isFlagged !== 'boolean') throw new Error('review isFlagged must be boolean')
  }
  return true
}

export function textAnswer(questionId, sequence, longWriting = false) {
  if (!longWriting) return `answer-${questionId.slice(0, 8)}-${sequence}`
  const sentence = `This is load-test writing sentence ${sequence} for question ${questionId.slice(0, 8)}.`
  return Array.from({ length: Math.min(24 + sequence * 4, 120) }, (_, index) => `${sentence} ${index + 1}`).join(' ')
}

export function hasOptions(question) {
  try {
    const definition = JSON.parse(question.definitionJson)
    return Array.isArray(definition.options) && definition.options.length > 0
  } catch (_error) {
    return false
  }
}
