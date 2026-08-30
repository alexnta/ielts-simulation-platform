import { useEffect, useEffectEvent, useState } from 'react'
import { LogIn, LogOut, UserPlus } from 'lucide-react'
import { authProviders, register, requestPasswordReset, signIn, signOutCandidate, type CandidateProfile } from './candidateAuth'
import { GoogleSignInButton } from './GoogleSignInButton'

type Props = {
  profile: CandidateProfile | null
  onChange: (profile: CandidateProfile | null) => void
}

/**
 * Signing in is optional and says so. An account exists to keep a history of
 * what you have sat; without one every test still works, it is simply not kept.
 */
export function CandidateAccountPanel({ profile, onChange }: Props) {
  const [open, setOpen] = useState(false)
  const [mode, setMode] = useState<'signIn' | 'register' | 'forgot'>('signIn')
  const [resetOffered, setResetOffered] = useState(false)
  const [sent, setSent] = useState(false)
  const loadProvidersFromEffect = useEffectEvent(loadProviders)

  useEffect(() => { void loadProvidersFromEffect() }, [])

  async function loadProviders() {
    setResetOffered((await authProviders()).passwordResetEnabled)
  }
  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit() {
    setBusy(true)
    setError('')

    if (mode === 'forgot') {
      const asked = await requestPasswordReset(email)
      setBusy(false)
      if (!asked.ok) { setError(asked.error); return }
      // Deliberately the same message whatever the address: the server does not
      // say whether it has an account, and neither does this.
      setSent(true)
      return
    }

    const result = mode === 'signIn'
      ? await signIn(email, password)
      : await register(email, displayName, password)
    setBusy(false)

    if (!result.ok) {
      setError(result.error)
      return
    }
    setEmail(''); setDisplayName(''); setPassword(''); setOpen(false)
    onChange(result.profile)
  }

  if (profile) {
    return (
      <div className="candidate-account" data-signed-in="true">
        <span className="candidate-account-name">Signed in as <strong>{profile.displayName}</strong></span>
        <button
          type="button"
          className="candidate-account-link"
          onClick={() => { signOutCandidate(); onChange(null) }}
        >
          <LogOut size={14} aria-hidden="true" /> Sign out
        </button>
      </div>
    )
  }

  if (!open) {
    return (
      <div className="candidate-account">
        <span className="candidate-account-name">Not signed in — your results will not be kept.</span>
        <button type="button" className="candidate-account-link" onClick={() => setOpen(true)}>
          <LogIn size={14} aria-hidden="true" /> Sign in or create an account
        </button>
      </div>
    )
  }

  return (
    <form
      className="candidate-account candidate-account-form"
      onSubmit={(event) => { event.preventDefault(); void submit() }}
      aria-label={mode === 'signIn' ? 'Sign in' : mode === 'register' ? 'Create an account' : 'Reset your password'}
    >
      <div className="candidate-account-tabs" role="tablist">
        <button
          type="button" role="tab" aria-selected={mode === 'signIn'}
          className={mode !== 'register' ? 'is-active' : ''}
          onClick={() => { setMode('signIn'); setError(''); setSent(false) }}
        >
          <LogIn size={14} aria-hidden="true" /> Sign in
        </button>
        <button
          type="button" role="tab" aria-selected={mode === 'register'}
          className={mode === 'register' ? 'is-active' : ''}
          onClick={() => { setMode('register'); setError(''); setSent(false) }}
        >
          <UserPlus size={14} aria-hidden="true" /> Create account
        </button>
      </div>

      <label htmlFor="candidate-email">Email</label>
      <input
        id="candidate-email" type="email" autoComplete="username" required
        value={email} onChange={(event) => setEmail(event.target.value)}
      />

      {mode === 'register' && (
        <>
          <label htmlFor="candidate-display-name">Your name</label>
          <input
            id="candidate-display-name" required maxLength={200}
            value={displayName} onChange={(event) => setDisplayName(event.target.value)}
          />
        </>
      )}

      {mode !== 'forgot' && (
        <>
          <label htmlFor="candidate-password">Password</label>
          <input
            id="candidate-password" type="password" required minLength={10} maxLength={128}
            autoComplete={mode === 'signIn' ? 'current-password' : 'new-password'}
            value={password} onChange={(event) => setPassword(event.target.value)}
          />
          {mode === 'register' && <p className="candidate-account-hint">At least 10 characters.</p>}
        </>
      )}

      {mode === 'signIn' && resetOffered && (
        <button
          type="button"
          className="candidate-account-link candidate-forgot"
          onClick={() => { setMode('forgot'); setError(''); setSent(false) }}
        >
          Forgot your password?
        </button>
      )}

      {mode === 'forgot' && !sent && (
        <p className="candidate-account-hint">
          We will email a link that works once and expires in an hour.
        </p>
      )}

      {sent && (
        <p className="admin-success" role="status">
          If that address has an account, a reset link is on its way. Check the inbox, and spam.
        </p>
      )}

      {error && <p className="admin-error" role="alert">{error}</p>}

      {mode !== 'forgot' && <GoogleSignInButton
        onSignedIn={(signedIn) => { setOpen(false); setError(''); onChange(signedIn) }}
        onError={setError}
      />}

      <div className="candidate-account-actions">
        <button type="submit" className="admin-primary" disabled={busy || sent}>
          {busy ? 'Please wait...'
            : mode === 'signIn' ? 'Sign in'
            : mode === 'register' ? 'Create account'
            : 'Email me a link'}
        </button>
        <button type="button" className="candidate-account-link" onClick={() => { setOpen(false); setError('') }}>
          Cancel
        </button>
      </div>
    </form>
  )
}
