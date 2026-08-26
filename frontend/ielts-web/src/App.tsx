import { useEffect, useEffectEvent, useMemo, useState } from 'react'
import { Route, Routes } from 'react-router-dom'
import { Send, X } from 'lucide-react'
import { countWords } from './wordCount'
import { ReadingWorkspace } from './ReadingWorkspace'
import { ListeningWorkspace } from './ListeningWorkspace'
import { ResultView } from './ResultView'
import { SkillLauncher } from './SkillLauncher'
import { AdminApp } from './admin/AdminApp'
import type { Attempt, ExamSummary, FontScale, Group, Question, Skill, Theme } from './examTypes'
import { parseJson } from './examTypes'
import { getQueuedMutationBatches, queueMutationBatch, removeQueuedMutationBatch, type PendingMutationBatch } from './indexedDbAttemptQueue'

type AnswerBatchResult = {
  accepted: boolean
  outcome: 'Accepted' | 'Duplicate' | 'Stale' | 'Rejected'
  status: string
  acceptedSequence: number
}

type SubmitResult = { outcome: string; status: string; acceptedSequence: number }
type WritingTask = { group: Group; question: Question; task: number; minimumWords: number; prompt: string }

const attemptStorageKey = 'ielts-prototype-attempt-id'
const clientInstanceStorageKey = 'ielts-client-instance-id'
const submitKeyPrefix = 'ielts-submit-key-'

function getClientInstanceId() {
  const existing = localStorage.getItem(clientInstanceStorageKey)
  if (existing) return existing
  const created = crypto.randomUUID()
  localStorage.setItem(clientInstanceStorageKey, created)
  return created
}

function formatTime(seconds: number) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

function getSubmitKey(attemptId: string) {
  const storageKey = `${submitKeyPrefix}${attemptId}`
  const existing = localStorage.getItem(storageKey)
  if (existing) return existing
  const created = crypto.randomUUID()
  localStorage.setItem(storageKey, created)
  return created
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
      return { group, question, task: definition.task ?? groupMeta.task ?? question.number, minimumWords: definition.minimumWords ?? groupMeta.minimumWords ?? 0, prompt: definition.prompt ?? group.instructions }
    })
    .sort((left, right) => left.task - right.task)
}

function App() {
  return (
    <Routes>
      <Route path="/" element={<CandidateApp />} />
      <Route path="/admin/*" element={<AdminApp />} />
    </Routes>
  )
}

