import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, type AdminExamSummary } from './api'

export function ExamListPage() {
  const navigate = useNavigate()
  const [exams, setExams] = useState<AdminExamSummary[]>([])
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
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
                <td>{exam.code}</td>
                <td>{exam.name}</td>
                <td>v{exam.versionNumber}</td>
                <td><span className={`admin-badge ${exam.status === 'Published' ? 'published' : 'draft'}`}>{exam.status === 'Published' ? 'Published' : 'Draft'}</span></td>
                <td>{exam.questionCount}</td>
                <td>{exam.missingAnswerKeyCount > 0 ? <span className="admin-badge missing">{exam.missingAnswerKeyCount} questions</span> : '—'}</td>
                <td>{exam.publishedAt ? new Date(exam.publishedAt).toLocaleString('en-US') : '—'}</td>
                <td><Link to={`/admin/exams/${exam.examId}/versions/${exam.examVersionId}`}>{exam.status === 'Draft' ? 'Edit answer keys' : 'View'}</Link></td>
              </tr>
            ))}
            {exams.length === 0 && <tr><td colSpan={8}>No exams yet.</td></tr>}
          </tbody>
        </table>
      )}
    </section>
  )
}
