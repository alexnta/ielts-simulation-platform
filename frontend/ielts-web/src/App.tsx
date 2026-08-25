import { useEffect, useMemo, useState } from 'react'
import { countWords } from './wordCount'

type ExamSummary = {
  examId: string
  code: string
  name: string
  examVersionId: string
  versionNumber: number
}

type Question = {
  id: string
  number: number
  type: string
  definitionJson: string
}

type Group = {
  id: string
  title: string
  instructions: string
  contentJson: string
  questions: Question[]
}

type Section = {
  id: string
  type: string
  durationSeconds: number
  parts: { id: string; title: string; questionGroups: Group[] }[]
}

type Attempt = {
  attemptId: string
  candidateName?: string
  status: string
  sectionType: string
  serverNowUtc: string
  targetEndAtUtc?: string
  answers: Record<string, string>
  lastAcceptedSequence: number
  snapshot: { examName: string; sections: Section[] }
}

type AnswerBatchResult = {
  accepted: boolean
  outcome: 'Accepted' | 'Duplicate' | 'Stale' | 'Rejected'
  status: string
  acceptedSequence: number
}

type WritingTask = {
  group: Group
  question: Question
  task: number
  minimumWords: number
  prompt: string
}

type Theme = 'standard' | 'yellowBlack' | 'blackYellow' | 'blueLight'
type FontScale = 'standard' | 'large' | 'extraLarge'

const attemptStorageKey = 'ielts-prototype-attempt-id'
const clientInstanceStorageKey = 'ielts-client-instance-id'

function getClientInstanceId() {
  const existing = localStorage.getItem(clientInstanceStorageKey)
  if (existing) return existing

  const created = crypto.randomUUID()
  localStorage.setItem(clientInstanceStorageKey, created)
  return created
}

function parseJson<T>(json: string, fallback: T): T {
  try {
    return JSON.parse(json) as T
  } catch {
    return fallback
  }
}

function formatTime(seconds: number) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

function getWritingTasks(attempt: Attempt | null): WritingTask[] {
  const writing = attempt?.snapshot.sections.find((section) => section.type === 'Writing')
  if (!writing) return []

  return writing.parts
    .flatMap((part) => part.questionGroups)
    .flatMap((group) => group.questions.map((question) => ({ group, question })))
    .map(({ group, question }) => {
      const groupMeta = parseJson<{ task?: number; minimumWords?: number }>(group.contentJson, {})
      const definition = parseJson<{ task?: number; minimumWords?: number; prompt?: string }>(question.definitionJson, {})
      return {
        group,
        question,
        task: definition.task ?? groupMeta.task ?? question.number,
        minimumWords: definition.minimumWords ?? groupMeta.minimumWords ?? 0,
        prompt: definition.prompt ?? group.instructions,
      }
    })
    .sort((left, right) => left.task - right.task)
}

