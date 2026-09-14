import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  AdminUnauthorizedError,
  adminFetch,
  bandOptions,
  type CriterionFeedback,
  type WritingAnnotation,
  type WritingQueueAttempt,
  type WritingQueueExamOption,
  type WritingQueuePage,
  type WritingQueueTask,
  type WritingSubmissionDetails,
} from './api'
import { describeBand } from './bandDescriptors'
import { EssayAnnotator } from './EssayAnnotator'

const criteria = [
  ['taskAchievement', 'Task Achievement'],
  ['coherenceCohesion', 'Coherence & Cohesion'],
  ['lexicalResource', 'Lexical Resource'],
  ['grammaticalRange', 'Grammatical Range & Accuracy'],
] as const

type CriterionKey = (typeof criteria)[number][0]
type Bands = Record<CriterionKey, number>
const emptyBands: Bands = { taskAchievement: 6, coherenceCohesion: 6, lexicalResource: 6, grammaticalRange: 6 }

export type MarkingRequest = (path: string, init?: RequestInit) => Promise<Response>

export type MarkingLockedExam = {
  id: string
  label: string
}

/** How many sittings the server returns per page. */
const pageSize = 25

export function MarkingPage({
  request = adminFetch,
  backPath = '/admin',
  loginPath = '/admin/login',
  lockedExam,
  classLabel,
}: {
  request?: MarkingRequest
  backPath?: string
  loginPath?: string
  lockedExam?: MarkingLockedExam
  classLabel?: string
}) {
  const navigate = useNavigate()
  const [attempts, setAttempts] = useState<WritingQueueAttempt[]>([])
  const [examOptions, setExamOptions] = useState<WritingQueueExamOption[]>([])
  const [filter, setFilter] = useState<'PendingReview' | 'Marked' | ''>('PendingReview')
  const [examId, setExamId] = useState('')
  const [search, setSearch] = useState('')
  const [debouncedSearch, setDebouncedSearch] = useState('')
  const [page, setPage] = useState(0)
  const [totalCount, setTotalCount] = useState(0)
  const [open, setOpen] = useState<WritingSubmissionDetails | null>(null)
  const [prompt, setPrompt] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(true)
  const requestSeq = useRef(0)
  const loadFromEffect = useEffectEvent(load)
  const effectiveExamId = lockedExam?.id ?? examId

  // Typing in the search box should not fire a request per keystroke.
  useEffect(() => {
    const normalizedSearch = search.trim()
    if (normalizedSearch === debouncedSearch) return
    const timer = setTimeout(() => {
      setPage(0)
      setDebouncedSearch(normalizedSearch)
    }, 300)
    return () => clearTimeout(timer)
  }, [debouncedSearch, search])

  useEffect(() => { void loadFromEffect() }, [filter, effectiveExamId, debouncedSearch, page])

  async function load() {
    const seq = requestSeq.current + 1
    requestSeq.current = seq
    setLoading(true)
    setError('')
    try {
      const query = new URLSearchParams()
      if (filter) query.set('status', filter)
      if (effectiveExamId) query.set('examId', effectiveExamId)
      if (debouncedSearch) query.set('q', debouncedSearch)
      query.set('page', String(page))
      query.set('size', String(pageSize))
      const response = await request(`/api/admin/marking/writing/page?${query.toString()}`)
      if (!response.ok) throw new Error(String(response.status))
      const body = await response.json() as WritingQueuePage
      if (seq !== requestSeq.current) return
      setExamOptions(body.examOptions)
      setTotalCount(body.totalCount)
      const lastPage = Math.max(0, Math.ceil(body.totalCount / pageSize) - 1)
      if (page > lastPage) {
        setAttempts([])
        setPage(lastPage)
        return
      }
      setAttempts(body.attempts)
    } catch (exception) {
      if (seq !== requestSeq.current) return
      if (exception instanceof AdminUnauthorizedError) { navigate(loginPath); return }
      setError('Could not load the marking queue.')
    } finally {
      if (seq === requestSeq.current) setLoading(false)
    }
  }

  async function openSubmission(taskId: string) {
    setError('')
    setMessage('')
    setPrompt('')
    try {
      const response = await request(`/api/admin/marking/writing/${taskId}`)
      if (!response.ok) throw new Error(String(response.status))
      const details = await response.json() as WritingSubmissionDetails
      setOpen(details)
      void loadPrompt(details)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate(loginPath); return }
      setError('Could not open that submission.')
    }
  }

  /** The task prompt is loaded through the page request adapter so private class catalog reads stay authenticated. */
  async function loadPrompt(details: WritingSubmissionDetails) {
    try {
      const response = await request(`/api/catalog/exams/${details.examId}/versions/${details.examVersionId}`)
      if (!response.ok) return
      const version = await response.json() as {
        sections: { parts: { questionGroups: { questions: { id: string; definitionJson: string }[] }[] }[] }[]
      }
      const question = version.sections
        .flatMap((section) => section.parts)
        .flatMap((part) => part.questionGroups)
        .flatMap((group) => group.questions)
        .find((item) => item.id === details.questionId)
      if (question) setPrompt((JSON.parse(question.definitionJson) as { prompt?: string }).prompt ?? '')
    } catch {
      // The essay is still markable without the prompt; leave it blank.
    }
  }

  if (open) {
    return (
      <section className="admin-content">
        {message && <p className="admin-success" role="status">{message}</p>}
        <MarkingForm
          submission={open}
          prompt={prompt}
          onCancel={() => setOpen(null)}
          onOpenTask={(taskId) => void openSubmission(taskId)}
          onSaved={(saved) => {
            setOpen(null)
            setMessage(`Task ${saved.taskNumber} marked as band ${saved.overallBand?.toFixed(1)}.`)
            void load()
          }}
          onUnauthorized={() => navigate(loginPath)}
          request={request}
        />
      </section>
    )
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div>
          <p className="section-eyebrow">Writing{classLabel ? ` · ${classLabel}` : ''}</p>
          <h1>Marking queue</h1>
          {lockedExam && <p className="admin-hint">Limited to {lockedExam.label}.</p>}
        </div>
        <div className="admin-toolbar-actions">
          <button onClick={() => void load()} disabled={loading}>Refresh</button>
          <Link to={backPath} role="button">Back</Link>
        </div>
      </div>

      <div className="marking-filters">
        <div className="admin-field">
          <label htmlFor="marking-search">Find a candidate or exam</label>
          <input
            id="marking-search"
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Name, email or exam code"
          />
        </div>
        {lockedExam ? (
          <div className="admin-field">
            <label>Exam</label>
            <p className="admin-hint">{lockedExam.label}</p>
          </div>
        ) : (
          <div className="admin-field">
            <label htmlFor="marking-exam">Exam</label>
            <select id="marking-exam" value={examId} onChange={(event) => { setPage(0); setExamId(event.target.value) }}>
              <option value="">All exams</option>
              {examOptions.map((option) => <option key={option.id} value={option.id}>{option.label}</option>)}
            </select>
          </div>
        )}
        <div className="admin-field">
          <label htmlFor="marking-status">Status</label>
          <select id="marking-status" value={filter} onChange={(event) => { setPage(0); setFilter(event.target.value as typeof filter) }}>
            <option value="PendingReview">Awaiting marking</option>
            <option value="Marked">Marked</option>
            <option value="">All</option>
          </select>
        </div>
      </div>

      {error && <p className="admin-error" role="alert">{error}</p>}
      {message && <p className="admin-success" role="status">{message}</p>}

      {loading ? <p>Loading...</p> : (
        <table className="admin-table">
          <thead>
            <tr>
              <th scope="col">Candidate</th>
              <th scope="col">Exam</th>
              <th scope="col">Submitted</th>
              <th scope="col">Progress</th>
              <th scope="col">Tasks</th>
            </tr>
          </thead>
          <tbody>
            {attempts.map((attempt) => (
              <tr key={attempt.attemptId}>
                <td>
                  {attempt.candidateName
                    ? <><strong>{attempt.candidateName}</strong><span className="admin-subtle">{attempt.candidateEmail}</span></>
                    : <span className="admin-subtle">Walk-in sitting — no account</span>}
                </td>
                <td>
                  <strong>{attempt.examCode ?? '—'}</strong>
                  <span className="admin-subtle">{attempt.examName}</span>
                </td>
                <td>{new Date(attempt.submittedAtUtc).toLocaleString('en-US')}</td>
                <td><ProgressBadge attempt={attempt} /></td>
                <td className="marking-task-cell">
                  {attempt.tasks.map((task) => (
                    <button
                      key={task.id}
                      className={task.status === 'Marked' ? 'marking-task' : 'marking-task pending'}
                      onClick={() => void openSubmission(task.id)}
                    >
                      <span className="marking-task-name">Task {task.taskNumber}</span>
                      <span className="marking-task-meta">
                        {task.wordCount} words · {task.status === 'Marked'
                          ? `band ${task.overallBand?.toFixed(1)}`
                          : 'not marked'}
                      </span>
                    </button>
                  ))}
                </td>
              </tr>
            ))}
            {attempts.length === 0 && <tr><td colSpan={5}>Nothing to mark.</td></tr>}
          </tbody>
        </table>
      )}

      {!loading && totalCount > 0 && (
        <div className="marking-more">
          <button onClick={() => setPage((current) => Math.max(0, current - 1))} disabled={page === 0}>
            Previous
          </button>
          <span className="admin-subtle">
            Page {page + 1} of {Math.max(1, Math.ceil(totalCount / pageSize))} · {totalCount} sitting{totalCount === 1 ? '' : 's'}
          </span>
          <button
            onClick={() => setPage((current) => current + 1)}
            disabled={(page + 1) * pageSize >= totalCount}
          >
            Next
          </button>
        </div>
      )}
    </section>
  )
}

