import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, getAdminClaims, type AdminExamSummary } from './api'

export function ExamListPage() {
  const navigate = useNavigate()
  const [exams, setExams] = useState<AdminExamSummary[]>([])
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [deletingId, setDeletingId] = useState('')
  // Which exam is being renamed, and what it is being renamed to.
  const [renaming, setRenaming] = useState<{ examId: string; code: string; name: string } | null>(null)
  const [savingRename, setSavingRename] = useState(false)
  const isAdmin = getAdminClaims()?.role === 'Admin'
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => {
    void loadFromEffect()
  }, [])

  async function load() {
    setLoading(true)
    setError('')
    try {
      const response = await adminFetch('/api/admin/catalog/exams')
      if (!response.ok) throw new Error(String(response.status))
      const result = await response.json() as { exams: AdminExamSummary[] }
      setExams(result.exams)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not load the exam list.')
    } finally {
      setLoading(false)
    }
  }

  async function deleteDraft(exam: AdminExamSummary) {
    const confirmed = window.confirm(
      `Delete draft "${exam.code}" v${exam.versionNumber} and its ${exam.questionCount} questions? This cannot be undone.`)
    if (!confirmed) return
    setDeletingId(exam.examVersionId)
    setError('')
    try {
      const response = await adminFetch(`/api/admin/catalog/exams/${exam.examId}/versions/${exam.examVersionId}`, { method: 'DELETE' })
      if (!response.ok) {
        const body = await response.json().catch(() => null) as { errors?: string[]; error?: string } | null
        setError(body?.errors?.[0] ?? body?.error ?? `Delete failed (${response.status}).`)
        return
      }
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not reach the server.')
    } finally {
      setDeletingId('')
    }
  }

  async function saveRename() {
    if (!renaming) return
    setSavingRename(true)
    setError('')
    try {
      const response = await adminFetch(`/api/admin/catalog/exams/${renaming.examId}`, {
        method: 'PUT',
        body: JSON.stringify({ code: renaming.code, name: renaming.name }),
      })
      if (!response.ok) {
        const body = await response.json().catch(() => null) as { error?: string } | null
        setError(body?.error ?? `Rename failed (${response.status}).`)
        return
      }
      setRenaming(null)
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not rename the exam.')
    } finally {
      setSavingRename(false)
    }
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Exam catalog</p><h1>Exams</h1></div>
        <div className="admin-toolbar-actions">
          <button onClick={() => void load()} disabled={loading}>Refresh</button>
          <Link className="admin-primary" to="/admin/import" role="button">Import exam</Link>
        </div>
      </div>
      {error && <p className="admin-error" role="alert">{error}</p>}
      {loading ? <p>Loading...</p> : (
        <table className="admin-table">
          <thead>
            <tr><th scope="col">Code</th><th scope="col">Name</th><th scope="col">Version</th><th scope="col">Status</th><th scope="col">Questions</th><th scope="col">Missing keys</th><th scope="col">Published</th><th scope="col"><span className="sr-only">Actions</span></th></tr>
          </thead>
          <tbody>
            {exams.map((exam) => (
              <tr key={exam.examVersionId}>
                {renaming?.examId === exam.examId ? (
                  <>
                    <td>
                      <input
                        aria-label="Exam code"
                        value={renaming.code}
                        onChange={(event) => setRenaming({ ...renaming, code: event.target.value })}
                      />
                    </td>
                    <td>
                      <input
                        aria-label="Exam name"
                        value={renaming.name}
                        onChange={(event) => setRenaming({ ...renaming, name: event.target.value })}
                      />
                    </td>
                  </>
                ) : (
                  <>
                    <td>{exam.code}</td>
                    <td>{exam.name}</td>
                  </>
                )}
                <td>v{exam.versionNumber}</td>
                <td><span className={`admin-badge ${exam.status === 'Published' ? 'published' : 'draft'}`}>{exam.status === 'Published' ? 'Published' : 'Draft'}</span></td>
                <td>{exam.questionCount}</td>
                <td>{exam.missingAnswerKeyCount > 0 ? <span className="admin-badge missing">{exam.missingAnswerKeyCount} questions</span> : '—'}</td>
                <td>{exam.publishedAt ? new Date(exam.publishedAt).toLocaleString('en-US') : '—'}</td>
                <td className="admin-row-links">
                  <Link to={`/admin/exams/${exam.examId}/versions/${exam.examVersionId}`}>{exam.status === 'Draft' ? 'Answer keys' : 'View'}</Link>
                  {exam.status === 'Draft' && (
                    <Link to={`/admin/exams/${exam.examId}/versions/${exam.examVersionId}/edit`}>Edit content</Link>
                  )}
                  {isAdmin && (renaming?.examId === exam.examId ? (
                    <>
                      <button
                        className="admin-primary"
                        onClick={() => void saveRename()}
                        disabled={savingRename || !renaming.code.trim() || !renaming.name.trim()}
                      >{savingRename ? 'Saving...' : 'Save'}</button>
                      <button onClick={() => { setRenaming(null); setError('') }}>Cancel</button>
                    </>
                  ) : (
                    // The library is ordered by code, so this is also how a
                    // paper's place in it is changed. Admin only: the code is
                    // what a re-import matches on.
                    <button onClick={() => setRenaming({ examId: exam.examId, code: exam.code, name: exam.name })}>
                      Rename
                    </button>
                  ))}
                  {isAdmin && exam.status === 'Draft' && (
                    <button
                      className="admin-danger"
                      onClick={() => void deleteDraft(exam)}
                      disabled={deletingId === exam.examVersionId}
                    >{deletingId === exam.examVersionId ? 'Deleting...' : 'Delete draft'}</button>
                  )}
                </td>
              </tr>
            ))}
            {exams.length === 0 && <tr><td colSpan={8}>No exams yet.</td></tr>}
          </tbody>
        </table>
      )}
    </section>
  )
}
