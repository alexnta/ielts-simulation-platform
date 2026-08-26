import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch, getAdminClaims, setAdminToken } from './api'

export function AccountPage() {
  const navigate = useNavigate()
  const claims = getAdminClaims()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function changePassword() {
    setError('')
    if (newPassword !== confirmPassword) { setError('The new passwords do not match.'); return }
    setBusy(true)
    try {
      const response = await adminFetch('/api/admin/auth/password', {
        method: 'PUT',
        body: JSON.stringify({ currentPassword, newPassword }),
      })
      const result = await response.json() as { error?: string }
      if (!response.ok) {
        setError(result.error ?? `Password change failed (${response.status}).`)
        if (response.status === 401) { setAdminToken(null); navigate('/admin/login', { replace: true }) }
        return
      }
      setAdminToken(null)
      navigate('/admin/login', { replace: true, state: { notice: 'Password changed. Sign in again with your new password.' } })
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="admin-content admin-account">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Account</p><h1>Your account</h1></div>
        <div className="admin-toolbar-actions"><Link to="/admin" role="button">Back to exam list</Link></div>
      </div>
      {claims && (
        <dl className="admin-account-meta">
          <div><dt>Email</dt><dd>{claims.email}</dd></div>
          <div><dt>Role</dt><dd>{claims.role === 'Admin' ? 'Admin' : 'Editor'}</dd></div>
        </dl>
      )}
      <fieldset className="admin-group">
        <legend>Change password</legend>
        <p className="admin-hint">After changing your password, all current sessions are revoked and you must sign in again.</p>
        <div className="admin-field"><label htmlFor="current-password">Current password</label><input id="current-password" type="password" value={currentPassword} onChange={(event) => setCurrentPassword(event.target.value)} autoComplete="current-password" /></div>
        <div className="admin-field"><label htmlFor="new-password">New password (10-128 characters)</label><input id="new-password" type="password" value={newPassword} onChange={(event) => setNewPassword(event.target.value)} autoComplete="new-password" /></div>
        <div className="admin-field"><label htmlFor="confirm-password">Re-enter new password</label><input id="confirm-password" type="password" value={confirmPassword} onChange={(event) => setConfirmPassword(event.target.value)} autoComplete="new-password" /></div>
        {error && <p className="admin-error" role="alert">{error}</p>}
        <button className="admin-primary" onClick={() => void changePassword()} disabled={busy || !currentPassword || newPassword.length < 10}>{busy ? 'Saving...' : 'Change password'}</button>
      </fieldset>
    </section>
  )
}
