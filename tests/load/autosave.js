/**
 * Realistic IELTS autosave/load harness.
 *
 * It deliberately refuses to run unless the operator supplies BASE_URL and sets
 * IELTS_LOAD_TARGET=disposable as an attestation that the target is isolated.
 * That guard is not automatic isolation detection. The script creates real
 * attempts and can submit them; never point it at the tailnet/live deployment or
 * a development database you care about.
 *
 * Examples:
 *   BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable k6 run tests/load/autosave.js
 *   WORKLOAD=long-writing BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable VUS=10 DURATION=1m k6 run tests/load/autosave.js
 *   WORKLOAD=reconnect-replay BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable k6 run tests/load/autosave.js
 *   WORKLOAD=submission-burst BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable VUS=30 k6 run tests/load/autosave.js
 */
import http from 'k6/http'
import { check, sleep } from 'k6'
import { Trend, Rate } from 'k6/metrics'
import { assertDisposableTarget, batchPayload, chooseWorkload, hasOptions, textAnswer } from './payload.js'

const BASE = assertDisposableTarget()
const WORKLOAD = chooseWorkload()
const VUS = Number(__ENV.VUS || 30)
const DURATION = __ENV.DURATION || '2m'
const THINK_SECONDS = Number(__ENV.THINK_SECONDS || (WORKLOAD === 'reconnect-replay' ? 0 : 4))
const SNAPSHOT_STEP = Number(__ENV.SNAPSHOT_STEP || 2)
const SUBMISSION_BURST_PREP_SECONDS = Number(__ENV.SUBMISSION_BURST_PREP_SECONDS || 45)

const saveDuration = new Trend('autosave_duration', true)
const saveFailures = new Rate('autosave_failures')
const submitDuration = new Trend('submit_duration', true)
const submitFailures = new Rate('submit_failures')

export const options = {
  scenarios: scenarioFor(WORKLOAD),
  thresholds: {
    autosave_duration: ['p(95)<500'],
    autosave_failures: ['rate<0.01'],
    submit_failures: ['rate<0.01'],
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
  },
}

function scenarioFor(workload) {
  if (workload === 'submission-burst') {
    return {
      submission_burst: {
        executor: 'per-vu-iterations',
        vus: VUS,
        iterations: 1,
        maxDuration: `${SUBMISSION_BURST_PREP_SECONDS + 120}s`,
      },
    }
  }
  return {
    classroom: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: VUS },
        { duration: DURATION, target: VUS },
        { duration: '15s', target: 0 },
      ],
      gracefulRampDown: '30s',
    },
  }
}

export function setup() {
  const exams = http.get(`${BASE}/api/catalog/exams`)
  check(exams, { 'catalog answers': (r) => r.status === 200 })
  const catalog = exams.json()
  const sectionType = WORKLOAD === 'long-writing' ? 'Writing' : 'Reading'
  const candidates = catalog.filter((exam) =>
    exam.sections.some((section) => section.type === sectionType && section.questionCount > 0))
  if (candidates.length === 0) throw new Error(`No published exam has a ${sectionType} section to sit.`)

  const exam = candidates.sort((a, b) => sectionQuestions(b, sectionType) - sectionQuestions(a, sectionType))[0]
  const version = http.get(`${BASE}/api/catalog/exams/${exam.examId}/versions/${exam.examVersionId}`)
  check(version, { 'exam version answers': (r) => r.status === 200 })
  const questionIds = collectQuestionIds(version.json(), sectionType, WORKLOAD === 'long-writing')
  if (questionIds.length === 0) throw new Error(`Exam ${exam.code} has no ${sectionType} questions suitable for ${WORKLOAD}.`)

  const submitAtEpochMs = WORKLOAD === 'submission-burst' ? Date.now() + SUBMISSION_BURST_PREP_SECONDS * 1000 : null
  if (submitAtEpochMs) console.log(`submission-burst will synchronize submit calls at ${new Date(submitAtEpochMs).toISOString()}`)
  console.log(`WORKLOAD=${WORKLOAD}; sitting ${exam.code} ${sectionType}; ${questionIds.length} question ids; BASE_URL=${BASE}`)
  return { examId: exam.examId, examVersionId: exam.examVersionId, sectionType, questionIds, submitAtEpochMs }
}

function sectionQuestions(exam, sectionType) {
  const section = exam.sections.find((item) => item.type === sectionType)
  return section ? section.questionCount : 0
}

