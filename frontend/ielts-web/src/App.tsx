import { Suspense, lazy, useCallback, useEffect, useEffectEvent, useMemo, useState } from 'react'
import { Route, Routes, useNavigate } from 'react-router-dom'
import { Save, Send, Settings, TriangleAlert, Volume2, X } from 'lucide-react'
import { countWords } from './wordCount'
import { formatRemaining, isFinished, isTimeUp, measureServerOffset, secondsRemaining } from './examClock'
import { ReadingWorkspace, type HighlightSeed } from './ReadingWorkspace'
import { ListeningWorkspace } from './ListeningWorkspace'
import { SpeakingWorkspace } from './SpeakingWorkspace'
import { ResultPage } from './ResultPage'
import { ResetPasswordPage } from './ResetPasswordPage'
import { ExamImage } from './ExamImage'
import { SkillLauncher, type LauncherMode } from './SkillLauncher'
import { AttemptHistory } from './AttemptHistory'
import { ClassesPanel } from './ClassesPanel'
import { CandidateAccountPanel } from './CandidateAccountPanel'
import {
  candidateProfile as storedCandidateProfile,
  loadClasses,
  loadHistory,
  withCandidateAuth,
  type AttemptHistoryEntry,
  type StudentClass,
  type CandidateProfile,
} from './candidateAuth'
import type { AnswerValue, Attempt, ExamSummary, FontScale, Group, Question, Skill, Theme } from './examTypes'
import { answerText, parseJson, readImage } from './examTypes'
import { getQueuedMutationBatches, queueMutationBatch, removeQueuedMutationBatch, type PendingMutationBatch } from './indexedDbAttemptQueue'
import { planReplay, restoredStateFrom } from './attemptRecovery'
import { deleteHighlight, deleteNote, getHighlights, getNotes, putHighlight, putNote, type AttemptNote, type PassageHighlight } from './annotationsDb'
import { ResizableSplit } from './ResizableSplit'

type AnswerBatchResult = {
  accepted: boolean
  outcome: 'Accepted' | 'Duplicate' | 'Stale' | 'Rejected'
  status: string
  acceptedSequence: number
}

type SubmitResult = { outcome: string; status: string; acceptedSequence: number }
type WritingTask = { group: Group; question: Question; task: number; minimumWords: number; prompt: string }

const attemptStorageKey = 'ielts-prototype-attempt-id'
const sessionStorageKey = 'ielts-test-session-id'
const clientInstanceStorageKey = 'ielts-client-instance-id'
const submitKeyPrefix = 'ielts-submit-key-'

/**
 * The browser's wall clock, read through one place. Everything that needs it in
 * the component reads it here so the countdown has a single, greppable source
 * of raw time — the corrected clock is the derived `now`, and that is what any
 * timing decision should use.
 */
function wallClockMs() {
  return Date.now()
}

