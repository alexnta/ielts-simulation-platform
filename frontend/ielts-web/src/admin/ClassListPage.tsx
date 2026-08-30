import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, getAdminClaims, type ClassSummary } from './api'

export function ClassListPage() {
  const navigate = useNavigate()
  const [classes, setClasses] = useState<ClassSummary[]>([])
  const [name, setName] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const isAdmin = getAdminClaims()?.role === 'Admin'
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => {
    void loadFromEffect()
  }, [])

  async function load() {
    setLoading(true)
    setError('')
    try {
      const response = await adminFetch('/api/admin/classes')
      if (!response.ok) throw new Error(String(response.status))
      setClasses(await response.json() as ClassSummary[])
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not load the class list.')
    } finally {
      setLoading(false)
    }
  }

  async function create() {
    setBusy(true)
    setError('')
    try {
      const response = await adminFetch('/api/admin/classes', { method: 'POST', body: JSON.stringify({ name }) })
      if (!response.ok) {
        const body = await response.json().catch(() => null) as { error?: string } | null
        setError(body?.error ?? `Could not create the class (${response.status}).`)
        return
      }
      setName('')
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not create the class.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Teaching</p><h1>Classes</h1></div>
        <div className="admin-toolbar-actions">
          <button onClick={() => void load()} disabled={loading}>Refresh</button>
        </div>
      </div>
      <p className="admin-hint">
        {isAdmin
          ? 'Every class in this deployment. A teacher sees only their own.'
          : 'Your classes. Students join with the code, and you see what they sit.'}
      </p>
      {error && <p className="admin-error" role="alert">{error}</p>}

      <fieldset className="admin-group">
        <legend>Open a new class</legend>
        <div className="admin-field-row">
          <div className="admin-field">
            <label htmlFor="class-name">Class name</label>
            <input
              id="class-name"
              value={name}
              onChange={(event) => setName(event.target.value)}
              placeholder="Evening Academic Group"
              maxLength={200}
            />
          </div>
        </div>
        <button className="admin-primary" onClick={() => void create()} disabled={busy || !name.trim()}>
          {busy ? 'Creating...' : 'Create class'}
        </button>
      </fieldset>

      {loading ? <p role="status">Loading...</p> : classes.length === 0 ? (
        <p className="admin-hint">No classes yet. Create one, then read its code out to your students.</p>
      ) : (
        <table className="admin-table">
          <thead>
            <tr>
              <th scope="col">Class</th>
              <th scope="col">Join code</th>
              <th scope="col">Students</th>
              <th scope="col">Papers set</th>
              <th scope="col">Opened</th>
              <th scope="col"><span className="sr-only">Actions</span></th>
            </tr>
          </thead>
          <tbody>
            {classes.map((item) => (
              <tr key={item.classId}>
                <td>{item.name}</td>
                <td><code className="join-code">{item.joinCode}</code></td>
                <td>{item.studentCount}</td>
                <td>{item.assignmentCount}</td>
                <td>{new Date(item.createdAt).toLocaleDateString('en-US')}</td>
                <td className="admin-row-links">
                  <span className={`admin-badge ${item.archived ? 'inactive' : 'active'}`}>
                    {item.archived ? 'Archived' : 'Open'}
                  </span>
                  <Link to={`/admin/classes/${item.classId}`}>Open</Link>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}