function collectQuestionIds(version, sectionType, allowOptions) {
  const ids = []
  for (const section of version.sections) {
    if (section.type !== sectionType) continue
    for (const part of section.parts) {
      for (const group of part.questionGroups) {
        for (const question of group.questions) {
          if (allowOptions || (question.type !== 'MultipleSelect' && !hasOptions(question))) ids.push(question.id)
        }
      }
    }
  }
  return ids
}

export default function (data) {
  const headers = { headers: { 'Content-Type': 'application/json' } }
  const attemptId = createAndStartAttempt(data, headers)
  if (!attemptId) return

  const clientInstanceId = `load-${WORKLOAD}-${__VU}-${__ITER}`
  const answerValues = {}
  const reviewFlags = {}
  let sequence = 0

  if (WORKLOAD === 'submission-burst') {
    sequence = saveFullSnapshot(data, headers, attemptId, clientInstanceId, sequence, answerValues, reviewFlags, data.questionIds.length)
    waitUntil(data.submitAtEpochMs)
    submitAttempt(headers, attemptId, `${clientInstanceId}-submit`)
    return
  }

  for (let index = 0; index < data.questionIds.length; index += SNAPSHOT_STEP) {
    const upto = Math.min(index + SNAPSHOT_STEP, data.questionIds.length)
    sequence = saveFullSnapshot(data, headers, attemptId, clientInstanceId, sequence, answerValues, reviewFlags, upto)
    if (WORKLOAD !== 'reconnect-replay') sleep(THINK_SECONDS)
  }

  if (WORKLOAD === 'reconnect-replay') {
    // Simulate a tab reconnecting with several durable queued full snapshots:
    // same client id, increasing sequence, cumulative answers/flags, no think time.
    for (let replay = 0; replay < 3; replay += 1) {
      sequence = saveFullSnapshot(data, headers, attemptId, clientInstanceId, sequence, answerValues, reviewFlags, data.questionIds.length)
    }
  }

  submitAttempt(headers, attemptId, `${clientInstanceId}-submit`)
}

function createAndStartAttempt(data, headers) {
  const created = http.post(`${BASE}/api/attempts`, JSON.stringify({
    examId: data.examId,
    examVersionId: data.examVersionId,
    candidateName: `Load ${WORKLOAD} VU ${__VU}`,
    sectionType: data.sectionType,
  }), headers)
  if (!check(created, { 'attempt created': (r) => r.status === 200 })) return null
  const attemptId = created.json('attemptId')

  const started = http.post(`${BASE}/api/attempts/${attemptId}/start`, null, headers)
  if (!check(started, { 'attempt started': (r) => r.status === 200 })) return null
  return attemptId
}

function saveFullSnapshot(data, headers, attemptId, clientInstanceId, sequence, answerValues, reviewFlags, upto) {
  for (const questionId of data.questionIds.slice(0, upto)) {
    answerValues[questionId] = textAnswer(questionId, sequence + 1, WORKLOAD === 'long-writing')
    reviewFlags[questionId] = (sequence + questionId.charCodeAt(0)) % 3 === 0
  }
  const payload = batchPayload({ attemptId, clientInstanceId, sequence: sequence + 1, answerValues, reviewFlags })
  const saved = http.post(`${BASE}/api/attempts/${attemptId}/answers/batch`, JSON.stringify(payload), headers)
  const result = responseJson(saved)
  const accepted = saved.status === 200 && (result?.accepted === true || result?.outcome === 'Duplicate')
  saveDuration.add(saved.timings.duration)
  saveFailures.add(!accepted)
  check(saved, {
    'batch returned HTTP 200': (r) => r.status === 200,
    'batch outcome accepted': () => accepted,
  })
  return sequence + 1
}

function waitUntil(epochMs) {
  if (!epochMs) return
  const remainingSeconds = (epochMs - Date.now()) / 1000
  if (remainingSeconds > 0) sleep(remainingSeconds)
}

function submitAttempt(headers, attemptId, idempotencyKey) {
  const submitted = http.post(`${BASE}/api/attempts/${attemptId}/submit`, JSON.stringify({ idempotencyKey }), headers)
  submitDuration.add(submitted.timings.duration)
  submitFailures.add(submitted.status !== 200)
  check(submitted, { 'paper submitted': (r) => r.status === 200 })
}

function responseJson(response) {
  try {
    return response.json()
  } catch (_error) {
    return null
  }
}