function getClientInstanceId() {
  const existing = localStorage.getItem(clientInstanceStorageKey)
  if (existing) return existing
  const created = crypto.randomUUID()
  localStorage.setItem(clientInstanceStorageKey, created)
  return created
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

type TestSessionView = {
  sessionId: string
  sections: string[]
  currentIndex: number
  currentSection: string | null
  status: 'InProgress' | 'Completed'
  attemptIds: string[]
  currentAttemptId: string | null
}

// The console is more than a third of this application's source and no
// candidate ever opens it - there is deliberately no link to /admin from the
// candidate site. Loaded eagerly it was part of the one bundle every candidate
// downloads before they can start a test, often on a school connection. Split
// out, it is fetched only by the staff who navigate to it.
const AdminApp = lazy(async () => ({ default: (await import('./admin/AdminApp')).AdminApp }))

function App() {
  return (
    <Routes>
      <Route path="/" element={<CandidateApp />} />
      <Route path="/results/:attemptId" element={<ResultPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route
        path="/admin/*"
        element={
          <Suspense fallback={<p className="admin-loading" role="status">Loading the console...</p>}>
            <AdminApp />
          </Suspense>
        }
      />
    </Routes>
  )
}

function CandidateApp() {
  const navigate = useNavigate()
  const [exams, setExams] = useState<ExamSummary[]>([])
  const [attempt, setAttempt] = useState<Attempt | null>(null)
  const [candidateName, setCandidateName] = useState('')
  const [selectedSkill, setSelectedSkill] = useState<LauncherMode>('Reading')
  const [answers, setAnswers] = useState<Record<string, AnswerValue>>({})
  const [reviewFlags, setReviewFlags] = useState<Record<string, boolean>>({})
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('Loading practice tests...')
  const [connectionState, setConnectionState] = useState('Online')
  const [clientNow, setClientNow] = useState(() => wallClockMs())
  // How far the browser's clock is from the server's, measured rather than assumed.
  const [serverOffsetMs, setServerOffsetMs] = useState(0)
  const [sequence, setSequence] = useState(0)
  const [theme, setTheme] = useState<Theme>('standard')
  const [fontScale, setFontScale] = useState<FontScale>('standard')
  const [submitOpen, setSubmitOpen] = useState(false)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [highlights, setHighlights] = useState<PassageHighlight[]>([])
  const [notes, setNotes] = useState<AttemptNote[]>([])
  const [audioNowPlaying, setAudioNowPlaying] = useState('')
  const [clientInstanceId] = useState(getClientInstanceId)
  const [session, setSession] = useState<TestSessionView | null>(null)
  const [candidate, setCandidate] = useState<CandidateProfile | null>(() => storedCandidateProfile())
  const [history, setHistory] = useState<AttemptHistoryEntry[]>([])
  const [classes, setClasses] = useState<StudentClass[]>([])
  // Bumped to reload the class list after joining one.
  const [classesVersion, setClassesVersion] = useState(0)
  const api = import.meta.env.VITE_API_URL ?? ''
  const resumeAttemptFromEffect = useEffectEvent(resumeAttempt)
  const saveChangesFromEffect = useEffectEvent(saveChanges)
  const resumeAttemptFromOnlineEvent = useEffectEvent(resumeAttempt)

  // The countdown is drawn against a server-corrected clock, never the browser's
  // own. `timeIsUp` means the clock reached zero and the server has not caught
  // up yet: answers stop being taken here, and ending the attempt stays the
  // server's to do.
  const now = clientNow + serverOffsetMs
  const secondsLeft = secondsRemaining(attempt?.targetEndAtUtc, now)
  const timeIsUp = isTimeUp(attempt?.status, attempt?.targetEndAtUtc, now)
  const finishExpiredFromEffect = useEffectEvent(finishExpired)
  const syncServerClockFromEffect = useEffectEvent(syncServerClock)

  // Reloaded when the signed-in candidate changes and each time the launcher is
  // shown again, so a test just finished appears without a page refresh.
  useEffect(() => {
    // Nothing to load while sitting a test, or while nobody is signed in. The
    // stale list is not cleared here because nothing renders it in either case.
    if (!candidate || attempt) return
    let cancelled = false
    void loadHistory().then((entries) => {
      if (cancelled) return
      if (entries === null) { setCandidate(null); return }
      setHistory(entries)
    })
    return () => { cancelled = true }
  }, [candidate, attempt])

  // Same shape as the history above, and for the same reason: a class joined or
  // a paper newly set should appear without a page refresh.
  useEffect(() => {
    if (!candidate || attempt) return
    let cancelled = false
    void loadClasses().then((joined) => {
      if (cancelled) return
      if (joined === null) { setCandidate(null); return }
      setClasses(joined)
    })
    return () => { cancelled = true }
  }, [candidate, attempt, classesVersion])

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
    // Only the browser's own tick; the offset is applied where `now` is derived,
    // so a re-synchronisation does not restart the interval.
    const interval = window.setInterval(() => setClientNow(wallClockMs()), 1000)
    return () => window.clearInterval(interval)
  }, [])

  /**
   * Keeps the countdown honest. A browser clock drifts, and a suspended laptop
   * comes back wrong by however long it was asleep, so the offset is re-measured
   * on a schedule and every time the tab or the connection comes back rather
   * than once at the start.
   */
  useEffect(() => {
    void syncServerClockFromEffect()
    const interval = window.setInterval(() => { void syncServerClockFromEffect() }, 60_000)
    const resync = () => { if (document.visibilityState === 'visible') void syncServerClockFromEffect() }
    document.addEventListener('visibilitychange', resync)
    window.addEventListener('online', resync)
    return () => {
      window.clearInterval(interval)
      document.removeEventListener('visibilitychange', resync)
      window.removeEventListener('online', resync)
    }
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
    if (!attempt || attempt.status !== 'InProgress' || timeIsUp) return
    if (sequence <= attempt.lastAcceptedSequence) return
    const timer = window.setTimeout(() => { void saveChangesFromEffect(sequence, answers, reviewFlags) }, 700)
    return () => window.clearTimeout(timer)
  }, [answers, attempt, reviewFlags, sequence, timeIsUp])

  // Waits for the server to finish the attempt, rather than asking it to. The
  // deadline belongs to the server and it ends the attempt on its own — including
  // for a candidate whose laptop is shut — so all this does is watch for the
  // marked paper and show it.
  useEffect(() => {
    if (!timeIsUp) return
    let cancelled = false
    let timer = 0
    const poll = async () => {
      if (cancelled || await finishExpiredFromEffect()) return
      timer = window.setTimeout(() => { void poll() }, 1500)
    }
    void poll()
    return () => { cancelled = true; window.clearTimeout(timer) }
  }, [timeIsUp])

  const attemptId = attempt?.attemptId
  useEffect(() => {
    if (!attemptId) return
    let cancelled = false
    void getHighlights(attemptId).then((items) => { if (!cancelled) setHighlights(items) }).catch(() => { if (!cancelled) setHighlights([]) })
    void getNotes(attemptId).then((items) => { if (!cancelled) setNotes(items) }).catch(() => { if (!cancelled) setNotes([]) })
    return () => { cancelled = true }
  }, [attemptId])

  function createHighlight(seed: HighlightSeed) {
    if (!attempt) return
    const record: PassageHighlight = { id: crypto.randomUUID(), attemptId: attempt.attemptId, ...seed, createdAt: new Date().toISOString() }
    setHighlights((current) => [...current, record])
    void putHighlight(record).catch(() => setMessage('Highlight could not be saved on this device'))
  }

  function removeHighlight(id: string) {
    setHighlights((current) => current.filter((highlight) => highlight.id !== id))
    void deleteHighlight(id).catch(() => setMessage('Highlight could not be removed on this device'))
  }

  function addNote(input: { anchorId: string; anchorLabel: string; text: string }) {
    if (!attempt) return
    const record: AttemptNote = { id: crypto.randomUUID(), attemptId: attempt.attemptId, ...input, createdAt: new Date().toISOString() }
    setNotes((current) => [...current, record])
    void putNote(record).catch(() => setMessage('Note could not be saved on this device'))
  }

  function removeNote(id: string) {
    setNotes((current) => current.filter((note) => note.id !== id))
    void deleteNote(id).catch(() => setMessage('Note could not be removed on this device'))
  }

  const handlePlaybackChange = useCallback((playing: boolean, title: string) => {
    setAudioNowPlaying(playing ? title : '')
  }, [])

  /**
   * Records how far this browser's clock is from the server's. Half the round
   * trip is the closest estimate of the moment the server read its own clock,
   * which keeps a slow connection from being mistaken for a wrong clock.
   */
  function applyServerTime(serverNowUtc: string | undefined, sentAt: number) {
    const offset = measureServerOffset(serverNowUtc, sentAt, wallClockMs())
    if (offset !== null) setServerOffsetMs(offset)
  }

  async function syncServerClock() {
    const sentAt = wallClockMs()
    try {
      const response = await fetch(`${api}/api/time`)
      if (!response.ok) return
      const body = await response.json() as { serverNowUtc: string }
      applyServerTime(body.serverNowUtc, sentAt)
    } catch {
      // Unreachable: keep the offset already measured rather than falling back
      // to the browser clock, which is the thing being corrected for.
    }
  }

  /**
   * The name that goes on the paper. A signed-in candidate's account name wins
   * over the walk-in box, which the launcher locks and leaves empty for them —
   * without this their own paper came back headed "Anonymous".
   */
  function sittingName(): string | null {
    return candidate?.displayName || candidateName || null
  }

  async function resumeAttempt(attemptId: string) {
    const sentAt = wallClockMs()
    try {
      const response = await fetch(`${api}/api/attempts/${attemptId}`, { headers: withCandidateAuth() })
      if (!response.ok) { localStorage.removeItem(attemptStorageKey); return }
      const loaded = await response.json() as Attempt
      // A paper that is already finished has nothing left to sit. Reopening the
      // workspace for it would put a running clock above a test that is over,
      // so it goes to its result instead.
      if (isFinished(loaded.status)) {
        localStorage.removeItem(attemptStorageKey)
        navigate(`/results/${loaded.attemptId}`)
        return
      }
      loadAttempt(loaded, sentAt)
      await replayQueuedChanges(loaded, true)
    } catch {
      setConnectionState('Offline')
      setMessage('The saved attempt could not be resumed.')
    }
  }

  function loadAttempt(loaded: Attempt, sentAt: number) {
    setAttempt(loaded)
    setAnswers(loaded.answers ?? {})
    setReviewFlags(loaded.reviewFlags ?? {})
    setSequence(loaded.lastAcceptedSequence)
    // Every attempt response carries the server's clock, so opening a test is
    // itself a synchronisation and the countdown starts already corrected.
    applyServerTime(loaded.serverNowUtc, sentAt)
    setConnectionState('Online')
    setHighlights([])
    setNotes([])
    setAudioNowPlaying('')
  }

  async function startExam(exam: ExamSummary, skill: Skill) {
    setSession(null)
    localStorage.removeItem(sessionStorageKey)
    setBusy(true)
    setMessage(`Creating ${skill} attempt...`)
    try {
      const createResponse = await fetch(`${api}/api/attempts`, {
        // Signed in or not: the header is simply absent when nobody is, and the
        // attempt is then kept against nobody.
        method: 'POST', headers: withCandidateAuth({ 'Content-Type': 'application/json' }),
        body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId, candidateName: sittingName(), sectionType: skill }),
      })
      if (!createResponse.ok) throw new Error('Create failed')
      const created = await createResponse.json() as Attempt
      const startSentAt = wallClockMs()
      const startResponse = await fetch(`${api}/api/attempts/${created.attemptId}/start`, {
        method: 'POST', headers: withCandidateAuth(),
      })
      if (!startResponse.ok) throw new Error('Start failed')
      const started = await startResponse.json() as Attempt
      localStorage.setItem(attemptStorageKey, started.attemptId)
      loadAttempt(started, startSentAt)
      setMessage('All changes saved')
    } catch {
      setConnectionState('Offline')
      setMessage(`Could not start the ${skill} test.`)
    } finally {
      setBusy(false)
    }
  }

  async function startFullTest(exam: ExamSummary, sections: Skill[]) {
    setBusy(true)
    setMessage('Preparing your full test...')
    try {
      const response = await fetch(`${api}/api/test-sessions`, {
        method: 'POST', headers: withCandidateAuth({ 'Content-Type': 'application/json' }),
        body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId, candidateName: sittingName(), sections }),
      })
      if (!response.ok) throw new Error('Session failed')
      const created = await response.json() as TestSessionView
      await enterSessionAttempt(created)
    } catch {
      setConnectionState('Offline')
      setMessage('Could not start the full test.')
    } finally {
      setBusy(false)
    }
  }

  /** Loads the attempt the session is currently on and remembers both for refresh recovery. */
  async function enterSessionAttempt(view: TestSessionView) {
    setSession(view)
    localStorage.setItem(sessionStorageKey, view.sessionId)
    if (!view.currentAttemptId) { setMessage('Full test complete.'); return }
    const sentAt = wallClockMs()
    const response = await fetch(`${api}/api/attempts/${view.currentAttemptId}`, { headers: withCandidateAuth() })
    if (!response.ok) { setMessage('Could not open the next section.'); return }
    const loaded = await response.json() as Attempt
    localStorage.setItem(attemptStorageKey, loaded.attemptId)
    loadAttempt(loaded, sentAt)
    setMessage(`${loaded.sectionType} section started.`)
  }

  async function advanceSession() {
    if (!session) return
    setBusy(true)
    try {
      const response = await fetch(`${api}/api/test-sessions/${session.sessionId}/advance`, {
        method: 'POST', headers: withCandidateAuth(),
      })
      if (!response.ok) { setMessage('Could not move to the next section.'); return }
      const next = await response.json() as TestSessionView
      if (next.status === 'Completed' || !next.currentAttemptId) {
        const lastAttemptId = attempt?.attemptId
        setSession(next)
        localStorage.removeItem(sessionStorageKey)
        exitAttempt()
        setMessage('Full test complete. Well done.')
        if (lastAttemptId) navigate(`/results/${lastAttemptId}`)
        return
      }

      await enterSessionAttempt(next)
    } finally {
      setBusy(false)
    }
  }

  function updateAnswer(questionId: string, value: AnswerValue) {
    setAnswers((current) => ({ ...current, [questionId]: value }))
    setSequence((current) => current + 1)
    setMessage('Changes pending')
  }

  function updateReview(questionId: string, isFlagged: boolean) {
    setReviewFlags((current) => ({ ...current, [questionId]: isFlagged }))
    setSequence((current) => current + 1)
    setMessage('Changes pending')
  }

  async function saveChanges(batchSequence: number, batchAnswers: Record<string, AnswerValue>, batchReviewFlags: Record<string, boolean>) {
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
        method: 'POST', headers: withCandidateAuth({ 'Content-Type': 'application/json' }),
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
      const plan = planReplay(pending, clientInstanceId, loaded.lastAcceptedSequence)

      if (restoreLocalState && plan.replay.length > 0) {
        const restored = restoredStateFrom(plan.replay)
        setAnswers((current) => ({ ...current, ...restored.answers }))
        setReviewFlags((current) => ({ ...current, ...restored.reviewFlags }))
        setSequence((current) => Math.max(current, restored.sequence))
      }

      // Already accepted, so they would otherwise be re-sent for ever: the
      // server answers Duplicate and the batch never clears itself.
      for (const batch of plan.discard) {
        await removeQueuedMutationBatch(batch)
      }

      for (const batch of plan.replay) {
        setMessage('Restoring saved changes...')
        const sent = await transmitMutationBatch(batch)
        if (!sent) return false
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
    await syncServerClock()
    const needsSave = sequence > attempt.lastAcceptedSequence
    if (needsSave && !await saveChanges(sequence, answers, reviewFlags)) { setBusy(false); return }
    if (!await replayQueuedChanges(attempt)) { setBusy(false); return }
    setMessage('Submitting...')
    try {
      const response = await fetch(`${api}/api/attempts/${attempt.attemptId}/submit`, {
        method: 'POST',
        headers: withCandidateAuth({ 'Content-Type': 'application/json' }),
        body: JSON.stringify({ idempotencyKey: getSubmitKey(attempt.attemptId) }),
      })
      if (!response.ok) { setMessage('Submission conflicted with server state'); return }
      const result = await response.json() as SubmitResult
      setAttempt((current) => current ? { ...current, status: result.status, lastAcceptedSequence: result.acceptedSequence } : current)
      setMessage(result.outcome === 'Submitted' || result.outcome === 'Duplicate' ? 'Test submitted' : result.outcome)
      setSubmitOpen(false)
      // A full test keeps the shell until its last section is finished, because
      // the session still has to be advanced. A single skill is done here.
      if (!session) navigate(`/results/${attempt.attemptId}`)
    } catch {
      setConnectionState('Offline')
      setMessage('Could not submit while offline')
    } finally {
      setBusy(false)
    }
  }

  /**
   * Picks up the attempt once the clock has run out. Returns whether the server
   * has ended it, so the caller knows to stop asking. Answers are replaced by
   * what the server accepted: those are the ones being marked, and showing
   * anything else would tell the candidate their paper says something it does not.
   */
  async function finishExpired(): Promise<boolean> {
    if (!attempt) return true
    const sentAt = wallClockMs()
    try {
      const response = await fetch(`${api}/api/attempts/${attempt.attemptId}`, { headers: withCandidateAuth() })
      if (!response.ok) return false
      const loaded = await response.json() as Attempt
      applyServerTime(loaded.serverNowUtc, sentAt)
      if (loaded.status === 'InProgress') return false

      setAttempt(loaded)
      setAnswers(loaded.answers ?? {})
      setReviewFlags(loaded.reviewFlags ?? {})
      setConnectionState('Online')
      setMessage(loaded.status === 'Expired'
        ? 'Time is up. Your answers were submitted automatically.'
        : 'Test submitted')
      if (!session) navigate(`/results/${loaded.attemptId}`)
      return true
    } catch {
      setConnectionState('Offline')
      return false
    }
  }

  function exitAttempt() {
    localStorage.removeItem(attemptStorageKey)
    localStorage.removeItem(sessionStorageKey)
    setSession(null)
    setAttempt(null)
    setAnswers({})
    setReviewFlags({})
    setSequence(0)
    setHighlights([])
    setNotes([])
    setAudioNowPlaying('')
    setMessage('Choose a skill to begin.')
  }

  if (!attempt) {
    return (
      <>
        <CandidateAccountPanel profile={candidate} onChange={setCandidate} />
        {candidate && (
          <ClassesPanel
            classes={classes}
            exams={exams}
            busy={busy}
            onJoined={() => setClassesVersion((version) => version + 1)}
            onStart={(exam, skill) => void startExam(exam, skill)}
          />
        )}
        <SkillLauncher
          exams={exams}
          candidateName={candidate?.displayName ?? candidateName}
          candidateNameLocked={Boolean(candidate)}
          selectedSkill={selectedSkill}
          busy={busy}
          message={message}
          onCandidateNameChange={setCandidateName}
          onSelectSkill={setSelectedSkill}
          onStart={(exam, skill) => void startExam(exam, skill)}
          onStartFullTest={(exam, sections) => void startFullTest(exam, sections)}
        />
        {candidate && (
          <AttemptHistory
            entries={history}
            exams={exams}
            onOpenResult={(attemptId) => navigate(`/results/${attemptId}`)}
          />
        )}
      </>
    )
  }

  // Between sections of a full test the score is not shown; results come after the last section.
  const midSession = Boolean(session) && session!.currentIndex + 1 < session!.sections.length
  const section = attempt.snapshot.sections.find((item) => item.type === attempt.sectionType)
  const finished = isFinished(attempt.status)
  const answersLocked = attempt.status !== 'InProgress' || timeIsUp
  const warning = secondsLeft <= 300 && secondsLeft > 0
  const critical = secondsLeft <= 120 && secondsLeft > 0
  const timerClass = critical ? 'timer critical' : warning ? 'timer warning' : 'timer'

  return (
    <main className="exam-shell" data-theme={theme} data-font-scale={fontScale}>
      <a className="skip-link" href="#exam-content">Skip to test content</a>
      <header className="exam-topbar">
        <div className="topbar-left" title={attempt.snapshot.examName}>
          <p className="exam-kicker">IELTS {attempt.sectionType}</p>
          {session && <p className="session-progress">Full test · section {session.currentIndex + 1} of {session.sections.length} · {session.sections.join(' → ')}</p>}
          <p className="topbar-candidate">{attempt.candidateName || 'Anonymous'}</p>
          {audioNowPlaying && (
            <p className="audio-live" role="status"><Volume2 size={14} className="audio-live-icon" aria-hidden="true" />Audio is playing: {audioNowPlaying}</p>
          )}
        </div>
        <div className="topbar-center">
          <strong className={timerClass} aria-live="polite">
            {critical && <TriangleAlert size={17} aria-hidden="true" />}
            {' '}Time left {formatRemaining(secondsLeft)}
            {critical && <span className="sr-only">. Less than two minutes remaining.</span>}
          </strong>
        </div>
        <div className="topbar-right">
          <div className="exam-status-strip">
            <span>Connection: {connectionState}</span>
            <span role="status">Autosave: {message}</span>
          </div>
          <div className="exam-controls" aria-label="Display settings">
            {/* One Settings control rather than two bare dropdowns, which is how
                the real computer-delivered test presents text size and colour. */}
            <div className="exam-settings">
              <button
                className={settingsOpen ? 'exam-settings-toggle open' : 'exam-settings-toggle'}
                onClick={() => setSettingsOpen((open) => !open)}
                aria-expanded={settingsOpen}
                aria-controls="exam-settings-panel"
              >
                <Settings size={15} aria-hidden="true" />Settings
              </button>
              {settingsOpen && (
                <div className="exam-settings-panel" id="exam-settings-panel" role="group" aria-label="Display settings">
                  <label htmlFor="setting-font">Text size</label>
                  <select id="setting-font" value={fontScale} onChange={(event) => setFontScale(event.target.value as FontScale)}>
                    <option value="standard">Standard text</option>
                    <option value="large">Large text</option>
                    <option value="extraLarge">Extra large text</option>
                  </select>
                  <label htmlFor="setting-theme">Colours</label>
                  <select id="setting-theme" value={theme} onChange={(event) => setTheme(event.target.value as Theme)}>
                    <option value="standard">Standard</option>
                    <option value="yellowBlack">Yellow on Black</option>
                    <option value="blackYellow">Black on Yellow</option>
                    <option value="blueLight">Blue on Light Blue</option>
                  </select>
                </div>
              )}
            </div>
            {!answersLocked && <button onClick={() => void saveAndRestore()} disabled={busy} title="Save now and restore pending local changes"><Save size={15} aria-hidden="true" />Save</button>}
            <button onClick={exitAttempt}>Exit</button>
            {/* Speaking answers nothing, so there is nothing to submit: a
                submitted set comes back as a report of nought out of nought.
                Exit is the way out of a practice session. */}
            {!answersLocked && section?.type !== 'Speaking' && (
              <button className="submit-button" onClick={() => setSubmitOpen(true)}>
                <Send size={15} aria-hidden="true" />Submit
              </button>
            )}
          </div>
        </div>
      </header>

      <div id="exam-content" className="exam-content-region">
        {section?.type === 'Reading' && <ReadingWorkspace section={section} answers={answers} reviewFlags={reviewFlags} disabled={answersLocked} highlights={highlights} notes={notes} onAnswer={updateAnswer} onReview={updateReview} onCreateHighlight={createHighlight} onRemoveHighlight={removeHighlight} onAddNote={addNote} onRemoveNote={removeNote} />}
        {section?.type === 'Listening' && <ListeningWorkspace section={section} answers={answers} reviewFlags={reviewFlags} disabled={answersLocked} onAnswer={updateAnswer} onReview={updateReview} onPlaybackChange={handlePlaybackChange} />}
        {section?.type === 'Writing' && <WritingWorkspace attempt={attempt} answers={answers} locked={answersLocked} onAnswer={updateAnswer} />}
        {section?.type === 'Speaking' && <SpeakingWorkspace section={section} />}
        {!section && <div className="workspace-message">This section is unavailable.</div>}
      </div>
      {session && attempt.status !== 'InProgress' && (
        <div className="session-next" role="status">
          <p>
            {session.currentIndex + 1 < session.sections.length
              ? `${attempt.sectionType} finished. Next up: ${session.sections[session.currentIndex + 1]}.`
              : `${attempt.sectionType} finished. That was the last section.`}
          </p>
          <button className="admin-primary" onClick={() => void advanceSession()} disabled={busy}>
            {busy ? 'Loading...' : session.currentIndex + 1 < session.sections.length ? `Continue to ${session.sections[session.currentIndex + 1]}` : 'Finish full test'}
          </button>
        </div>
      )}
      {timeIsUp && (
        <div className="completion-banner" role="status">
          Time is up. Your answers are being submitted and marked — this takes a moment.
        </div>
      )}
      {!midSession && !timeIsUp && !finished && attempt.status !== 'InProgress' && (
        <div className="completion-banner" role="status">This {attempt.sectionType} test is {attempt.status.toLowerCase()}.</div>
      )}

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

function WritingWorkspace({ attempt, answers, locked, onAnswer }: { attempt: Attempt; answers: Record<string, AnswerValue>; locked: boolean; onAnswer: (id: string, value: AnswerValue) => void }) {
  const tasks = useMemo(() => getWritingTasks(attempt), [attempt])
  const [activeTask, setActiveTask] = useState(0)
  const [mobilePane, setMobilePane] = useState<'prompt' | 'editor'>('prompt')
  const task = tasks[activeTask]
  return (
    <>
      <div className="mobile-pane-tabs" role="tablist" aria-label="Writing panes"><button className={mobilePane === 'prompt' ? 'active' : ''} onClick={() => setMobilePane('prompt')}>Question</button><button className={mobilePane === 'editor' ? 'active' : ''} onClick={() => setMobilePane('editor')}>Answer</button></div>
      <div className="writing-workspace">
        <ResizableSplit
          storageKey="ielts-writing-split-ratio"
          ariaLabel="Writing task and answer editor"
          left={(
            <section className={mobilePane === 'prompt' ? 'prompt-pane active' : 'prompt-pane'} aria-label="Writing task prompt">
              {task && <article><p className="task-label">Writing Task {task.task}</p><h2>{task.group.title}</h2><p className="instructions">{task.group.instructions}</p><ExamImage image={readImage(task.group.contentJson)} className="writing-figure" /><div className="question-card"><p>{task.prompt}</p></div><p className="minimum-note">Write at least {task.minimumWords} words.</p></article>}
            </section>
          )}
          right={(
            <section className={mobilePane === 'editor' ? 'editor-pane active' : 'editor-pane'} aria-label="Writing answer editor">
              <div className="editor-column">
                {task && <textarea value={answerText(answers[task.question.id])} onChange={(event) => onAnswer(task.question.id, event.target.value)} className="writing-editor" spellCheck={false} autoComplete="off" autoCorrect="off" autoCapitalize="off" data-gramm="false" data-gramm_editor="false" data-enable-grammarly="false" aria-label={`Writing Task ${task.task} answer`} disabled={locked} />}
                <div className="editor-statusbar" role="status">Word count: <strong>{task ? countWords(answerText(answers[task.question.id])) : 0}</strong>{task && <span> — Minimum: {task.minimumWords}</span>}</div>
              </div>
            </section>
          )}
        />
      </div>
      <footer className="exam-footer"><nav className="task-nav" aria-label="Writing task navigation">{tasks.map((item, index) => <button key={item.question.id} className={index === activeTask ? 'active' : ''} onClick={() => { setActiveTask(index); setMobilePane('prompt') }} aria-current={index === activeTask ? 'step' : undefined}>Task {item.task}<span>{countWords(answerText(answers[item.question.id])) > 0 ? ' answered' : ' not answered'}</span></button>)}</nav></footer>
    </>
  )
}

export default App
