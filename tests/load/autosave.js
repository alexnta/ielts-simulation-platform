/**
 * Autosave under a classroom's worth of candidates.
 *
 * NFR-PERF-001 promises an answer batch back inside 500 ms, and autosave is the
 * hottest path in the product: every candidate in the room is typing into it for
 * an hour, and every batch goes through Redis to PostgreSQL. Nothing measured
 * that until this existed, so the number in the requirement was a hope.
 *
 * Each virtual user sits a real paper - create, start, save repeatedly, submit -
 * rather than hammering one endpoint, because the cost of a batch depends on the
 * attempt it belongs to.
 *
 *   k6 run tests/load/autosave.js
 *   BASE_URL=http://localhost:8091 VUS=30 DURATION=2m k6 run tests/load/autosave.js
 *
 * Point it at a stack you are willing to fill with attempts. It writes real ones.
 */
import http from 'k6/http'
import { check, sleep } from 'k6'
import { Trend, Rate } from 'k6/metrics'

const BASE = __ENV.BASE_URL || 'http://localhost:8091'
const VUS = Number(__ENV.VUS || 30)
const DURATION = __ENV.DURATION || '2m'

// A candidate types, pauses, types. Saving every few seconds is what the SPA
// does; hammering with no think time would measure a machine nobody is using.
const THINK_SECONDS = Number(__ENV.THINK_SECONDS || 4)

const saveDuration = new Trend('autosave_duration', true)
const saveFailures = new Rate('autosave_failures')

export const options = {
  scenarios: {
    a_classroom: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: VUS },
        { duration: DURATION, target: VUS },
        { duration: '15s', target: 0 },
      ],
      gracefulRampDown: '30s',
    },
  },
  thresholds: {
    // The requirement, as an assertion.
    'autosave_duration': ['p(95)<500'],
    'autosave_failures': ['rate<0.01'],
    'http_req_failed': ['rate<0.01'],
  },
}

export function setup() {
  const exams = http.get(`${BASE}/api/catalog/exams`)
  check(exams, { 'catalog answers': (r) => r.status === 200 })

  const withReading = exams.json().filter((exam) =>
    exam.sections.some((section) => section.type === 'Reading' && section.questionCount > 0))
  if (withReading.length === 0) {
    throw new Error('No published exam has a Reading section to sit.')
  }

  // The longest paper available: more questions per batch is the harder case,
  // and it is the one a real Reading test presents.
  const exam = withReading.sort((a, b) =>
    readingQuestions(b) - readingQuestions(a))[0]

  const version = http.get(`${BASE}/api/catalog/exams/${exam.examId}/versions/${exam.examVersionId}`)
  const questionIds = []
  for (const section of version.json().sections) {
    if (section.type !== 'Reading') continue
    for (const part of section.parts) {
      for (const group of part.questionGroups) {
        for (const question of group.questions) {
          // Only the free-text types, so one value shape fits every question and
          // the server does not reject a batch for a reason unrelated to load.
          if (question.type !== 'MultipleSelect' && !hasOptions(question)) {
            questionIds.push(question.id)
          }
        }
      }
    }
  }
  if (questionIds.length === 0) {
    throw new Error(`Exam ${exam.code} has no free-text Reading questions to type into.`)
  }

  console.log(`Sitting ${exam.code} - ${questionIds.length} typeable questions`)
  return { examId: exam.examId, examVersionId: exam.examVersionId, questionIds }
}

function readingQuestions(exam) {
  const reading = exam.sections.find((section) => section.type === 'Reading')
  return reading ? reading.questionCount : 0
}

function hasOptions(question) {
  try {
    const definition = JSON.parse(question.definitionJson)
    return Array.isArray(definition.options) && definition.options.length > 0
  } catch (error) {
    return false
  }
}

export default function (data) {
  const json = { headers: { 'Content-Type': 'application/json' } }

  const created = http.post(`${BASE}/api/attempts`, JSON.stringify({
    examId: data.examId,
    examVersionId: data.examVersionId,
    candidateName: `Load VU ${__VU}`,
    sectionType: 'Reading',
  }), json)
  if (!check(created, { 'attempt created': (r) => r.status === 200 })) {
    return
  }
  const attemptId = created.json('attemptId')

  const started = http.post(`${BASE}/api/attempts/${attemptId}/start`, null, json)
  check(started, { 'attempt started': (r) => r.status === 200 })

  const clientInstanceId = `load-${__VU}-${__ITER}`
  let sequence = 0

  // Answer a couple of questions per save, the way typing into the next blank
  // reaches the server.
  for (let index = 0; index < data.questionIds.length; index += 2) {
    sequence += 1
    const mutations = data.questionIds.slice(index, index + 2).map((questionId) => ({
      questionId,
      value: `answer-${sequence}`,
    }))

    const saved = http.post(`${BASE}/api/attempts/${attemptId}/answers/batch`, JSON.stringify({
      clientInstanceId,
      sequence,
      answerMutations: mutations,
      reviewMutations: [],
    }), json)

    saveDuration.add(saved.timings.duration)
    saveFailures.add(saved.status !== 200)
    check(saved, { 'batch accepted': (r) => r.status === 200 })

    sleep(THINK_SECONDS)
  }

  const submitted = http.post(`${BASE}/api/attempts/${attemptId}/submit`,
    JSON.stringify({ idempotencyKey: `${clientInstanceId}-${Date.now()}` }), json)
  check(submitted, { 'paper submitted': (r) => r.status === 200 })
}
