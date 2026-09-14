import { NavLink, Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom'
import { getAdminClaims, getAdminToken, setAdminToken } from './api'
import { LoginPage } from './LoginPage'
import { ExamListPage } from './ExamListPage'
import { ImportPage } from './ImportPage'
import { VersionPage } from './VersionPage'
import { UsersPage } from './UsersPage'
import { MarkingPage } from './MarkingPage'
import { ClassListPage } from './ClassListPage'
import { ClassPage } from './ClassPage'
import { AccountPage } from './AccountPage'
import { PublicationRequestsPage } from './PublicationRequestsPage'
import './adminEntry.css'

export function AdminApp() {
  const location = useLocation()
  const navigate = useNavigate()
  const token = getAdminToken()
  const claims = getAdminClaims()
  const isAuthenticated = Boolean(token && claims)

  if (!isAuthenticated && location.pathname !== '/admin/login') {
    return <Navigate to="/admin/login" replace state={{ from: location.pathname }} />
  }

  function logout() {
    setAdminToken(null)
    navigate('/admin/login', { replace: true })
  }

  const navClassName = ({ isActive }: { isActive: boolean }) => isActive ? 'active' : undefined

  return (
    <main className="admin-shell">
      <header className="admin-header">
        <div className="admin-brand"><span className="brand-mark">I</span><div><strong>Staff workspace</strong><span>Content and teaching tools</span></div></div>
        <nav className="admin-nav" aria-label="Staff workspace">
          {/* A teacher runs classes and marks their own students' essays; they
              are not an editor, and the content screens would only refuse them. */}
          {isAuthenticated && claims && claims.role !== 'Teacher' && <NavLink className={navClassName} to="/admin" end>Exams</NavLink>}
          {isAuthenticated && (claims?.role === 'Admin' || claims?.role === 'Teacher') && <NavLink className={navClassName} to="/admin/classes">Classes</NavLink>}
          {isAuthenticated && claims && <NavLink className={navClassName} to="/admin/marking">Marking</NavLink>}
          {isAuthenticated && claims?.role === 'Admin' && <NavLink className={navClassName} to="/admin/publication-requests">Publication requests</NavLink>}
          {isAuthenticated && claims?.role === 'Admin' && <NavLink className={navClassName} to="/admin/users">Users</NavLink>}
          {isAuthenticated && claims && <NavLink className={navClassName} to="/admin/account">{claims.email}</NavLink>}
          <a href="/">Candidate site</a>
          {isAuthenticated && <button className="admin-logout" onClick={logout}>Sign out</button>}
        </nav>
      </header>
      <Routes>
        <Route path="login" element={<LoginPage />} />
        <Route path="import" element={<ImportPage />} />
        <Route path="marking" element={<MarkingPage />} />
        <Route path="classes" element={claims?.role === 'Admin' || claims?.role === 'Teacher' ? <ClassListPage /> : <Navigate to="/admin" replace />} />
        <Route path="classes/:classId" element={claims?.role === 'Admin' || claims?.role === 'Teacher' ? <ClassPage /> : <Navigate to="/admin" replace />} />
        <Route path="exams/:examId/versions/:versionId" element={<VersionPage />} />
        <Route path="exams/:examId/versions/:versionId/edit" element={<ImportPage />} />
        <Route path="users" element={claims?.role === 'Admin' ? <UsersPage /> : <Navigate to="/admin" replace />} />
        <Route path="publication-requests" element={claims?.role === 'Admin' ? <PublicationRequestsPage /> : <Navigate to="/admin" replace />} />
        <Route path="account" element={<AccountPage />} />
        <Route index element={claims?.role === 'Teacher' ? <Navigate to="/admin/classes" replace /> : <ExamListPage />} />
      </Routes>
    </main>
  )
}
