import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  AdminUnauthorizedError,
  adminFetch,
  type AssignedExam,
  type ClassResults,
  type PublishedExam,
  type ResultCell,
} from './api'

/** One class: who is in it, what is set for it, and how they did. */
export function ClassPage() {
  const { classId } = useParams()
  const navigate = useNavigate()
  const [details, setDetails] = useState<ClassResults | null>(null)
  const [publishedExams, setPublishedExams] = useState<PublishedExam[]>([])
  const [chosenExam, setChosenExam] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => {
    void loadFromEffect()
  }, [classId])

  async function load() {
    if (!classId) return
    setLoading(true)
    setError('')
    try {
      // The register carries the roster and the assignments with it, so one
      // call is the whole screen.
      const response = await adminFetch(`/api/admin/classes/${classId}/results`)
      if (response.status === 404) { setError('That class does not exist, or is not yours.'); return }
      if (!response.ok) throw new Error(String(response.status))
      setDetails(await response.json() as ClassResults)

      // The public catalog, not the console's exam list: that one is an
      // editor's screen and a teacher has no rights to it. This returns exactly
      // what a student could be set - published versions, latest of each.
      const exams = await adminFetch('/api/catalog/exams')
      if (exams.ok) {
        setPublishedExams(await exams.json() as PublishedExam[])
      }
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not load the class.')
    } finally {
      setLoading(false)
    }
  }

  async function act(path: string, init: RequestInit, failure: string, success?: string) {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const response = await adminFetch(path, init)
      if (!response.ok) {
        const body = await response.json().catch(() => null) as { error?: string } | null
        setError(body?.error ?? `${failure} (${response.status}).`)
        return
      }
      if (success) setMessage(success)
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError(failure)
    } finally {
      setBusy(false)
    }
  }

  function assign() {
    const exam = publishedExams.find((item) => item.examVersionId === chosenExam)
    if (!exam || !classId) return
    void act(`/api/admin/classes/${classId}/assignments`, {
      method: 'POST',
      body: JSON.stringify({ examId: exam.examId, examVersionId: exam.examVersionId }),
    }, 'Could not set that paper', `${exam.code} is now set for this class.`)
  }

  function unassign(assignment: AssignedExam) {
    if (!classId) return
    void act(`/api/admin/classes/${classId}/assignments/${assignment.examVersionId}`,
      { method: 'DELETE' }, 'Could not remove that paper')
  }

  function removeStudent(candidateId: string, name: string) {
    if (!classId) return
    if (!window.confirm(`Remove ${name} from this class? Their results stay, but you stop seeing them.`)) return
    void act(`/api/admin/classes/${classId}/students/${candidateId}`,
      { method: 'DELETE' }, 'Could not remove that student')
  }

  function rotateCode() {
    if (!classId) return
    if (!window.confirm('Issue a new code? The old one stops working; students already in stay in.')) return
    void act(`/api/admin/classes/${classId}/join-code`, { method: 'POST' },
      'Could not issue a new code', 'A new code is in use.')
  }

  function setArchived(archived: boolean) {
    if (!classId) return
    void act(`/api/admin/classes/${classId}/archived`,
      { method: 'PUT', body: JSON.stringify({ archived }) },
      archived ? 'Could not archive the class' : 'Could not reopen the class')
  }

  if (loading) return <section className="admin-content"><p role="status">Loading the class...</p></section>
  if (!details) {
    return (
      <section className="admin-content">
        <p className="admin-error" role="alert">{error || 'That class could not be opened.'}</p>
        <Link to="/admin/classes" role="button">Back to classes</Link>
      </section>
    )
  }

  const { classroom, roster, assignments, cells } = details
  const cellFor = (candidateId: string, examVersionId: string): ResultCell | undefined =>
    cells.find((cell) => cell.candidateId === candidateId && cell.examVersionId === examVersionId)
  const unassigned = publishedExams.filter(
    (exam) => !assignments.some((set) => set.examVersionId === exam.examVersionId))

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div>
          <p className="section-eyebrow">Class</p>
          <h1>{classroom.name}</h1>
        </div>
        <div className="admin-toolbar-actions">
          <button onClick={() => void load()} disabled={busy}>Refresh</button>
          <Link to="/admin/classes" role="button">All classes</Link>
        </div>
      </div>

      {error && <p className="admin-error" role="alert">{error}</p>}
      {message && <p className="admin-success" role="status">{message}</p>}

      <fieldset className="admin-group">
        <legend>Joining</legend>
        <p className="admin-hint">Students sign in, open <strong>My classes</strong>, and enter this code.</p>
        <div className="class-code-row">
          <code className="join-code join-code-large">{classroom.joinCode}</code>
          <button onClick={rotateCode} disabled={busy}>Issue a new code</button>
          {classroom.archived
            ? <button onClick={() => setArchived(false)} disabled={busy}>Reopen the class</button>
            : <button className="admin-danger" onClick={() => setArchived(true)} disabled={busy}>Archive</button>}
        </div>
        {classroom.archived && (
          <p className="admin-hint">
            Archived: nobody new can join, and the results below stay exactly as they are.
          </p>
        )}
      </fieldset>

      <fieldset className="admin-group">
        <legend>Papers set for this class</legend>
        <div className="admin-field-row">
          <div className="admin-field">
            <label htmlFor="assign-exam">Add a published paper</label>
            <select id="assign-exam" value={chosenExam} onChange={(event) => setChosenExam(event.target.value)}>
              <option value="">Choose an exam...</option>
              {unassigned.map((exam) => (
                <option key={exam.examVersionId} value={exam.examVersionId}>
                  {exam.code} — {exam.name} (v{exam.versionNumber})
                </option>
              ))}
            </select>
          </div>
        </div>
        <button className="admin-primary" onClick={assign} disabled={busy || !chosenExam}>Set this paper</button>

        {assignments.length === 0 ? (
          <p className="admin-hint">Nothing set yet. Students in this class can still use the public library.</p>
        ) : (
          <table className="admin-table">
            <thead>
              <tr>
                <th scope="col">Code</th>
                <th scope="col">Paper</th>
                <th scope="col">Set on</th>
                <th scope="col"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              {assignments.map((assignment) => (
                <tr key={assignment.examVersionId}>
                  <td>{assignment.examCode ?? '—'}</td>
                  <td>{assignment.examName ?? 'Unknown paper'}</td>
                  <td>{new Date(assignment.assignedAt).toLocaleDateString('en-US')}</td>
                  <td className="admin-row-links">
                    <button onClick={() => unassign(assignment)} disabled={busy}>Remove</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </fieldset>

      <fieldset className="admin-group">
        <legend>Register</legend>
        {roster.length === 0 ? (
          <p className="admin-hint">Nobody has joined yet.</p>
        ) : (
          <table className="admin-table">
            <thead>
              <tr>
                <th scope="col">Student</th>
                {assignments.map((assignment) => (
                  <th scope="col" key={assignment.examVersionId}>{assignment.examCode ?? 'Paper'}</th>
                ))}
                <th scope="col"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              {roster.map((student) => (
                <tr key={student.candidateId}>
                  <td>
                    <strong>{student.displayName ?? 'Unnamed student'}</strong>
                    <span className="roster-email">{student.email ?? ''}</span>
                  </td>
                  {assignments.map((assignment) => (
                    <td key={assignment.examVersionId}>
                      <ResultBadge cell={cellFor(student.candidateId, assignment.examVersionId)} />
                    </td>
                  ))}
                  <td className="admin-row-links">
                    <button
                      onClick={() => removeStudent(student.candidateId, student.displayName ?? 'this student')}
                      disabled={busy}
                    >
                      Remove
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </fieldset>
    </section>
  )
}

/**
 * One cell of the register. The three states a teacher is actually looking for
 * are "not started", "sat but not marked yet" and a band, and none of them is
 * distinguished by colour alone.
 */
function ResultBadge({ cell }: { cell: ResultCell | undefined }) {
  if (!cell || cell.status === 'NotStarted') {
    return <span className="admin-badge draft">Not started</span>
  }
  if (cell.band === null) {
    return (
      <span className="admin-badge">
        {cell.status === 'Submitted' || cell.status === 'Expired' ? 'Awaiting marking' : 'In progress'}
      </span>
    )
  }
  return (
    <span className="result-cell">
      <strong>{cell.band.toFixed(1)}</strong>
      {cell.objectiveQuestionCount ? (
        <span className="result-detail">{cell.correctCount}/{cell.objectiveQuestionCount}</span>
      ) : null}
    </span>
  )
}