function ProgressBadge({ attempt }: { attempt: WritingQueueAttempt }) {
  if (attempt.status === 'Marked') {
    return <span className="admin-badge published">Marked</span>
  }
  if (attempt.status === 'PartiallyMarked') {
    return <span className="admin-badge draft">{attempt.markedTaskCount} of {attempt.taskCount} marked</span>
  }
  return <span className="admin-badge missing">Awaiting marking</span>
}

function MarkingForm({ submission, prompt, onCancel, onSaved, onOpenTask, onUnauthorized, request }: {
  submission: WritingSubmissionDetails
  prompt: string
  onCancel: () => void
  onSaved: (saved: WritingSubmissionDetails) => void
  onOpenTask: (taskId: string) => void
  onUnauthorized: () => void
  request: MarkingRequest
}) {
  const [mode, setMode] = useState<'Criteria' | 'Overall'>(submission.mode ?? 'Criteria')
  const [bands, setBands] = useState<Bands>({
    taskAchievement: submission.taskAchievement ?? emptyBands.taskAchievement,
    coherenceCohesion: submission.coherenceCohesion ?? emptyBands.coherenceCohesion,
    lexicalResource: submission.lexicalResource ?? emptyBands.lexicalResource,
    grammaticalRange: submission.grammaticalRange ?? emptyBands.grammaticalRange,
  })
  const [overall, setOverall] = useState(submission.overallBand ?? 6)
  const [feedback, setFeedback] = useState(submission.feedback ?? '')
  const [criterionNotes, setCriterionNotes] = useState<CriterionFeedback>({
    taskAchievement: submission.criterionFeedback?.taskAchievement ?? '',
    coherenceCohesion: submission.criterionFeedback?.coherenceCohesion ?? '',
    lexicalResource: submission.criterionFeedback?.lexicalResource ?? '',
    grammaticalRange: submission.criterionFeedback?.grammaticalRange ?? '',
  })
  const [annotations, setAnnotations] = useState<WritingAnnotation[]>(submission.annotations ?? [])
  const [busy, setBusy] = useState(false)
  const [errors, setErrors] = useState<string[]>([])

  const average = (bands.taskAchievement + bands.coherenceCohesion + bands.lexicalResource + bands.grammaticalRange) / 4
  const derived = Math.round(average * 2) / 2

  async function save() {
    setBusy(true)
    setErrors([])
    try {
      const response = await request(`/api/admin/marking/writing/${submission.id}`, {
        method: 'PUT',
        body: JSON.stringify(mode === 'Criteria'
          ? { mode, ...bands, feedback, criterionFeedback: criterionNotes }
          : { mode, overallBand: overall, feedback }),
      })
      const body = await response.json() as { submission?: WritingSubmissionDetails; errors?: string[] }
      if (!response.ok) { setErrors(body.errors ?? [`Could not save (${response.status}).`]); return }
      if (body.submission) onSaved(body.submission)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { onUnauthorized(); return }
      setErrors(['Cannot reach the server.'])
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <div className="admin-toolbar">
        <div>
          <p className="section-eyebrow">
            {submission.examCode ?? 'Unknown exam'}
            {submission.examName ? ` · ${submission.examName}` : ''}
          </p>
          <h1>{submission.candidateName ?? 'Walk-in sitting'}</h1>
          <p className="admin-hint">
            {submission.candidateEmail ?? 'No account was signed in for this sitting.'}
          </p>
        </div>
        <div className="admin-toolbar-actions">
          <button onClick={onCancel} disabled={busy}>Back to queue</button>
        </div>
      </div>

      <SiblingTasks tasks={submission.attemptTasks} currentId={submission.id} onOpenTask={onOpenTask} busy={busy} />

      <div className="marking-layout">
        <section className="marking-essay">
          <header>
            <h2>Writing Task {submission.taskNumber}</h2>
            <p className="admin-hint">{submission.wordCount} words · submitted {new Date(submission.submittedAtUtc).toLocaleString('en-US')}</p>
          </header>
          {prompt && <blockquote className="marking-prompt">{prompt}</blockquote>}
          <EssayAnnotator
            submissionId={submission.id}
            essayText={submission.essayText}
            annotations={annotations}
            onChange={setAnnotations}
            onUnauthorized={onUnauthorized}
            request={request}
          />
        </section>

        <aside className="marking-panel">
          <div className="admin-tabs" role="tablist" aria-label="Marking method">
            <button role="tab" aria-selected={mode === 'Criteria'} className={mode === 'Criteria' ? 'active' : ''} onClick={() => setMode('Criteria')}>Four criteria</button>
            <button role="tab" aria-selected={mode === 'Overall'} className={mode === 'Overall' ? 'active' : ''} onClick={() => setMode('Overall')}>Single band</button>
          </div>

          {mode === 'Criteria' ? (
            <>
              {criteria.map(([key, label]) => (
                <div className="admin-field marking-criterion" key={key}>
                  <label htmlFor={`band-${key}`}>{label}</label>
                  <select id={`band-${key}`} value={bands[key]} onChange={(event) => setBands((current) => ({ ...current, [key]: Number(event.target.value) }))}>
                    {bandOptions.map((band) => <option key={band} value={band}>{band.toFixed(1)}</option>)}
                  </select>
                  {describeBand(key, bands[key]) && (
                    <p className="marking-descriptor">{describeBand(key, bands[key])}</p>
                  )}
                  <label className="marking-criterion-note-label" htmlFor={`note-${key}`}>
                    Comment on {label.toLowerCase()} <span>(optional)</span>
                  </label>
                  <textarea
                    id={`note-${key}`}
                    rows={2}
                    value={criterionNotes[key] ?? ''}
                    onChange={(event) => setCriterionNotes((current) => ({ ...current, [key]: event.target.value }))}
                  />
                </div>
              ))}
              <p className="marking-derived">Overall band <strong>{derived.toFixed(1)}</strong> <span>average {average.toFixed(2)}, rounded to the nearest half band</span></p>
            </>
          ) : (
            <div className="admin-field">
              <label htmlFor="band-overall">Overall band</label>
              <select id="band-overall" value={overall} onChange={(event) => setOverall(Number(event.target.value))}>
                {bandOptions.map((band) => <option key={band} value={band}>{band.toFixed(1)}</option>)}
              </select>
            </div>
          )}

          <div className="admin-field">
            <label htmlFor="marking-feedback">Overall feedback for the candidate</label>
            <textarea id="marking-feedback" rows={7} value={feedback} onChange={(event) => setFeedback(event.target.value)} maxLength={4000} placeholder="What went well, and what to work on next." />
          </div>

          {errors.length > 0 && <ul className="admin-error-list" role="alert">{errors.map((item) => <li key={item}>{item}</li>)}</ul>}

          <div className="admin-row-actions">
            <button className="admin-primary" onClick={() => void save()} disabled={busy}>{busy ? 'Saving...' : 'Save mark'}</button>
            <button onClick={onCancel} disabled={busy}>Cancel</button>
          </div>
          <p className="admin-hint">The candidate sees a Writing band only after every task of their attempt has been marked.</p>
        </aside>
      </div>
    </>
  )
}

/**
 * The attempt's other tasks, so a marker giving Task 2 a band can see what they
 * gave Task 1. Task 2 counts double towards the Writing band, so the two are
 * meant to be judged against each other rather than in isolation.
 */
function SiblingTasks({ tasks, currentId, onOpenTask, busy }: {
  tasks: WritingQueueTask[]
  currentId: string
  onOpenTask: (taskId: string) => void
  busy: boolean
}) {
  if (tasks.length < 2) return null

  return (
    <nav className="marking-siblings" aria-label="Tasks in this attempt">
      {tasks.map((task) => {
        const current = task.id === currentId
        return (
          <button
            key={task.id}
            className={`marking-task${current ? ' current' : ''}${task.status === 'Marked' ? '' : ' pending'}`}
            onClick={() => { if (!current) onOpenTask(task.id) }}
            aria-current={current ? 'true' : undefined}
            disabled={busy || current}
          >
            <span className="marking-task-name">Task {task.taskNumber}{current ? ' — marking now' : ''}</span>
            <span className="marking-task-meta">
              {task.wordCount} words · {task.status === 'Marked'
                ? `band ${task.overallBand?.toFixed(1)}`
                : 'not marked'}
            </span>
          </button>
        )
      })}
    </nav>
  )
}
