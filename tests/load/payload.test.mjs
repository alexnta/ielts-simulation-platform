import test from 'node:test'
import assert from 'node:assert/strict'
import {
  assertBatchShape,
  assertDisposableTarget,
  batchPayload,
  chooseWorkload,
  hasOptions,
  textAnswer,
} from './payload.js'

test('batchPayload creates cumulative full snapshot mutations and explicit flags', () => {
  const payload = batchPayload({
    attemptId: 'attempt-1',
    clientInstanceId: 'client-1',
    sequence: 2,
    answerValues: { q1: 'answer 1', q2: '' },
    reviewFlags: { q1: true, q2: false },
  })

  assert.equal(payload.attemptId, 'attempt-1')
  assert.equal(payload.clientInstanceId, 'client-1')
  assert.equal(payload.sequence, 2)
  assert.deepEqual(payload.answerMutations, [
    { questionId: 'q1', value: 'answer 1' },
    { questionId: 'q2', value: '' },
  ])
  assert.deepEqual(payload.reviewMutations, [
    { questionId: 'q1', isFlagged: true },
    { questionId: 'q2', isFlagged: false },
  ])
  assert.match(payload.createdAt, /^\d{4}-\d{2}-\d{2}T/)
})

test('assertBatchShape rejects missing sequence and duplicate mutation ids', () => {
  assert.throws(() => assertBatchShape({ clientInstanceId: 'c', sequence: 0, answerMutations: [], reviewMutations: [] }), /sequence/)
  assert.throws(() => assertBatchShape({
    clientInstanceId: 'c',
    sequence: 1,
    answerMutations: [{ questionId: 'q', value: 'a' }, { questionId: 'q', value: 'b' }],
    reviewMutations: [],
  }), /unique questionId/)
  assert.throws(() => assertBatchShape({
    clientInstanceId: 'c',
    sequence: 1,
    answerMutations: [],
    reviewMutations: [{ questionId: 'q', isFlagged: true }, { questionId: 'q', isFlagged: false }],
  }), /unique questionId/)
})

test('assertBatchShape rejects implicit answer values and non-boolean review flags', () => {
  assert.throws(() => assertBatchShape({
    clientInstanceId: 'c',
    sequence: 1,
    answerMutations: [{ questionId: 'q', value: null }],
    reviewMutations: [],
  }), /explicit/)
  assert.throws(() => assertBatchShape({
    clientInstanceId: 'c',
    sequence: 1,
    answerMutations: [],
    reviewMutations: [{ questionId: 'q', isFlagged: 'yes' }],
  }), /boolean/)
})

test('chooseWorkload validates the selectable workload list', () => {
  globalThis.__ENV = {}
  assert.equal(chooseWorkload(), 'autosave')
  globalThis.__ENV = { WORKLOAD: 'long-writing' }
  assert.equal(chooseWorkload(), 'long-writing')
  globalThis.__ENV = { WORKLOAD: 'bogus' }
  assert.throws(() => chooseWorkload(), /WORKLOAD must be one of/)
})

test('assertDisposableTarget is an operator attestation guard and refuses the known live URL', () => {
  globalThis.__ENV = { BASE_URL: 'http://localhost:8091' }
  assert.throws(() => assertDisposableTarget(), /IELTS_LOAD_TARGET=disposable/)
  globalThis.__ENV = { BASE_URL: 'https://ielts.taile07cc0.ts.net/', IELTS_LOAD_TARGET: 'disposable' }
  assert.throws(() => assertDisposableTarget(), /known live tailnet/)
  globalThis.__ENV = { BASE_URL: 'http://localhost:8091///', IELTS_LOAD_TARGET: 'disposable' }
  assert.equal(assertDisposableTarget(), 'http://localhost:8091')
})

test('textAnswer and hasOptions keep generated values predictable', () => {
  assert.equal(textAnswer('abcdef123456', 3), 'answer-abcdef12-3')
  assert.ok(textAnswer('abcdef123456', 3, true).length > 500)
  assert.equal(hasOptions({ definitionJson: '{"options":["A"]}' }), true)
  assert.equal(hasOptions({ definitionJson: '{"other":true}' }), false)
  assert.equal(hasOptions({ definitionJson: 'not-json' }), false)
})
