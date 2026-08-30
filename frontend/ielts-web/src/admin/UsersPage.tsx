import { useEffect, useEffectEvent, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, type AdminUserSummary, type AdminRole } from './api'

export function UsersPage() {
  const navigate = useNavigate()
  const [users, setUsers] = useState<AdminUserSummary[]>([])
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [createEmail, setCreateEmail] = useState('')
  const [createPassword, setCreatePassword] = useState('')
  const [createRole, setCreateRole] = useState<AdminRole>('Editor')
  const [resettingFor, setResettingFor] = useState<string | null>(null)
  const [newPassword, setNewPassword] = useState('')
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => { void loadFromEffect() }, [])

  async function load() {
    setLoading(true)
    setError('')
    try {
      const response = await adminFetch('/api/admin/users')
      if (!response.ok) throw new Error(String(response.status))
      const result = await response.json() as { users: AdminUserSummary[] }
      setUsers(result.users)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Could not load the user list.')
    } finally {
      setLoading(false)
    }
  }

  async function createUser() {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const response = await adminFetch('/api/admin/users', {
        method: 'POST',
        body: JSON.stringify({ email: createEmail, password: createPassword, role: createRole }),
      })
      const result = await response.json() as { error?: string }
      if (!response.ok) { setError(result.error ?? `Create failed (${response.status}).`); return }
      setMessage(`Created account ${createEmail.trim()} (${createRole}).`)
      setCreateEmail('')
      setCreatePassword('')
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  async function resetPassword(userId: string) {
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const response = await adminFetch(`/api/admin/users/${userId}/password`, {
        method: 'PUT',
        body: JSON.stringify({ newPassword }),
      })
      const result = await response.json() as { error?: string }
      if (!response.ok) { setError(result.error ?? `Reset failed (${response.status}).`); return }
      setMessage('Password reset. This account\'s existing sessions are revoked immediately.')
      setResettingFor(null)
      setNewPassword('')
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  async function setStatus(userId: string, email: string, isActive: boolean) {
    const confirmed = window.confirm(isActive
      ? `Unlock account ${email}?`
      : `Lock account ${email}? Its issued tokens will be revoked immediately.`)
    if (!confirmed) return
    setBusy(true)
    setError('')
    setMessage('')
    try {
      const response = await adminFetch(`/api/admin/users/${userId}/status`, {
        method: 'PUT',
        body: JSON.stringify({ isActive }),
      })
      const result = await response.json() as { error?: string }
      if (!response.ok) { setError(result.error ?? `Update failed (${response.status}).`); return }
      setMessage(isActive ? `Unlocked ${email}.` : `Locked ${email}.`)
      await load()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Accounts</p><h1>Users</h1></div>
        <div className="admin-toolbar-actions">
          <button onClick={() => void load()} disabled={loading}>Refresh</button>
          <Link to="/admin" role="button">Back to exam list</Link>
        </div>
      </div>
      {error && <p className="admin-error" role="alert">{error}</p>}
      {message && <p className="admin-success" role="status">{message}</p>}

      <fieldset className="admin-group">
        <legend>Create a new user</legend>
        <div className="admin-field-row">
          <div className="admin-field"><label htmlFor="user-email">Email</label><input id="user-email" type="email" value={createEmail} onChange={(event) => setCreateEmail(event.target.value)} placeholder="editor@school.edu" /></div>
          <div className="admin-field"><label htmlFor="user-password">Initial password (10-128 characters)</label><input id="user-password" type="password" value={createPassword} onChange={(event) => setCreatePassword(event.target.value)} autoComplete="new-password" /></div>
          <div className="admin-field">
            <label htmlFor="user-role">Role</label>
            <select id="user-role" value={createRole} onChange={(event) => setCreateRole(event.target.value as AdminRole)}>
              <option value="Editor">Editor — import exams, edit answer keys</option>
              <option value="Teacher">Teacher — run classes, mark their own students</option>
              <option value="Admin">Admin — full access, publish, manage users</option>
            </select>
          </div>
        </div>
        <button className="admin-primary" onClick={() => void createUser()} disabled={busy || !createEmail.trim() || createPassword.length < 10}>{busy ? 'Creating...' : 'Create user'}</button>
      </fieldset>

      {loading ? <p>Loading...</p> : (
        <table className="admin-table">
          <thead>
            <tr><th scope="col">Email</th><th scope="col">Role</th><th scope="col">Status</th><th scope="col">Created</th><th scope="col">Last sign-in</th><th scope="col"><span className="sr-only">Actions</span></th></tr>
          </thead>
          <tbody>
            {users.map((user) => (
              <tr key={user.id}>
                <td>{user.email}</td>
                <td><span className={`admin-badge ${user.role === 'Admin' ? 'published' : 'draft'}`}>{user.role}</span></td>
                <td><span className={`admin-badge ${user.isActive ? 'active' : 'inactive'}`}>{user.isActive ? 'Active' : 'Locked'}</span></td>
                <td>{new Date(user.createdAt).toLocaleString('en-US')}</td>
                <td>{user.lastLoginAt ? new Date(user.lastLoginAt).toLocaleString('en-US') : '—'}</td>
                <td className="admin-user-actions">
                  {resettingFor === user.id ? (
                    <>
                      <input aria-label="New password" type="password" value={newPassword} onChange={(event) => setNewPassword(event.target.value)} placeholder="New password" />
                      <button onClick={() => void resetPassword(user.id)} disabled={busy || newPassword.length < 10} title="Reset password">Save</button>
                      <button onClick={() => { setResettingFor(null); setNewPassword('') }}>Cancel</button>
                    </>
                  ) : (
                    <>
                      <button onClick={() => { setResettingFor(user.id); setNewPassword('') }} disabled={busy}>Reset password</button>
                      <button onClick={() => void setStatus(user.id, user.email, !user.isActive)} disabled={busy}>{user.isActive ? 'Lock' : 'Unlock'}</button>
                    </>
                  )}
                </td>
              </tr>
            ))}
            {users.length === 0 && <tr><td colSpan={6}>No users yet.</td></tr>}
          </tbody>
        </table>
      )}
    </section>
  )
}
