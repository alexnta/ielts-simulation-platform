import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { AccountPage } from './AccountPage'
import { setAdminToken } from './api'

function tokenFor(payload: Record<string, unknown>): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${encode({ alg: 'HS256' })}.${encode(payload)}.signature`
}

afterEach(() => cleanup())

describe('AccountPage role display', () => {
  beforeEach(() => localStorage.clear())

  it('shows the exact staff role claim instead of collapsing Teacher into Editor', () => {
    setAdminToken(tokenFor({ sub: 'teacher-1', email: 'teacher@ielts.test', role: 'Teacher' }))

    render(
      <MemoryRouter initialEntries={['/admin/account']}>
        <Routes>
          <Route path="/admin/account" element={<AccountPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByText('teacher@ielts.test')).toBeTruthy()
    expect(screen.getByText('Teacher')).toBeTruthy()
  })
})
