import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminUnauthorizedError, adminFetch, bandOptions, getAdminClaims, setAdminToken } from './api'

/** A JWT with the given payload. Only the payload is ever read here. */
function tokenFor(payload: Record<string, unknown>): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${encode({ alg: 'HS256' })}.${encode(payload)}.signature`
}

describe('adminFetch', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('{}', { status: 200 })))
  })

  afterEach(() => vi.unstubAllGlobals())

  it('sends JSON by default, with the bearer token', async () => {
    setAdminToken('a.b.c')
    await adminFetch('/api/admin/thing', { method: 'POST', body: '{}' })

    const [, init] = vi.mocked(fetch).mock.calls[0]
    const headers = init?.headers as Record<string, string>
    expect(headers['Content-Type']).toBe('application/json')
    expect(headers.Authorization).toBe('Bearer a.b.c')
  })

  // Declaring JSON over a multipart body makes the server read the upload as an
  // empty request, because only the browser knows the boundary.
  it('leaves the Content-Type alone for a FormData body', async () => {
    setAdminToken('a.b.c')
    const form = new FormData()
    form.append('file', new Blob(['x']), 'a.mp3')
    await adminFetch('/api/admin/media', { method: 'POST', body: form })

    const [, init] = vi.mocked(fetch).mock.calls[0]
    const headers = init?.headers as Record<string, string>
    expect(headers['Content-Type']).toBeUndefined()
    expect(headers.Authorization).toBe('Bearer a.b.c')
  })

  it('omits the Authorization header when nobody is signed in', async () => {
    await adminFetch('/api/admin/thing')

    const [, init] = vi.mocked(fetch).mock.calls[0]
    const headers = (init?.headers ?? {}) as Record<string, string>
    expect(headers.Authorization).toBeUndefined()
  })

  // A 401 means the token is no longer good for anything, so it is dropped
  // rather than left to fail every later call.
  it('clears the token and throws on a 401', async () => {
    setAdminToken('a.b.c')
    vi.mocked(fetch).mockResolvedValue(new Response('', { status: 401 }))

    await expect(adminFetch('/api/admin/thing')).rejects.toBeInstanceOf(AdminUnauthorizedError)
    expect(localStorage.getItem('ielts-admin-token')).toBeNull()
  })
})

describe('getAdminClaims', () => {
  beforeEach(() => localStorage.clear())

  it('reads the role and email out of the token', () => {
    setAdminToken(tokenFor({ sub: 'u1', email: 'staff@ielts.test', role: 'Editor', tokenVersion: 3 }))

    expect(getAdminClaims()).toEqual({
      sub: 'u1', email: 'staff@ielts.test', role: 'Editor', tokenVersion: 3,
    })
  })

  it('refuses a token carrying a role the console does not grant', () => {
    setAdminToken(tokenFor({ sub: 'u1', email: 'x@y.z', role: 'Superuser' }))

    expect(getAdminClaims()).toBeNull()
  })

  it('returns null for a malformed token rather than throwing', () => {
    setAdminToken('not-a-jwt')

    expect(getAdminClaims()).toBeNull()
  })

  it('returns null when nobody is signed in', () => {
    expect(getAdminClaims()).toBeNull()
  })
})

describe('bandOptions', () => {
  it('offers every half band from 0 to 9 and nothing else', () => {
    expect(bandOptions[0]).toBe(0)
    expect(bandOptions.at(-1)).toBe(9)
    expect(bandOptions).toHaveLength(19)
    expect(bandOptions.every((band) => Number.isInteger(band * 2))).toBe(true)
  })
})
