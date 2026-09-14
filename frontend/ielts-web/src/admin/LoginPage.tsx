import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { setAdminToken } from './api'

export function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const notice = (location.state as { notice?: string } | null)?.notice ?? ''
  const [busy, setBusy] = useState(false)

  async function login() {
    setBusy(true)
    setError('')
    try {
      const response = await fetch(`${import.meta.env.VITE_API_URL ?? ''}/api/admin/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password }),
      })
      if (!response.ok) {
        setError(response.status === 401 ? 'Incorrect email or password.' : `Sign-in failed (${response.status}).`)
        return
      }
      const result = await response.json() as { token: string }
      setAdminToken(result.token)
      const from = (location.state as { from?: string } | null)?.from
      navigate(from && from !== '/admin/login' ? from : '/admin', { replace: true })
    } catch {
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="admin-entry" aria-labelledby="admin-entry-title">
      <div className="admin-entry-copy">
        <span className="admin-login-mark" aria-hidden="true">I</span>
        <p className="section-eyebrow">Staff workspace</p>
        <h2 id="admin-entry-title">Prepare practice with confidence.</h2>
        <p>Import practice papers, manage classes, and review Writing submissions.</p>
        <ul className="admin-entry-points" aria-label="Staff workspace highlights">
          <li>Prepare and publish practice papers.</li>
          <li>Manage classes and student assignments.</li>
          <li>Review Writing submissions and feedback.</li>
        </ul>
      </div>
      <div className="admin-login" aria-labelledby="admin-login-title">
        <div className="admin-login-heading">
          <p className="section-eyebrow">Staff portal</p>
          <h1 id="admin-login-title">Staff sign in</h1>
          <p className="admin-hint">Use your staff account to continue to exam and teaching tools.</p>
        </div>
        <form onSubmit={(event) => { event.preventDefault(); void login() }}>
          <label htmlFor="admin-email">Email</label>
          <input id="admin-email" type="email" autoComplete="username" value={email} onChange={(event) => setEmail(event.target.value)} required />
          <label htmlFor="admin-password">Password</label>
          <div className="admin-password-field">
            <input id="admin-password" type={showPassword ? 'text' : 'password'} autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} required />
            <button
              type="button"
              className="admin-password-toggle"
              aria-controls="admin-password"
              aria-pressed={showPassword}
              onClick={() => setShowPassword((visible) => !visible)}
            >
              {showPassword ? 'Hide password' : 'Show password'}
            </button>
          </div>
          {notice && <p className="admin-success" role="status">{notice}</p>}
          {error && <p className="admin-error" role="alert">{error}</p>}
          <button type="submit" className="admin-primary" disabled={busy}>{busy ? 'Signing in...' : 'Sign in'}</button>
        </form>
      </div>
    </section>
  )
}
