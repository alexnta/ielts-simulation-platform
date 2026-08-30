import { useEffect, useEffectEvent, useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, getAdminClaims, type AdminVersionDetails } from './api'

type AnswerDraft = Record<string, string>

export function VersionPage() {
  const { examId = '', versionId = '' } = useParams()
  const navigate = useNavigate()
  const role = getAdminClaims()?.role
  const [details, setDetails] = useState<AdminVersionDetails | null>(null)
  const [forbidden, setForbidden] = useState(false)
  const [notFound, setNotFound] = useState(false)
  const [drafts, setDrafts] = useState<AnswerDraft>({})
  const [message, setMessage] = useState('')
  const [publishErrors, setPublishErrors] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => { void loadFromEffect() }, [examId, versionId])

  async function load() {
    setForbidden(false)
    setNotFound(false)
    try {
      const response = await adminFetch(`/api/admin/catalog/exams/${examId}/versions/${versionId}`)
      if (response.status === 403) { setForbidden(true); return }
      if (!response.ok) { setNotFound(true); return }
      const result = await response.json() as AdminVersionDetails
      setDetails(result)
      setDrafts(Object.fromEntries(result.sections
        .flatMap((section) => section.parts)
        .flatMap((part) => part.questionGroups)
        .flatMap((group) => group.questions)
        .map((question) => [question.id, question.acceptedAnswers.join('; ')])))
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setMessage('Could not load the exam version.')
    }
  }

  const questions = useMemo(() => details?.sections.flatMap((section) => section.parts.flatMap((part) => part.questionGroups)).flatMap((group) => group.questions) ?? [], [details])

  async function saveAnswerKeys() {
    if (!details) return
    setBusy(true)
    setMessage('')
    try {
      const answers = questions.map((question) => ({
        questionId: question.id,
        acceptedAnswers: (drafts[question.id] ?? '').split(';').map((item) => item.trim()).filter(Boolean),
      }))
      const response = await adminFetch(`/api/admin/catalog/exams/${examId}/versions/${versionId}/answer-keys`, {
        method: 'PUT',
        body: JSON.stringify({ answers }),
      })
      const result = await response.json() as { outcome: string; errors?: string[] }
      if (!response.ok) {
        setMessage(`Save failed: ${result.outcome}.`)
        setPublishErrors(result.errors ?? [])
        return
      }
      setMessage('Answer keys saved as draft.')
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setMessage('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  async function publish() {
    setBusy(true)
    setPublishErrors([])
    setMessage('')
    try {
      const response = await adminFetch(`/api/admin/catalog/exams/${examId}/versions/${versionId}/publish`, { method: 'POST' })
      const result = await response.json() as { outcome: string; errors?: string[] }
      if (result.outcome === 'Published') {
        setDetails((current) => current ? { ...current, status: 'Published' } : current)
        setMessage('Published — this exam is now available to candidates.')
        return
      }
      if (result.outcome === 'Duplicate') {
        setDetails((current) => current ? { ...current, status: 'Published' } : current)
        setMessage('This exam has already been published.')
        return
      }
      setPublishErrors(result.errors ?? [`Publish failed (${response.status}).`])
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setMessage('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  if (notFound) return <section className="admin-content"><p className="admin-error" role="alert">This exam version was not found.</p><Link to="/admin" role="button">Back to exam list</Link></section>

  if (forbidden || details?.status === 'Published') return (
    <section className="admin-content">
      <div className="admin-toolbar"><div><p className="section-eyebrow">Version</p><h1>Published version</h1></div><div className="admin-toolbar-actions"><Link to="/admin" role="button">Back to exam list</Link></div></div>
      {message && <p className="admin-success" role="status">{message}</p>}
      <p className="admin-hint">This version has been published and is immutable: answer keys are no longer exposed or editable. Candidate content is served through the candidate route.</p>
    </section>
  )

  if (!details) return <section className="admin-content"><p>Loading...</p></section>

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Version {details.versionNumber} · {details.status}</p><h1>{details.code}</h1><p className="admin-hint">{details.name}</p></div>
        <div className="admin-toolbar-actions">
          <Link to="/admin" role="button">Back</Link>
          <Link to={`/admin/exams/${examId}/versions/${versionId}/edit`} role="button">Edit content</Link>
          <button onClick={() => void saveAnswerKeys()} disabled={busy}>Save answer keys</button>
          {details.status === 'Draft' && role === 'Admin' && <button className="admin-primary" onClick={() => void publish()} disabled={busy}>{busy ? 'Working...' : 'Publish'}</button>}
        </div>
      </div>
      {details.status === 'Draft' && role !== 'Admin' && <p className="admin-hint" role="note">Only Admins can publish an exam. You can import exams and edit answer keys as an Editor.</p>}
      {details.status === 'Draft' && (
        <p className="admin-hint" role="note">
          Separate alternatives with <code>;</code>. You do not need to list a leading
          &ldquo;the/a/an&rdquo;, a hyphen written as a space, a curly apostrophe, or the American
          spelling of a British one — the marker accepts those already. Everything else
          a candidate could legitimately write does have to be listed: a synonym, a
          different word order, a number written out.
        </p>
      )}
      {message && <p className="admin-success" role="status">{message}</p>}
      {publishErrors.length > 0 && (
        <div className="admin-error" role="alert">
          <p>Cannot publish:</p>
          <ul className="admin-error-list">{publishErrors.map((error) => <li key={error}>{error}</li>)}</ul>
        </div>
      )}
      {details.sections.map((section) => (
        <div key={section.id} className="admin-section">
          <h2>{section.type} · {Math.round(section.durationSeconds / 60)} min</h2>
          {section.parts.map((part) => (
            <div key={part.id} className="admin-part">
              <h3>Part {part.number}: {part.title}</h3>
              {part.questionGroups.map((group) => (
                <fieldset key={group.id} className="admin-group">
                  <legend>{group.title}</legend>
                  <p className="admin-hint">{group.instructions}</p>
                  <div className="admin-question-list">
                    {group.questions.map((question) => (
                      <div key={question.id} className={`admin-question ${question.missingAnswerKey ? 'missing' : ''}`}>
                        <label htmlFor={`key-${question.id}`}>Question {question.number} <span className="admin-type-tag">{question.type}</span>{question.missingAnswerKey && <span className="admin-badge missing">Missing answer key</span>}</label>
                        <input id={`key-${question.id}`} value={drafts[question.id] ?? ''} onChange={(event) => setDrafts((current) => ({ ...current, [question.id]: event.target.value }))} placeholder="Answer(s), separate multiple with ;" />
                      </div>
                    ))}
                  </div>
                </fieldset>
              ))}
            </div>
          ))}
        </div>
      ))}
    </section>
  )
}
