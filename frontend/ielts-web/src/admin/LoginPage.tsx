import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { setAdminToken } from './api'

export function LoginPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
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
    <section className="admin-login" aria-labelledby="admin-login-title">
      <p className="section-eyebrow">Administration</p>
      <h1 id="admin-login-title">Admin sign in</h1>
      <p className="admin-hint">For teachers and administrators to import exams and manage content.</p>
      <form onSubmit={(event) => { event.preventDefault(); void login() }}>
        <label htmlFor="admin-email">Email</label>
        <input id="admin-email" type="email" autoComplete="username" value={email} onChange={(event) => setEmail(event.target.value)} required />
        <label htmlFor="admin-password">Password</label>
        <input id="admin-password" type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} required />
        {notice && <p className="admin-success" role="status">{notice}</p>}
        {error && <p className="admin-error" role="alert">{error}</p>}
        <button type="submit" className="admin-primary" disabled={busy}>{busy ? 'Signing in...' : 'Sign in'}</button>
      </form>
    </section>
  )
}
