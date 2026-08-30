import { Link, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { getAdminClaims, getAdminToken, setAdminToken } from './api'
import { LoginPage } from './LoginPage'
import { ExamListPage } from './ExamListPage'
import { ImportPage } from './ImportPage'
import { VersionPage } from './VersionPage'
import { UsersPage } from './UsersPage'
import { MarkingPage } from './MarkingPage'
import { AccountPage } from './AccountPage'

export function AdminApp() {
  const location = useLocation()
  const navigate = useNavigate()
  const claims = getAdminClaims()
  const isAuthenticated = Boolean(getAdminToken())

  if (!isAuthenticated && location.pathname !== '/admin/login') {
    return <Navigate to="/admin/login" replace state={{ from: location.pathname }} />
  }

  function logout() {
    setAdminToken(null)
    navigate('/admin/login', { replace: true })
  }

  return (
    <main className="admin-shell">
      <header className="admin-header">
        <div className="admin-brand"><span className="brand-mark">I</span><div><strong>IELTS Admin Panel</strong><span>Content management</span></div></div>
        <nav className="admin-nav" aria-label="Admin">
          {claims && <Link to="/admin">Exams</Link>}
          {claims && <Link to="/admin/marking">Marking</Link>}
          {claims?.role === 'Admin' && <Link to="/admin/users">Users</Link>}
          {claims && <Link to="/admin/account">{claims.email}</Link>}
          <a href="/">Candidate site</a>
          <button className="admin-logout" onClick={logout}>Sign out</button>
        </nav>
      </header>
      <Routes>
        <Route path="login" element={<LoginPage />} />
        <Route path="import" element={<ImportPage />} />
        <Route path="marking" element={<MarkingPage />} />
        <Route path="exams/:examId/versions/:versionId" element={<VersionPage />} />
        <Route path="exams/:examId/versions/:versionId/edit" element={<ImportPage />} />
        <Route path="users" element={claims?.role === 'Admin' ? <UsersPage /> : <Navigate to="/admin" replace />} />
        <Route path="account" element={<AccountPage />} />
        <Route index element={<ExamListPage />} />
      </Routes>
    </main>
  )
}