function CandidateApp() {
  const [exams, setExams] = useState<ExamSummary[]>([])
  const [attempt, setAttempt] = useState<Attempt | null>(null)
  const [candidateName, setCandidateName] = useState('')
  const [selectedSkill, setSelectedSkill] = useState<Skill>('Reading')
  const [answers, setAnswers] = useState<Record<string, string>>({})
  const [reviewFlags, setReviewFlags] = useState<Record<string, boolean>>({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('Loading practice tests...')
  const [connectionState, setConnectionState] = useState('Online')
  const [now, setNow] = useState(0)
  const [sequence, setSequence] = useState(0)
  const [theme, setTheme] = useState<Theme>('standard')
  const [fontScale, setFontScale] = useState<FontScale>('standard')
  const [submitOpen, setSubmitOpen] = useState(false)
  const [clientInstanceId] = useState(getClientInstanceId)
  const api = import.meta.env.VITE_API_URL ?? ''
  const resumeAttemptFromEffect = useEffectEvent(resumeAttempt)
  const saveChangesFromEffect = useEffectEvent(saveChanges)
  const resumeAttemptFromOnlineEvent = useEffectEvent(resumeAttempt)

  useEffect(() => {
    void fetch(`${api}/api/catalog/exams`)
      .then(async (response) => {
        if (!response.ok) throw new Error('Catalog unavailable')
        const items = await response.json() as ExamSummary[]
        setExams(items)
        setMessage(items.length > 0 ? 'Choose a skill to begin.' : 'No published tests are available.')
      })
      .catch(() => { setConnectionState('Offline'); setMessage('The practice library is unavailable.') })

    const savedAttemptId = localStorage.getItem(attemptStorageKey)
    if (savedAttemptId) void resumeAttemptFromEffect(savedAttemptId)
  }, [api])

  useEffect(() => {
    const interval = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(interval)
  }, [])

  useEffect(() => {
    function handleOnline() {
      const savedAttemptId = localStorage.getItem(attemptStorageKey)
      if (savedAttemptId) void resumeAttemptFromOnlineEvent(savedAttemptId)
    }

    window.addEventListener('online', handleOnline)
    return () => window.removeEventListener('online', handleOnline)
  }, [])

  useEffect(() => {
    if (!attempt || attempt.status !== 'InProgress' || sequence <= attempt.lastAcceptedSequence) return
    const timer = window.setTimeout(() => { void saveChangesFromEffect(sequence, answers, reviewFlags) }, 700)
    return () => window.clearTimeout(timer)
  }, [answers, attempt, reviewFlags, sequence])

  async function resumeAttempt(attemptId: string) {
    try {
      const response = await fetch(`${api}/api/attempts/${attemptId}`)
      if (!response.ok) { localStorage.removeItem(attemptStorageKey); return }
      const loaded = await response.json() as Attempt
      loadAttempt(loaded)
      await replayQueuedChanges(loaded, true)
    } catch {
      setConnectionState('Offline')
      setMessage('The saved attempt could not be resumed.')
    }
  }

  function loadAttempt(loaded: Attempt) {
    setAttempt(loaded)
    setAnswers(loaded.answers ?? {})
    setReviewFlags(loaded.reviewFlags ?? {})
    setSequence(loaded.lastAcceptedSequence)
    setNow(Date.parse(loaded.serverNowUtc))
    setConnectionState('Online')
  }

  async function startExam(exam: ExamSummary, skill: Skill) {
    if (skill !== 'Reading' && skill !== 'Writing' && skill !== 'Listening') return
    setBusy(true)
    setMessage(`Creating ${skill} attempt...`)
    try {
      const createResponse = await fetch(`${api}/api/attempts`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId, candidateName: candidateName || null, sectionType: skill }),
      })
      if (!createResponse.ok) throw new Error('Create failed')
      const created = await createResponse.json() as Attempt
      const startResponse = await fetch(`${api}/api/attempts/${created.attemptId}/start`, { method: 'POST' })
      if (!startResponse.ok) throw new Error('Start failed')
      const started = await startResponse.json() as Attempt
      localStorage.setItem(attemptStorageKey, started.attemptId)
      loadAttempt(started)
      setMessage('All changes saved')
    } catch {
      setConnectionState('Offline')
      setMessage(`Could not start the ${skill} test.`)
    } finally {
      setBusy(false)
    }
  }

  function updateAnswer(questionId: string, value: string) {
    setAnswers((current) => ({ ...current, [questionId]: value }))
    setSequence((current) => current + 1)
    setMessage('Changes pending')
  }

  function updateReview(questionId: string, isFlagged: boolean) {
    setReviewFlags((current) => ({ ...current, [questionId]: isFlagged }))
    setSequence((current) => current + 1)
    setMessage('Changes pending')
  }

  async function saveChanges(batchSequence: number, batchAnswers: Record<string, string>, batchReviewFlags: Record<string, boolean>) {
    if (!attempt || attempt.status !== 'InProgress') return false
    const batch: PendingMutationBatch = {
      attemptId: attempt.attemptId,
      clientInstanceId,
      sequence: batchSequence,
      answerMutations: Object.entries(batchAnswers).map(([questionId, value]) => ({ questionId, value })),
      reviewMutations: Object.entries(batchReviewFlags).map(([questionId, isFlagged]) => ({ questionId, isFlagged })),
      createdAt: new Date().toISOString(),
    }

    try {
      await queueMutationBatch(batch)
      setMessage('Saving...')
    } catch {
      setMessage('Local recovery storage is unavailable')
      return false
    }

    return transmitMutationBatch(batch)
  }

  async function transmitMutationBatch(batch: PendingMutationBatch) {
    try {
      const response = await fetch(`${api}/api/attempts/${batch.attemptId}/answers/batch`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(batch),
      })
      if (!response.ok) { setMessage(response.status === 409 ? 'Changes conflicted with server state' : 'Save rejected'); return false }
      const result = await response.json() as AnswerBatchResult
      if (result.accepted || result.outcome === 'Duplicate') await removeQueuedMutationBatch(batch)
      setAttempt((current) => current ? { ...current, status: result.status, lastAcceptedSequence: Math.max(current.lastAcceptedSequence, result.acceptedSequence) } : current)
      setMessage(result.accepted || result.outcome === 'Duplicate' ? 'All changes saved' : result.outcome)
      setConnectionState('Online')
      return result.accepted || result.outcome === 'Duplicate'
    } catch {
      setConnectionState('Offline')
      setMessage('Offline - changes not saved')
      return false
    }
  }

  async function replayQueuedChanges(loaded: Attempt, restoreLocalState = false) {
    if (loaded.status !== 'InProgress') return true

    try {
      const pending = await getQueuedMutationBatches(loaded.attemptId)
      const replayable = pending.filter((batch) => batch.clientInstanceId === clientInstanceId && batch.sequence > loaded.lastAcceptedSequence)
      if (restoreLocalState && replayable.length > 0) {
        setAnswers((current) => Object.assign({}, current, ...replayable.map((batch) => Object.fromEntries(batch.answerMutations.map((mutation) => [mutation.questionId, mutation.value])))))
        setReviewFlags((current) => Object.assign({}, current, ...replayable.map((batch) => Object.fromEntries(batch.reviewMutations.map((mutation) => [mutation.questionId, mutation.isFlagged])))))
        setSequence((current) => Math.max(current, ...replayable.map((batch) => batch.sequence)))
      }
      for (const batch of pending) {
        if (batch.clientInstanceId !== clientInstanceId) continue
        if (batch.sequence <= loaded.lastAcceptedSequence) {
          await removeQueuedMutationBatch(batch)
          continue
        }

        setMessage('Restoring saved changes...')
        const restored = await transmitMutationBatch(batch)
        if (!restored) return false
      }
      setMessage('All changes saved')
      return true
    } catch {
      setMessage('Local changes are waiting to be restored')
      return false
    }
  }

  async function saveAndRestore() {
    if (!attempt || attempt.status !== 'InProgress') return
    setBusy(true)
    try {
      if (sequence > attempt.lastAcceptedSequence && !await saveChanges(sequence, answers, reviewFlags)) return
      await replayQueuedChanges(attempt)
    } finally {
      setBusy(false)
    }
  }

  async function submitAttempt() {
    if (!attempt || attempt.status !== 'InProgress') return
    setBusy(true)
    const needsSave = sequence > attempt.lastAcceptedSequence
    if (needsSave && !await saveChanges(sequence, answers, reviewFlags)) { setBusy(false); return }
    if (!await replayQueuedChanges(attempt)) { setBusy(false); return }
    setMessage('Submitting...')
    try {
      const response = await fetch(`${api}/api/attempts/${attempt.attemptId}/submit`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ idempotencyKey: getSubmitKey(attempt.attemptId) }),
      })
      if (!response.ok) { setMessage('Submission conflicted with server state'); return }
      const result = await response.json() as SubmitResult
      setAttempt((current) => current ? { ...current, status: result.status, lastAcceptedSequence: result.acceptedSequence } : current)
      setMessage(result.outcome === 'Submitted' || result.outcome === 'Duplicate' ? 'Test submitted' : result.outcome)
      setSubmitOpen(false)
    } catch {
      setConnectionState('Offline')
      setMessage('Could not submit while offline')
    } finally {
      setBusy(false)
    }
  }

  function exitAttempt() {
    localStorage.removeItem(attemptStorageKey)
    setAttempt(null)
    setAnswers({})
    setReviewFlags({})
    setSequence(0)
    setMessage('Choose a skill to begin.')
  }

  if (!attempt) return <SkillLauncher exams={exams} candidateName={candidateName} selectedSkill={selectedSkill} busy={busy} message={message} onCandidateNameChange={setCandidateName} onSelectSkill={setSelectedSkill} onStart={(exam, skill) => void startExam(exam, skill)} />

  const section = attempt.snapshot.sections.find((item) => item.type === attempt.sectionType)
  const secondsLeft = attempt.targetEndAtUtc ? Math.max(0, Math.ceil((Date.parse(attempt.targetEndAtUtc) - now) / 1000)) : 0
  const warning = secondsLeft <= 600 && secondsLeft > 0

  return (
    <main className="exam-shell" data-theme={theme} data-font-scale={fontScale}>
      <a className="skip-link" href="#exam-content">Skip to test content</a>
      <header className="exam-topbar">
        <div><p className="exam-kicker">IELTS {attempt.sectionType}</p><h1>{attempt.snapshot.examName}</h1></div>
        <div className="exam-status-strip">
          <span>Candidate: {attempt.candidateName || 'Anonymous'}</span>
          <span role="status">Connection: {connectionState}</span>
          <span role="status">Autosave: {message}</span>
          <strong className={warning ? 'timer warning' : 'timer'} aria-live="polite">Time left {formatTime(secondsLeft)}</strong>
        </div>
        <div className="exam-controls" aria-label="Display settings">
          <select value={fontScale} onChange={(event) => setFontScale(event.target.value as FontScale)} aria-label="Font size"><option value="standard">Standard text</option><option value="large">Large text</option><option value="extraLarge">Extra large text</option></select>
          <select value={theme} onChange={(event) => setTheme(event.target.value as Theme)} aria-label="Colour theme"><option value="standard">Standard</option><option value="yellowBlack">Yellow on Black</option><option value="blackYellow">Black on Yellow</option><option value="blueLight">Blue on Light Blue</option></select>
          <button onClick={exitAttempt}>Exit</button>
          {attempt.status === 'InProgress' && <button className="submit-button" onClick={() => setSubmitOpen(true)}><Send size={16} aria-hidden="true" />Submit</button>}
        </div>
      </header>

      <div id="exam-content" className="exam-content-region">
        {section?.type === 'Reading' && <ReadingWorkspace section={section} answers={answers} reviewFlags={reviewFlags} disabled={attempt.status !== 'InProgress'} secondsLeft={secondsLeft} connectionState={connectionState} saveStatus={message} busy={busy} onAnswer={updateAnswer} onReview={updateReview} onSave={() => void saveAndRestore()} onSubmit={() => setSubmitOpen(true)} />}
        {section?.type === 'Listening' && <ListeningWorkspace section={section} answers={answers} reviewFlags={reviewFlags} disabled={attempt.status !== 'InProgress'} onAnswer={updateAnswer} onReview={updateReview} />}
        {section?.type === 'Writing' && <WritingWorkspace attempt={attempt} answers={answers} onAnswer={updateAnswer} />}
        {!section && <div className="workspace-message">This section is unavailable.</div>}
      </div>
      {attempt.status === 'Submitted'
        ? <ResultView attemptId={attempt.attemptId} sectionType={attempt.sectionType} api={api} onExit={exitAttempt} />
        : attempt.status !== 'InProgress' && <div className="completion-banner" role="status">This {attempt.sectionType} test is {attempt.status.toLowerCase()}.</div>}

      {submitOpen && (
        <div className="modal-backdrop" role="presentation" onMouseDown={() => setSubmitOpen(false)} onKeyDown={(event) => { if (event.key === 'Escape') setSubmitOpen(false) }}>
          <section className="submit-dialog" role="dialog" aria-modal="true" aria-labelledby="submit-title" onMouseDown={(event) => event.stopPropagation()} ref={(element) => element?.querySelector<HTMLElement>('.dialog-actions button')?.focus()}>
            <button className="dialog-close" onClick={() => setSubmitOpen(false)} title="Close"><X size={20} aria-hidden="true" /></button>
            <p className="section-eyebrow">Final submission</p>
            <h2 id="submit-title">Submit your {attempt.sectionType} test?</h2>
            <p>You will not be able to change your answers after submission. Unanswered questions will be submitted as blank.</p>
            <div className="dialog-actions"><button onClick={() => setSubmitOpen(false)}>Continue test</button><button className="confirm-submit" disabled={busy} onClick={() => void submitAttempt()}><Send size={16} aria-hidden="true" />{busy ? 'Submitting...' : 'Submit test'}</button></div>
          </section>
        </div>
      )}
    </main>
  )
}

