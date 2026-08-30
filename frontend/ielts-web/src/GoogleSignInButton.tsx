import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { authProviders, signInWithGoogle, type CandidateProfile } from './candidateAuth'

const GSI_SRC = 'https://accounts.google.com/gsi/client'

type GoogleCredentialResponse = { credential?: string }

type GoogleIdentityApi = {
  accounts: {
    id: {
      initialize: (config: { client_id: string; callback: (response: GoogleCredentialResponse) => void }) => void
      renderButton: (parent: HTMLElement, options: Record<string, string | number>) => void
    }
  }
}

declare global {
  interface Window { google?: GoogleIdentityApi }
}

/** Loaded once for the page, however many times the panel is opened and closed. */
let scriptPromise: Promise<void> | null = null

function loadGoogleScript(): Promise<void> {
  if (scriptPromise) return scriptPromise
  scriptPromise = new Promise<void>((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(`script[src="${GSI_SRC}"]`)
    if (existing) { resolve(); return }
    const script = document.createElement('script')
    script.src = GSI_SRC
    script.async = true
    script.defer = true
    script.onload = () => resolve()
    // A blocked script is the expected outcome when the deployment's CSP has not
    // been widened for Google, so this fails quietly back to the password form.
    script.onerror = () => reject(new Error('Google sign-in could not be loaded.'))
    document.head.appendChild(script)
  })
  return scriptPromise
}

/**
 * Renders Google's own button, which is a requirement of using Google Identity
 * Services rather than a style choice. It draws nothing at all when the
 * deployment has no client id configured, so a stack without Google set up shows
 * a password form and no broken affordance.
 */
export function GoogleSignInButton({ onSignedIn, onError }: {
  onSignedIn: (profile: CandidateProfile) => void
  onError: (message: string) => void
}) {
  const host = useRef<HTMLDivElement | null>(null)
  const [available, setAvailable] = useState(false)
  const setUpFromEffect = useEffectEvent(setUp)

  useEffect(() => { void setUpFromEffect() }, [])

  async function setUp() {
    const providers = await authProviders()
    if (!providers.googleEnabled) return

    try {
      await loadGoogleScript()
    } catch {
      return
    }

    const google = window.google
    if (!google || !host.current) return

    google.accounts.id.initialize({
      client_id: providers.googleClientId,
      callback: (response) => { void complete(response) },
    })
    google.accounts.id.renderButton(host.current, {
      type: 'standard',
      theme: 'outline',
      size: 'large',
      text: 'continue_with',
      shape: 'rectangular',
      width: 280,
    })
    setAvailable(true)
  }

  async function complete(response: GoogleCredentialResponse) {
    if (!response.credential) { onError('Google did not return a credential.'); return }
    const result = await signInWithGoogle(response.credential)
    if (!result.ok) { onError(result.error); return }
    onSignedIn(result.profile)
  }

  return (
    <div className="candidate-google" hidden={!available}>
      <div ref={host} />
      <p className="candidate-account-hint">
        Signing in with Google creates an account for that address the first time.
      </p>
    </div>
  )
}
