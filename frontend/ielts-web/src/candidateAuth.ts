const api = import.meta.env.VITE_API_URL ?? ''
const TOKEN_KEY = 'ielts-candidate-token'
const PROFILE_KEY = 'ielts-candidate-profile'

export type CandidateProfile = {
  candidateId: string
  email: string
  displayName: string
  createdAt: string
  lastLoginAt: string | null
}

export type AttemptHistoryEntry = {
  attemptId: string
  examId: string
  examVersionId: string
  sectionType: string
  status: string
  createdAt: string
  startedAtUtc: string | null
  submittedAtUtc: string | null
  testSessionId: string | null
}

/**
 * Signing in is optional. Everything below returns null rather than throwing
 * when nobody is signed in, because a walk-in candidate must keep working
 * exactly as before.
 */
export function candidateToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function candidateProfile(): CandidateProfile | null {
  try {
    const raw = localStorage.getItem(PROFILE_KEY)
    return raw ? JSON.parse(raw) as CandidateProfile : null
  } catch {
    return null
  }
}

function store(token: string, profile: CandidateProfile) {
  try {
    localStorage.setItem(TOKEN_KEY, token)
    localStorage.setItem(PROFILE_KEY, JSON.stringify(profile))
  } catch {
    // A browser refusing storage is a reason to stay signed in for this tab only,
    // not a reason to fail the sign-in.
  }
}

export function signOutCandidate() {
  try {
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(PROFILE_KEY)
  } catch {
    // Nothing to clear.
  }
}

/** Adds the bearer header when signed in, and nothing at all when not. */
export function withCandidateAuth(headers: Record<string, string> = {}): Record<string, string> {
  const token = candidateToken()
  return token ? { ...headers, Authorization: `Bearer ${token}` } : headers
}

type Failure = { ok: false; error: string }
type SignedIn = { ok: true; profile: CandidateProfile }

async function readError(response: Response, fallback: string): Promise<string> {
  try {
    const body = await response.json() as { error?: string }
    return body.error ?? fallback
  } catch {
    return fallback
  }
}

export async function signIn(email: string, password: string): Promise<SignedIn | Failure> {
  try {
    const response = await fetch(`${api}/api/candidates/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    })
    if (!response.ok) {
      return { ok: false, error: await readError(response, `Sign-in failed (${response.status}).`) }
    }
    const result = await response.json() as { token: string; candidate: CandidateProfile }
    store(result.token, result.candidate)
    return { ok: true, profile: result.candidate }
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}

export type AuthProviders = {
  googleEnabled: boolean
  googleClientId: string
  passwordResetEnabled: boolean
}

/** Which sign-in methods this deployment has configured. */
export async function authProviders(): Promise<AuthProviders> {
  try {
    const response = await fetch(`${api}/api/candidates/auth/providers`)
    if (!response.ok) return offlineProviders
    return await response.json() as AuthProviders
  } catch {
    return offlineProviders
  }
}

const offlineProviders: AuthProviders = {
  googleEnabled: false, googleClientId: '', passwordResetEnabled: false,
}

/**
 * Asks for a reset link. Always reports success: the server deliberately answers
 * the same whether or not the address has an account, and repeating that here is
 * the point rather than an omission.
 */
export type Done = { ok: true } | { ok: false; error: string }

export async function requestPasswordReset(email: string): Promise<Done> {
  try {
    const response = await fetch(`${api}/api/candidates/auth/forgot-password`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email }),
    })
    return response.ok ? { ok: true } : { ok: false, error: 'Could not send the reset email.' }
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}

export async function resetPassword(token: string, newPassword: string): Promise<Done> {
  try {
    const response = await fetch(`${api}/api/candidates/auth/reset-password`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token, newPassword }),
    })
    if (!response.ok) {
      return { ok: false, error: await readError(response, 'That reset link is no longer valid.') }
    }
    return { ok: true }
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}

/**
 * Exchanges the id token Google gave the browser for one of ours. The server
 * verifies it; nothing here is trusted, and this function never sees a password.
 */
export async function signInWithGoogle(credential: string): Promise<SignedIn | Failure> {
  try {
    const response = await fetch(`${api}/api/candidates/auth/google`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ credential }),
    })
    if (!response.ok) {
      return { ok: false, error: await readError(response, `Google sign-in failed (${response.status}).`) }
    }
    const result = await response.json() as { token: string; candidate: CandidateProfile }
    store(result.token, result.candidate)
    return { ok: true, profile: result.candidate }
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}

export async function register(
  email: string, displayName: string, password: string,
): Promise<SignedIn | Failure> {
  try {
    const response = await fetch(`${api}/api/candidates/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, displayName, password }),
    })
    if (!response.ok) {
      return { ok: false, error: await readError(response, `Could not create the account (${response.status}).`) }
    }
    // Registering does not sign you in; signing in is what issues the token.
    return await signIn(email, password)
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}

export async function loadHistory(): Promise<AttemptHistoryEntry[] | null> {
  if (!candidateToken()) return null
  try {
    const response = await fetch(`${api}/api/attempts/mine`, { headers: withCandidateAuth() })
    if (response.status === 401) {
      // The token was rejected — a password change elsewhere, or an expiry.
      signOutCandidate()
      return null
    }
    if (!response.ok) return null
    const body = await response.json() as { attempts: AttemptHistoryEntry[] }
    return body.attempts
  } catch {
    return null
  }
}


export type AssignedPaper = {
  examId: string
  examVersionId: string
  examCode: string | null
  examName: string | null
  assignedAt: string
}

export type StudentClass = {
  classId: string
  name: string
  archived: boolean
  assignments: AssignedPaper[]
}

/** Null when nobody is signed in: a class is a list of people, so anonymous has none. */
export async function loadClasses(): Promise<StudentClass[] | null> {
  if (!candidateToken()) return null
  try {
    const response = await fetch(`${api}/api/classes/mine`, { headers: withCandidateAuth() })
    if (response.status === 401) {
      signOutCandidate()
      return null
    }
    if (!response.ok) return null
    return await response.json() as StudentClass[]
  } catch {
    return null
  }
}

export async function joinClass(joinCode: string): Promise<Done> {
  if (!candidateToken()) return { ok: false, error: 'Sign in to join a class.' }
  try {
    const response = await fetch(`${api}/api/classes/join`, {
      method: 'POST',
      headers: withCandidateAuth({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({ joinCode }),
    })
    if (response.ok) return { ok: true }
    const body = await response.json().catch(() => null) as { error?: string } | null
    return { ok: false, error: body?.error ?? 'That class code is not open for joining.' }
  } catch {
    return { ok: false, error: 'Cannot reach the server.' }
  }
}
