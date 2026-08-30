import { useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { resetPassword } from './candidateAuth'

/**
 * The page a reset link lands on. The token is in the URL and never shown; the
 * only thing asked for is the new password.
 */
export function ResetPasswordPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('token') ?? ''
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [done, setDone] = useState(false)

  async function submit() {
    setBusy(true)
    setError('')
    const result = await resetPassword(token, password)
    setBusy(false)
    if (!result.ok) { setError(result.error); return }
    setDone(true)
  }

  if (!token) {
    return (
      <main className="result-page">
        <section className="result-view">
          <h2>That link is incomplete</h2>
          <p>Open the link from the email exactly as it was sent.</p>
          <div className="result-actions">
            <button className="admin-primary" onClick={() => navigate('/')}>Back to practice library</button>
          </div>
        </section>
      </main>
    )
  }

  if (done) {
    return (
      <main className="result-page">
        <section className="result-view">
          <h2>Your password has been changed</h2>
          {/* Worth saying plainly: the reset ends every session, which is the
              point of it if somebody else knew the old password. */}
          <p>Any device that was signed in has been signed out. Sign in again with the new password.</p>
          <div className="result-actions">
            <button className="admin-primary" onClick={() => navigate('/')}>Go to the practice library</button>
          </div>
        </section>
      </main>
    )
  }

  return (
    <main className="result-page">
      <form
        className="candidate-account candidate-account-form"
        onSubmit={(event) => { event.preventDefault(); void submit() }}
        aria-label="Choose a new password"
      >
        <h2>Choose a new password</h2>
        <label htmlFor="reset-password">New password</label>
        <input
          id="reset-password" type="password" required minLength={10} maxLength={128}
          autoComplete="new-password" autoFocus
          value={password} onChange={(event) => setPassword(event.target.value)}
        />
        <p className="candidate-account-hint">At least 10 characters.</p>
        {error && <p className="admin-error" role="alert">{error}</p>}
        <div className="candidate-account-actions">
          <button type="submit" className="admin-primary" disabled={busy}>
            {busy ? 'Saving...' : 'Set new password'}
          </button>
          <button type="button" className="candidate-account-link" onClick={() => navigate('/')}>Cancel</button>
        </div>
      </form>
    </main>
  )
}
