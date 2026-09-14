import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AdminApp } from './AdminApp'
import { LoginPage } from './LoginPage'

function renderLogin(initialEntries: Parameters<typeof MemoryRouter>[0]['initialEntries'] = ['/admin/login']) {
  render(
    <MemoryRouter initialEntries={initialEntries}>
      <Routes>
        <Route path="/admin/login" element={<LoginPage />} />
        <Route path="/admin" element={<div>Admin home route</div>} />
        <Route path="/admin/marking" element={<div>Marking route</div>} />
      </Routes>
    </MemoryRouter>,
  )
}

function successfulLogin(token = 'header.payload.signature') {
  return new Response(JSON.stringify({ token }), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('LoginPage', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it('toggles password visibility without changing the exact password value', async () => {
    renderLogin()
    const password = screen.getByLabelText('Password') as HTMLInputElement

    await userEvent.type(password, '  Exact passphrase  ')
    expect(password.type).toBe('password')
    expect(password.value).toBe('  Exact passphrase  ')

    await userEvent.click(screen.getByRole('button', { name: 'Show password' }))
    expect(password.type).toBe('text')
    expect(password.value).toBe('  Exact passphrase  ')

    await userEvent.click(screen.getByRole('button', { name: 'Hide password' }))
    expect(password.type).toBe('password')
    expect(password.value).toBe('  Exact passphrase  ')
  })

  it('posts the unchanged login body, shows an auth error, and retries successfully', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(new Response('', { status: 401 }))
      .mockResolvedValueOnce(successfulLogin('retry-token'))
    vi.stubGlobal('fetch', fetchMock)

    renderLogin()
    await userEvent.type(screen.getByLabelText('Email'), 'teacher@example.test')
    await userEvent.type(screen.getByLabelText('Password'), '  exact password  ')

    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect((await screen.findByRole('alert')).textContent).toBe('Incorrect email or password.')
    expect((screen.getByRole('button', { name: 'Sign in' }) as HTMLButtonElement).disabled).toBe(false)

    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByText('Admin home route')).toBeTruthy()

    expect(fetchMock).toHaveBeenCalledTimes(2)
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/admin/auth/login')
    expect(init).toMatchObject({ method: 'POST', headers: { 'Content-Type': 'application/json' } })
    expect(JSON.parse(String((init as RequestInit).body))).toEqual({
      email: 'teacher@example.test',
      password: '  exact password  ',
    })
    expect(JSON.parse(String((fetchMock.mock.calls[1][1] as RequestInit).body)).password).toBe('  exact password  ')
  })

  it('stores the returned token and redirects back to the requested admin page', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(successfulLogin('staff-token')))

    renderLogin([{ pathname: '/admin/login', state: { from: '/admin/marking' } }])
    await userEvent.type(screen.getByLabelText('Email'), 'marker@example.test')
    await userEvent.type(screen.getByLabelText('Password'), 'secret')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText('Marking route')).toBeTruthy()
    expect(localStorage.getItem('ielts-admin-token')).toBe('staff-token')
  })

  it('uses neutral staff workspace copy and hides Classes navigation from Editors', () => {
    localStorage.setItem('ielts-admin-token', tokenFor({ sub: 'editor-1', email: 'editor@ielts.test', role: 'Editor' }))

    render(
      <MemoryRouter initialEntries={['/admin/account']}>
        <Routes>
          <Route path="/admin/*" element={<AdminApp />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByText('Staff workspace')).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Classes' })).toBeNull()
  })

  it('keeps the legacy Classes link for Teacher staff accounts', () => {
    localStorage.setItem('ielts-admin-token', tokenFor({ sub: 'teacher-1', email: 'teacher@ielts.test', role: 'Teacher' }))

    render(
      <MemoryRouter initialEntries={['/admin/account']}>
        <Routes>
          <Route path="/admin/*" element={<AdminApp />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'Classes' })).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Exams' })).toBeNull()
  })

})

function tokenFor(payload: Record<string, unknown>): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${encode({ alg: 'HS256' })}.${encode(payload)}.signature`
}

describe('AdminApp signed-out entry', () => {
  beforeEach(() => localStorage.clear())

  it('does not render Sign out while showing the unauthenticated login route', () => {
    render(
      <MemoryRouter initialEntries={['/admin/login']}>
        <Routes>
          <Route path="/admin/*" element={<AdminApp />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByRole('heading', { name: 'Staff sign in' })).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Sign out' })).toBeNull()
    expect(screen.getByRole('link', { name: 'Candidate site' }).getAttribute('href')).toBe('/')
  })
})
