import { useEffect, useEffectEvent, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch } from './api'

type PublicationRequest = { examId: string; name: string; code: string; owningClassId: string }
type ReviewPaper = {
  name: string
  sections: { id: string; type: string; durationSeconds: number; parts: {
    id: string; title: string; questionGroups: {
      id: string; title: string; instructions: string; contentJson: string
      questions: { id: string; number: number; definitionJson: string }[]
    }[]
  }[] }[]
}

export function PublicationRequestsPage() {
  const navigate = useNavigate()
  const [requests, setRequests] = useState<PublicationRequest[]>([])
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [review, setReview] = useState<{ request: PublicationRequest; paper: ReviewPaper } | null>(null)
  const loadFromEffect = useEffectEvent(load)
  useEffect(() => { void loadFromEffect() }, [])

  function failed(exception: unknown, fallback: string) {
    if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
    setError(exception instanceof Error ? exception.message : fallback)
  }

  async function load() {
    setLoading(true)
    setError('')
    try {
      const response = await adminFetch('/api/admin/catalog/publication-requests')
      if (!response.ok) throw new Error('Could not load publication requests. Please retry.')
      const body = await response.json() as { requests: PublicationRequest[] }
      setRequests(body.requests)
    } catch (exception) { failed(exception, 'Could not load publication requests.') }
    finally { setLoading(false) }
  }

  async function reviewPaper(request: PublicationRequest) {
    setBusy(true)
    setError('')
    setReview(null)
    try {
      const response = await adminFetch(`/api/workspace/classes/${request.owningClassId}/papers`)
      if (!response.ok) throw new Error('Could not load the class paper.')
      const body = await response.json() as { papers: { examId: string; examVersionId: string; publishedAt: string | null }[] }
      const version = body.papers.find(paper => paper.examId === request.examId && paper.publishedAt)
      if (!version) throw new Error('The published paper is no longer available for review.')
      const content = await adminFetch(`/api/catalog/exams/${version.examId}/versions/${version.examVersionId}`)
      if (!content.ok) throw new Error('Could not load the paper content.')
      setReview({ request, paper: await content.json() as ReviewPaper })
    } catch (exception) { failed(exception, 'Could not review the paper.') }
    finally { setBusy(false) }
  }

  async function decide(request: PublicationRequest, decision: 'approve' | 'reject') {
    if (!window.confirm(decision === 'approve'
      ? `Make “${request.name}” available to everyone in the public practice library?`
      : `Keep “${request.name}” private and reject this publication request?`)) return
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const response = await adminFetch(`/api/admin/catalog/publication-requests/${request.examId}/${decision}`, { method: 'POST' })
      if (!response.ok) throw new Error('The request could not be updated. Refresh and try again.')
      setReview(null)
      setMessage(decision === 'approve' ? 'Approved. The paper is now in the public practice library.' : 'Request rejected. The paper remains private to its class.')
      await load()
    } catch (exception) { failed(exception, 'Could not update the request.') }
    finally { setBusy(false) }
  }

  return <section className="admin-content">
    <div className="admin-toolbar"><div><p className="section-eyebrow">Public library</p><h1>Publication requests</h1></div>
      <button disabled={loading || busy} onClick={() => void load()}>Refresh</button></div>
    <p className="admin-hint">Teachers publish privately to their class. Only an Admin can make a requested paper public. Review its content before approving.</p>
    {error && <p className="admin-error" role="alert">{error}</p>}
    {message && <p className="admin-success" role="status">{message}</p>}
    {loading ? <p role="status">Loading requests…</p> : requests.length === 0 ? <p>No pending publication requests.</p> :
      <ul>{requests.map(request => <li key={request.examId} className="admin-section">
        <h2>{request.name}</h2><p className="admin-hint">{request.code} · Private class paper</p>
        <div className="admin-toolbar-actions"><button disabled={busy} onClick={() => void reviewPaper(request)}>Review {request.name}</button>
          <button disabled={busy} onClick={() => void decide(request, 'reject')}>Reject request</button></div>
      </li>)}</ul>}
    {review && <section className="admin-section" aria-label="Paper review">
      <h2>Review: {review.paper.name}</h2>
      <p className="admin-hint">Read-only candidate content. Answer keys are not exposed.</p>
      {review.paper.sections.map(section => <div key={section.id}><h3>{section.type} · {Math.round(section.durationSeconds / 60)} minutes</h3>
        {section.parts.map(part => <div key={part.id}><h4>{part.title}</h4>{part.questionGroups.map(group => <div key={group.id}>
          <h5>{group.title}</h5><p>{group.instructions}</p>
          <pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{group.contentJson}</pre>
          {group.questions.map(question => <details key={question.id}><summary>Question {question.number}</summary>
            <pre style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{question.definitionJson}</pre></details>)}
        </div>)}</div>)}
      </div>)}
      <div className="admin-toolbar-actions"><button className="admin-primary" disabled={busy} onClick={() => void decide(review.request, 'approve')}>Approve for public library</button>
        <button disabled={busy} onClick={() => setReview(null)}>Close review</button></div>
    </section>}
  </section>
}
