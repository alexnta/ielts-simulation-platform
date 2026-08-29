import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, bandOptions, type WritingQueueItem, type WritingSubmissionDetails } from './api'

const criteria = [
  ['taskAchievement', 'Task Achievement'],
  ['coherenceCohesion', 'Coherence & Cohesion'],
  ['lexicalResource', 'Lexical Resource'],
  ['grammaticalRange', 'Grammatical Range & Accuracy'],
] as const

type CriterionKey = (typeof criteria)[number][0]
type Bands = Record<CriterionKey, number>

const emptyBands: Bands = { taskAchievement: 6, coherenceCohesion: 6, lexicalResource: 6, grammaticalRange: 6 }

export function MarkingPage() {
  const navigate = useNavigate()
  const [items, setItems] = useState<WritingQueueItem[]>([])
  const [filter, setFilter] = useState<'PendingReview' | 'Marked' | ''>('PendingReview')
  const [open, setOpen] = useState<WritingSubmissionDetails | null>(null)
  const [prompt, setPrompt] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(true)
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => { void loadFromEffect() }, [filter])

  async function load() {
    setLoading(true)
    setError('')
    try {
      const response = await adminFetch(`/api/admin/marking/writing${filter ? `?status=${filter}` : ''}`)
      if (!response.ok) throw new Error(String(response.status))
      const body = await response.json() as { items: WritingQueueItem[] }
      setItems(body.items)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not load the marking queue.')
    } finally {
      setLoading(false)
    }
  }

  async function openSubmission(item: WritingQueueItem) {
    setError('')
    setMessage('')
    setPrompt('')
    try {
      const response = await adminFetch(`/api/admin/marking/writing/${item.id}`)
      if (!response.ok) throw new Error(String(response.status))
      const details = await response.json() as WritingSubmissionDetails
      setOpen(details)
      void loadPrompt(details)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not open that submission.')
    }
  }

  /** The task prompt lives in the published catalog, which is candidate-safe and needs no token. */
  async function loadPrompt(details: WritingSubmissionDetails) {
    try {
      const response = await fetch(`/api/catalog/exams/${details.examId}/versions/${details.examVersionId}`)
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

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Writing</p><h1>Marking queue</h1></div>
        <div className="admin-toolbar-actions">
          <select value={filter} onChange={(event) => setFilter(event.target.value as typeof filter)} aria-label="Filter by status">
            <option value="PendingReview">Awaiting marking</option>
            <option value="Marked">Marked</option>
            <option value="">All</option>
          </select>
          <button onClick={() => void load()} disabled={loading}>Refresh</button>
          <Link to="/admin" role="button">Back to exam list</Link>
        </div>
      </div>

      {error && <p className="admin-error" role="alert">{error}</p>}
      {message && <p className="admin-success" role="status">{message}</p>}

      {open
        ? <MarkingForm
            submission={open}
            prompt={prompt}
            onCancel={() => setOpen(null)}
            onSaved={(saved) => { setOpen(null); setMessage(`Task ${saved.taskNumber} marked as band ${saved.overallBand?.toFixed(1)}.`); void load() }}
            onUnauthorized={() => navigate('/admin/login')}
          />
        : loading ? <p>Loading...</p> : (
          <table className="admin-table">
            <thead>
              <tr>
                <th scope="col">Submitted</th><th scope="col">Task</th><th scope="col">Words</th>
                <th scope="col">Status</th><th scope="col">Band</th><th scope="col">Marked by</th>
                <th scope="col"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id}>
                  <td>{new Date(item.submittedAtUtc).toLocaleString('en-US')}</td>
                  <td>Task {item.taskNumber}</td>
                  <td>{item.wordCount}</td>
                  <td><span className={`admin-badge ${item.status === 'Marked' ? 'published' : 'draft'}`}>{item.status === 'Marked' ? 'Marked' : 'Awaiting marking'}</span></td>
                  <td>{item.overallBand === null ? '—' : item.overallBand.toFixed(1)}</td>
                  <td>{item.markedBy ?? '—'}</td>
                  <td><button onClick={() => void openSubmission(item)}>{item.status === 'Marked' ? 'Review' : 'Mark'}</button></td>
                </tr>
              ))}
              {items.length === 0 && <tr><td colSpan={7}>Nothing to mark.</td></tr>}
            </tbody>
          </table>
        )}
    </section>
  )
}

function MarkingForm({ submission, prompt, onCancel, onSaved, onUnauthorized }: {
  submission: WritingSubmissionDetails
  prompt: string
  onCancel: () => void
  onSaved: (saved: WritingSubmissionDetails) => void
  onUnauthorized: () => void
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
  const [busy, setBusy] = useState(false)
  const [errors, setErrors] = useState<string[]>([])

  const average = (bands.taskAchievement + bands.coherenceCohesion + bands.lexicalResource + bands.grammaticalRange) / 4
  const derived = Math.round(average * 2) / 2

  async function save() {
    setBusy(true)
    setErrors([])
    try {
      const response = await adminFetch(`/api/admin/marking/writing/${submission.id}`, {
        method: 'PUT',
        body: JSON.stringify(mode === 'Criteria' ? { mode, ...bands, feedback } : { mode, overallBand: overall, feedback }),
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
    <div className="marking-layout">
      <section className="marking-essay">
        <header>
          <h2>Writing Task {submission.taskNumber}</h2>
          <p className="admin-hint">{submission.wordCount} words · submitted {new Date(submission.submittedAtUtc).toLocaleString('en-US')}</p>
        </header>
        {prompt && <blockquote className="marking-prompt">{prompt}</blockquote>}
        <article className="marking-text">
          {submission.essayText.split('\n').map((line, index) => <p key={index}>{line || ' '}</p>)}
        </article>
      </section>

      <aside className="marking-panel">
        <div className="admin-tabs" role="tablist" aria-label="Marking method">
          <button role="tab" aria-selected={mode === 'Criteria'} className={mode === 'Criteria' ? 'active' : ''} onClick={() => setMode('Criteria')}>Four criteria</button>
          <button role="tab" aria-selected={mode === 'Overall'} className={mode === 'Overall' ? 'active' : ''} onClick={() => setMode('Overall')}>Single band</button>
        </div>

        {mode === 'Criteria' ? (
          <>
            {criteria.map(([key, label]) => (
              <div className="admin-field" key={key}>
                <label htmlFor={`band-${key}`}>{label}</label>
                <select id={`band-${key}`} value={bands[key]} onChange={(event) => setBands((current) => ({ ...current, [key]: Number(event.target.value) }))}>
                  {bandOptions.map((band) => <option key={band} value={band}>{band.toFixed(1)}</option>)}
                </select>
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
          <label htmlFor="marking-feedback">Feedback for the candidate</label>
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
  )
}