function WritingWorkspace({ attempt, answers, onAnswer }: { attempt: Attempt; answers: Record<string, string>; onAnswer: (id: string, value: string) => void }) {
  const tasks = useMemo(() => getWritingTasks(attempt), [attempt])
  const [activeTask, setActiveTask] = useState(0)
  const [mobilePane, setMobilePane] = useState<'prompt' | 'editor'>('prompt')
  const task = tasks[activeTask]
  return (
    <>
      <div className="mobile-pane-tabs" role="tablist" aria-label="Writing panes"><button className={mobilePane === 'prompt' ? 'active' : ''} onClick={() => setMobilePane('prompt')}>Question</button><button className={mobilePane === 'editor' ? 'active' : ''} onClick={() => setMobilePane('editor')}>Answer</button></div>
      <div className="writing-layout">
        <section className={mobilePane === 'prompt' ? 'prompt-pane active' : 'prompt-pane'} aria-label="Writing task prompt">{task && <article><p className="task-label">Writing Task {task.task}</p><h2>{task.group.title}</h2><p className="instructions">{task.group.instructions}</p><div className="question-card"><p>{task.prompt}</p></div><p className="minimum-note">Write at least {task.minimumWords} words.</p></article>}</section>
        <section className={mobilePane === 'editor' ? 'editor-pane active' : 'editor-pane'} aria-label="Writing answer editor">{task && <textarea value={answers[task.question.id] ?? ''} onChange={(event) => onAnswer(task.question.id, event.target.value)} className="writing-editor" spellCheck={false} autoComplete="off" autoCorrect="off" autoCapitalize="off" data-gramm="false" data-gramm_editor="false" data-enable-grammarly="false" aria-label={`Writing Task ${task.task} answer`} disabled={attempt.status !== 'InProgress'} />}</section>
      </div>
      <footer className="exam-footer"><nav className="task-nav" aria-label="Writing task navigation">{tasks.map((item, index) => <button key={item.question.id} className={index === activeTask ? 'active' : ''} onClick={() => { setActiveTask(index); setMobilePane('prompt') }} aria-current={index === activeTask ? 'step' : undefined}>Task {item.task}<span>{countWords(answers[item.question.id] ?? '') > 0 ? ' answered' : ' not answered'}</span></button>)}</nav><div className="word-count" role="status">Word count: <strong>{task ? countWords(answers[task.question.id] ?? '') : 0}</strong>{task && <span> Minimum: {task.minimumWords}</span>}</div></footer>
    </>
  )
}

export default App