function App() {
  const [exams, setExams] = useState<ExamSummary[]>([])
  const [attempt, setAttempt] = useState<Attempt | null>(null)
  const [candidateName, setCandidateName] = useState('')
  const [activeTask, setActiveTask] = useState(0)
  const [answers, setAnswers] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('Ready')
  const [connectionState, setConnectionState] = useState('Online')
  const [now, setNow] = useState(0)
  const [sequence, setSequence] = useState(0)
  const [theme, setTheme] = useState<Theme>('standard')
  const [fontScale, setFontScale] = useState<FontScale>('standard')
  const [mobilePane, setMobilePane] = useState<'prompt' | 'editor'>('prompt')
  const [clientInstanceId] = useState(getClientInstanceId)

  const api = import.meta.env.VITE_API_URL ?? ''
  const writingTasks = useMemo(() => getWritingTasks(attempt), [attempt])
  const currentTask = writingTasks[activeTask]
  const secondsLeft = attempt?.targetEndAtUtc ? Math.max(0, Math.ceil((Date.parse(attempt.targetEndAtUtc) - now) / 1000)) : 0
  const warning = secondsLeft <= 600 && secondsLeft > 0

  useEffect(() => {
    void fetch(`${api}/api/catalog/exams`)
      .then((response) => response.json())
      .then((items: ExamSummary[]) => setExams(items))
      .catch(() => {
        setConnectionState('Offline')
        setMessage('API unavailable')
      })

    const savedAttemptId = localStorage.getItem(attemptStorageKey)
    if (savedAttemptId) {
      void fetch(`${api}/api/attempts/${savedAttemptId}`)
        .then(async (response) => {
          if (!response.ok) {
            localStorage.removeItem(attemptStorageKey)
            return
          }
          const loaded = await response.json() as Attempt
          setAttempt(loaded)
          setAnswers(loaded.answers)
          setSequence(loaded.lastAcceptedSequence)
          setNow(Date.parse(loaded.serverNowUtc))
          setConnectionState('Online')
          setMessage(loaded.status === 'InProgress' ? 'Autosave is ready' : loaded.status)
        })
        .catch(() => {
          setConnectionState('Offline')
          setMessage('Could not resume the attempt')
        })
    }
  }, [api])

  useEffect(() => {
    const interval = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(interval)
  }, [])

  useEffect(() => {
    if (!attempt || attempt.status !== 'InProgress' || sequence <= attempt.lastAcceptedSequence) return
    const timer = window.setTimeout(() => {
      setMessage('Saving...')
      void fetch(`${api}/api/attempts/${attempt.attemptId}/answers/batch`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          clientInstanceId,
          sequence,
          answerMutations: Object.entries(answers).map(([questionId, value]) => ({ questionId, value })),
          reviewMutations: [],
        }),
      })
        .then(async (response) => {
          if (!response.ok) {
            setMessage('Save rejected')
            return
          }
          const result = await response.json() as AnswerBatchResult
          setAttempt((current) => current ? { ...current, status: result.status, lastAcceptedSequence: result.acceptedSequence } : current)
          setMessage(result.accepted || result.outcome === 'Duplicate' ? 'Saved' : result.outcome)
          setConnectionState('Online')
        })
        .catch(() => {
          setConnectionState('Offline')
          setMessage('Offline')
        })
    }, 700)
    return () => window.clearTimeout(timer)
  }, [answers, api, attempt, clientInstanceId, sequence])

  function updateAnswer(questionId: string, value: string) {
    setAnswers((current) => ({ ...current, [questionId]: value }))
    setSequence((current) => current + 1)
  }

  async function startExam(exam: ExamSummary) {
    setBusy(true)
    setMessage('Creating Writing attempt...')
    try {
      const createResponse = await fetch(`${api}/api/attempts`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId, candidateName: candidateName || null, sectionType: 'Writing' }),
      })
      if (!createResponse.ok) throw new Error('Create failed')
      const created = await createResponse.json() as Attempt
      localStorage.setItem(attemptStorageKey, created.attemptId)
      const startResponse = await fetch(`${api}/api/attempts/${created.attemptId}/start`, { method: 'POST' })
      if (!startResponse.ok) throw new Error('Start failed')
      const started = await startResponse.json() as Attempt
      setAttempt(started)
      setAnswers(started.answers)
      setSequence(started.lastAcceptedSequence)
      setNow(Date.parse(started.serverNowUtc))
      setConnectionState('Online')
      setMessage('Autosave is ready')
    } catch {
      setConnectionState('Offline')
      setMessage('Could not start the Writing test')
    } finally {
      setBusy(false)
    }
  }

  if (!attempt) {
    return (
      <main className="min-h-screen bg-[#f0f0f0] text-[#202020]">
        <header className="border-b border-[#c9c9c9] bg-[#333] px-6 py-4 text-white">
          <p className="text-xs font-bold uppercase tracking-[0.22em] text-[#d7d7d7]">IELTS Writing Practice</p>
          <h1 className="mt-2 text-3xl font-semibold">Computer-delivered Writing simulation</h1>
        </header>
        <section className="mx-auto max-w-5xl px-6 py-12">
          <p className="max-w-2xl text-base leading-7 text-[#555]">Practice interface inspired by computer-delivered IELTS layouts. This is not an official IELTS test or official score.</p>
          <label className="mt-8 block max-w-md text-sm font-semibold">
            Candidate display name <span className="font-normal text-[#666]">(optional)</span>
            <input value={candidateName} onChange={(event) => setCandidateName(event.target.value)} className="mt-2 w-full rounded border border-[#bfbfbf] bg-white px-4 py-3 outline-none focus:border-[#003057] focus:ring-2 focus:ring-[#003057]/30" placeholder="Your name" />
          </label>
          <div className="mt-10 grid gap-4 md:grid-cols-2">
            {exams.map((exam) => (
              <article key={exam.examVersionId} className="rounded border border-[#c8c8c8] bg-white p-6 shadow-sm">
                <p className="text-xs font-bold uppercase tracking-[0.16em] text-[#646464]">Version {exam.versionNumber}</p>
                <h2 className="mt-3 text-2xl font-semibold">{exam.name}</h2>
                <p className="mt-2 text-sm text-[#555]">Writing Task 1 and Task 2 · 60 minutes</p>
                <button disabled={busy} onClick={() => void startExam(exam)} className="mt-7 rounded bg-[#003057] px-5 py-3 text-sm font-bold text-white hover:bg-[#0a4c85] disabled:opacity-50">{busy ? 'Preparing...' : 'Start Writing test'}</button>
              </article>
            ))}
          </div>
          <p className="mt-6 text-sm text-[#555]" role="status">{message}</p>
        </section>
      </main>
    )
  }

  return (
    <main className="exam-shell" data-theme={theme} data-font-scale={fontScale}>
      <header className="exam-topbar">
        <div>
          <p className="exam-kicker">IELTS Writing Practice</p>
          <h1>{attempt.snapshot.examName}</h1>
        </div>
        <div className="exam-status-strip">
          <span>Candidate: {attempt.candidateName || 'Anonymous'}</span>
          <span role="status">Connection: {connectionState}</span>
          <span role="status">Autosave: {message}</span>
          <strong className={warning ? 'timer warning' : 'timer'} aria-live="polite">Time left {formatTime(secondsLeft)}</strong>
        </div>
        <div className="exam-controls" aria-label="Display settings">
          <select value={fontScale} onChange={(event) => setFontScale(event.target.value as FontScale)} aria-label="Font size">
            <option value="standard">Standard text</option>
            <option value="large">Large text</option>
            <option value="extraLarge">Extra large text</option>
          </select>
          <select value={theme} onChange={(event) => setTheme(event.target.value as Theme)} aria-label="Colour theme">
            <option value="standard">Standard</option>
            <option value="yellowBlack">Yellow on Black</option>
            <option value="blackYellow">Black on Yellow</option>
            <option value="blueLight">Blue on Light Blue</option>
          </select>
          <button onClick={() => { localStorage.removeItem(attemptStorageKey); setAttempt(null) }}>Exit</button>
        </div>
      </header>

      <div className="mobile-pane-tabs" role="tablist" aria-label="Writing panes">
        <button className={mobilePane === 'prompt' ? 'active' : ''} onClick={() => setMobilePane('prompt')}>Question</button>
        <button className={mobilePane === 'editor' ? 'active' : ''} onClick={() => setMobilePane('editor')}>Answer</button>
      </div>

      <div className="writing-layout">
        <section className={mobilePane === 'prompt' ? 'prompt-pane active' : 'prompt-pane'} aria-label="Writing task prompt">
          {currentTask ? (
            <article>
              <p className="task-label">Writing Task {currentTask.task}</p>
              <h2>{currentTask.group.title}</h2>
              <p className="instructions">{currentTask.group.instructions}</p>
              <div className="question-card">
                <p>{currentTask.prompt}</p>
              </div>
              <p className="minimum-note">Write at least {currentTask.minimumWords} words.</p>
            </article>
          ) : (
            <p>No Writing tasks are available in this exam version.</p>
          )}
        </section>

        <section className={mobilePane === 'editor' ? 'editor-pane active' : 'editor-pane'} aria-label="Writing answer editor">
          {currentTask && (
            <textarea
              value={answers[currentTask.question.id] ?? ''}
              onChange={(event) => updateAnswer(currentTask.question.id, event.target.value)}
              className="writing-editor"
              spellCheck={false}
              autoComplete="off"
              autoCorrect="off"
              autoCapitalize="off"
              data-gramm="false"
              data-gramm_editor="false"
              data-enable-grammarly="false"
              placeholder="Type your response here..."
              aria-label={`Writing Task ${currentTask.task} answer`}
              disabled={attempt.status !== 'InProgress'}
            />
          )}
        </section>
      </div>

      <footer className="exam-footer">
        <nav className="task-nav" aria-label="Writing task navigation">
          {writingTasks.map((task, index) => {
            const words = countWords(answers[task.question.id] ?? '')
            return (
              <button key={task.question.id} className={index === activeTask ? 'active' : ''} onClick={() => { setActiveTask(index); setMobilePane('prompt') }} aria-current={index === activeTask ? 'step' : undefined}>
                Task {task.task}
                <span>{words > 0 ? ' answered' : ' not answered'}</span>
              </button>
            )
          })}
        </nav>
        <div className="word-count" role="status" aria-live="polite">
          Word count: <strong>{currentTask ? countWords(answers[currentTask.question.id] ?? '') : 0}</strong>
          {currentTask && <span> Minimum: {currentTask.minimumWords}</span>}
        </div>
      </footer>
    </main>
  )
}

export default App
