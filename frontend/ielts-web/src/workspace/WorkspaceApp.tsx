import { useEffect, useEffectEvent, useMemo, useRef, useState } from 'react'
import { Link, Navigate, Route, Routes, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { CheckCircle2, GraduationCap, Library, LogIn, Plus, RotateCw, Users } from 'lucide-react'
import { CandidateAccountPanel } from '../CandidateAccountPanel'
import { PortalHeader } from '../PortalHeader'
import { candidateProfile, type CandidateProfile } from '../candidateAuth'
import { getAdminClaims } from '../admin/api'
import { ImportPage } from '../admin/ImportPage'
import { MarkingPage } from '../admin/MarkingPage'
import type { ExamSummary, Skill } from '../examTypes'
import {
  hasWorkspaceToken,
  readError,
  workspaceApi,
  workspaceImportAdapter,
  workspaceMarkingRequest,
  type AssignedExam,
  type AttemptReport,
  type ClassResults,
  type InvitationCreated,
  type InvitationPreview,
  type InvitationSummary,
  type RosterEntry,
  type WorkspaceClassDetails,
  type WorkspaceClassSummary,
  type WorkspaceIdentity,
  type WorkspacePaperSummary,
  type WorkspaceRole,
} from './api'
import './workspace.css'

const teachRoles = new Set(['Owner', 'Teacher'])
const skills: Skill[] = ['Listening', 'Reading', 'Writing', 'Speaking']

type ShellContext = {
  identity: WorkspaceIdentity
  profile: CandidateProfile | null
  setProfile: (profile: CandidateProfile | null) => void
}

export function WorkspaceApp() {
  const [identity, setIdentity] = useState<WorkspaceIdentity>('candidate')
  const [profile, setProfile] = useState<CandidateProfile | null>(() => candidateProfile())
  const staff = getAdminClaims()
  return (
    <main className="library-shell workspace-shell">
      <a className="skip-link" href="#workspace-content">Skip to class workspace</a>
      <PortalHeader active="classes" showResults={identity === 'candidate' && Boolean(profile)} />
      <div className="library-account-area">
        <CandidateAccountPanel profile={profile} onChange={setProfile} />
        <div className="workspace-session">
          <label className="workspace-staff-toggle">
            <input type="checkbox" checked={identity === 'staff'} onChange={(event) => setIdentity(event.target.checked ? 'staff' : 'candidate')} />
            Use staff account
          </label>
          {identity === 'staff' && <p className="workspace-muted">{staff ? `Staff workspace: ${staff.email}` : <>Sign in at <Link to="/admin/login">/admin</Link> first, then return here.</>}</p>}
        </div>
      </div>
      <section className="library-intro" aria-labelledby="workspace-title">
        <div>
          <p className="section-eyebrow">My classes</p>
          <h1 id="workspace-title">Your learning workspace</h1>
          <p>Practise assigned papers, build lessons together, and keep class feedback in one place.</p>
        </div>
      </section>
      <div id="workspace-content" className="workspace-content" tabIndex={-1}>
        <Routes key={`${identity}:${profile?.candidateId ?? 'signed-out'}`}>
          <Route index element={<ClassList context={{ identity, profile, setProfile }} />} />
          <Route path="invite" element={<InvitePage context={{ identity, profile, setProfile }} />} />
          <Route path=":classId" element={<ClassDetailsPage identity={identity} profile={profile} />} />
          <Route path=":classId/papers/new" element={<ClassImportPage identity={identity} />} />
          <Route path=":classId/papers/:examId/versions/:versionId/edit" element={<ClassImportPage identity={identity} />} />
          <Route path=":classId/marking" element={<ClassMarkingPage identity={identity} />} />
          <Route path="*" element={<Navigate to="/classes" replace />} />
        </Routes>
      </div>
    </main>
  )
}

function ClassList({ context }: { context: ShellContext }) {
  const { identity, profile } = context
  const navigate = useNavigate()
  const [items, setItems] = useState<WorkspaceClassSummary[]>([])
  const [name, setName] = useState('')
  const [joinCode, setJoinCode] = useState('')
  const [loading, setLoading] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const seq = useRef(0)
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => { void loadFromEffect() }, [identity, profile])

  async function load() {
    const ticket = seq.current + 1
    seq.current = ticket
    if (!hasWorkspaceToken(identity)) { setItems([]); return }
    setLoading(true); setError('')
    try {
      const next = await workspaceApi.listClasses(identity)
      if (seq.current === ticket) setItems(next)
    } catch (exception) {
      if (seq.current === ticket) setError(exception instanceof Error ? exception.message : 'Classes could not be loaded.')
    } finally { if (seq.current === ticket) setLoading(false) }
  }

  async function createClass() {
    if (!name.trim()) return
    setBusy(true); setError(''); setMessage('')
    try {
      const created = await workspaceApi.createClass(name.trim(), identity)
      setName(''); setItems((current) => [created, ...current]); navigate(`/classes/${created.classId}`)
    } catch (exception) { setError(exception instanceof Error ? exception.message : 'Class could not be created.') }
    finally { setBusy(false) }
  }

  async function join() {
    if (!joinCode.trim()) return
    setBusy(true); setError(''); setMessage('')
    try {
      await workspaceApi.joinClass(joinCode.trim())
      setJoinCode(''); setMessage('Joined. Your class list has been refreshed.'); await load()
    } catch (exception) { setError(exception instanceof Error ? exception.message : 'Class could not be joined.') }
    finally { setBusy(false) }
  }

  return (
    <section className="workspace-panel" aria-labelledby="classes-heading">
      <div className="workspace-panel-heading">
        <div><h2 id="classes-heading">Your classes</h2><p>Owner and Teacher roles can edit class papers; Students can sit assigned papers.</p></div>
        <button type="button" className="workspace-secondary" onClick={() => void load()} disabled={loading}><RotateCw size={16} /> Refresh</button>
      </div>
      {!hasWorkspaceToken(identity) && <p className="workspace-alert"><LogIn size={16} /> Sign in as a candidate, or explicitly enable a staff account, to open class workspaces.</p>}
      <div className="workspace-two-col">
        <form onSubmit={(event) => { event.preventDefault(); void createClass() }} className="workspace-form-card">
          <h3>Create class</h3>
          <label htmlFor="workspace-class-name">Class name</label>
          <input id="workspace-class-name" value={name} onChange={(event) => setName(event.target.value)} maxLength={200} placeholder="IELTS Writing Friday" />
          <button type="submit" className="workspace-primary" disabled={busy || !name.trim() || !hasWorkspaceToken(identity)}><Plus size={16} /> Create class</button>
        </form>
        <form onSubmit={(event) => { event.preventDefault(); void join() }} className="workspace-form-card">
          <h3>Join with a code</h3>
          <label htmlFor="workspace-join-code">Class code</label>
          <input id="workspace-join-code" value={joinCode} onChange={(event) => setJoinCode(event.target.value)} maxLength={16} autoComplete="off" />
          <button type="submit" className="workspace-primary" disabled={busy || !joinCode.trim() || identity !== 'candidate'}><GraduationCap size={16} /> Join class</button>
          {identity !== 'candidate' && <p className="workspace-muted">Join codes are for student candidate accounts.</p>}
        </form>
      </div>
      {error && <p className="workspace-error" role="alert">{error}</p>}
      {message && <p className="workspace-success" role="status">{message}</p>}
      {loading ? <p role="status">Loading classes...</p> : items.length === 0 ? <p className="workspace-empty">No classes yet. Create one as a teacher, accept an invite, or join with a code.</p> : (
        <ul className="workspace-card-grid">
          {items.map((item) => <li key={item.classId} className="workspace-card">
            <div className="workspace-card-title"><h3><Link to={`/classes/${item.classId}`}>{item.name}</Link></h3><RoleBadge role={item.role} /></div>
            <p>{item.studentCount} students · {item.assignmentCount} papers {item.archived ? '· archived' : ''}</p>
          </li>)}
        </ul>
      )}
    </section>
  )
}

function ClassDetailsPage({ identity, profile }: { identity: WorkspaceIdentity; profile: CandidateProfile | null }) {
  const { classId = '' } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const activeTab = searchParams.get('tab') ?? 'assignments'
  const [details, setDetails] = useState<WorkspaceClassDetails | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const seq = useRef(0)
  const loadFromEffect = useEffectEvent(load)
  const canReview = Boolean(details && teachRoles.has(details.role))
  const canTeach = Boolean(canReview && details && !details.archived)

  useEffect(() => { void loadFromEffect() }, [classId, identity, profile])
  async function load() {
    const ticket = seq.current + 1
    seq.current = ticket
    setLoading(true); setError('')
    try {
      const next = await workspaceApi.classDetails(classId, identity)
      if (seq.current === ticket) setDetails(next)
    } catch (exception) { if (seq.current === ticket) setError(exception instanceof Error ? exception.message : 'Class could not be loaded.') }
    finally { if (seq.current === ticket) setLoading(false) }
  }

  if (loading) return <p role="status">Loading class...</p>
  if (error) return <p className="workspace-error" role="alert">{error}</p>
  if (!details) return <p className="workspace-empty">Class not found.</p>

  const tabs = ['assignments', ...(canTeach ? ['papers', 'members'] : []), ...(canReview ? ['results'] : ['results'])]
  return (
    <section className="workspace-panel">
      <Link className="workspace-back" to="/classes">← Back to classes</Link>
      <div className="workspace-panel-heading">
        <div><p className="workspace-eyebrow">Class workspace</p><h2>{details.name}</h2><RoleBadge role={details.role} />{details.archived && <p className="workspace-alert">This class is archived. Editing, invites, assignments, and student starts are locked; reports and marking remain available.</p>}</div>
        {canReview && <Link className="workspace-primary workspace-link-button" to={`/classes/${classId}/marking`}>Mark Writing</Link>}
      </div>
      <nav className="workspace-tabs" aria-label="Class sections">
        {tabs.map((tab) => <button key={tab} type="button" className={activeTab === tab ? 'is-active' : ''} onClick={() => setSearchParams(tab === 'assignments' ? {} : { tab })}>{tabLabel(tab)}</button>)}
      </nav>
      {activeTab === 'papers' && canTeach ? <PapersTab classId={classId} identity={identity} onChanged={load} />
        : activeTab === 'members' && canTeach ? <MembersTab classId={classId} identity={identity} details={details} onChanged={load} />
        : activeTab === 'results' ? <ResultsTab classId={classId} identity={identity} details={details} canTeach={canReview} />
        : <AssignmentsTab classId={classId} identity={identity} details={details} canTeach={canTeach} archived={details.archived} onChanged={load} />}
    </section>
  )
}

function AssignmentsTab({ classId, identity, details, canTeach, archived, onChanged }: { classId: string; identity: WorkspaceIdentity; details: WorkspaceClassDetails; canTeach: boolean; archived: boolean; onChanged: () => Promise<void> }) {
  const navigate = useNavigate()
  const [summaries, setSummaries] = useState<WorkspacePaperSummary[]>([])
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const loadSummariesFromEffect = useEffectEvent(loadSummaries)
  useEffect(() => { void loadSummariesFromEffect() }, [classId, identity, details.assignments])
  async function loadSummaries() {
    const [classPapers, publicPapers] = archived ? [[], []] : await Promise.all([workspaceApi.classPapers(classId, identity).catch(() => []), workspaceApi.publicPapers().catch(() => [])])
    setSummaries([...classPapers, ...publicPapers])
  }
  async function remove(paper: AssignedExam) {
    setBusy(paper.examVersionId); setError('')
    try { const response = await workspaceApi.unassign(classId, paper.examVersionId, identity); if (!response.ok) throw new Error(await readError(response, 'Paper could not be unassigned.')); await onChanged() }
    catch (exception) { setError(exception instanceof Error ? exception.message : 'Paper could not be unassigned.') }
    finally { setBusy('') }
  }
  async function start(paper: AssignedExam, skill: Skill) {
    setBusy(`${paper.examVersionId}:${skill}`); setError('')
    try {
      const exam = await resolveExamSummary(classId, paper, identity)
      navigate('/', { state: { classStart: { exam, skill } } })
    } catch (exception) { setError(exception instanceof Error ? exception.message : 'This paper is not available yet.') }
    finally { setBusy('') }
  }
  return (
    <div className="workspace-stack">
      {error && <p className="workspace-error" role="alert">{error}</p>}
      {details.assignments.length === 0 ? <p className="workspace-empty">No papers have been assigned yet.</p> : <ul className="workspace-list">
        {details.assignments.map((paper) => {
          const summary = summaries.find((item) => item.examVersionId === paper.examVersionId)
          const availableSkills = (summary?.sections ?? []).map((section) => section.type as Skill).filter((skill) => skills.includes(skill))
          return <li key={paper.examVersionId}>
            <div><strong>{paper.examName ?? summary?.name ?? 'Assigned IELTS paper'}</strong><span>{paper.examCode ?? summary?.code ?? paper.examId}</span></div>
            <div className="workspace-actions">
              {identity === 'candidate' && !archived ? availableSkills.length === 0 ? <span className="workspace-muted">Not available to start right now.</span> : availableSkills.map((skill) => <button key={skill} type="button" className="workspace-secondary" disabled={busy !== ''} onClick={() => void start(paper, skill)}>Start {skill}</button>) : <span className="workspace-muted">{archived ? 'Archived classes cannot start new sittings.' : 'Start papers from a student candidate account.'}</span>}
              {canTeach && <button type="button" className="workspace-danger" disabled={busy !== ''} onClick={() => void remove(paper)}>Unassign</button>}
            </div>
          </li>
        })}
      </ul>}
    </div>
  )
}

function PapersTab({ classId, identity, onChanged }: { classId: string; identity: WorkspaceIdentity; onChanged: () => Promise<void> }) {
  const [papers, setPapers] = useState<WorkspacePaperSummary[]>([])
  const [publicPapers, setPublicPapers] = useState<WorkspacePaperSummary[]>([])
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const loadFromEffect = useEffectEvent(load)
  useEffect(() => { void loadFromEffect() }, [classId, identity])
  async function load() {
    setLoading(true); setError('')
    try { const [owned, open] = await Promise.all([workspaceApi.classPapers(classId, identity), workspaceApi.publicPapers()]); setPapers(owned); setPublicPapers(open) }
    catch (exception) { setError(exception instanceof Error ? exception.message : 'Papers could not be loaded.') }
    finally { setLoading(false) }
  }
  async function run(key: string, action: () => Promise<unknown>, success: string) {
    setBusy(key); setError(''); setMessage('')
    try { await action(); setMessage(success); await load(); await onChanged() }
    catch (exception) { setError(exception instanceof Error ? exception.message : 'Action failed.') }
    finally { setBusy('') }
  }
  return (
    <div className="workspace-stack">
      <div className="workspace-panel-heading compact"><h3>Class papers</h3><Link className="workspace-primary workspace-link-button" to={`/classes/${classId}/papers/new`}><Plus size={16} /> New paper</Link></div>
      {error && <p className="workspace-error" role="alert">{error}</p>}{message && <p className="workspace-success" role="status">{message}</p>}
      {loading ? <p role="status">Loading papers...</p> : papers.length === 0 ? <p className="workspace-empty">No class papers yet. Create one or copy from the public library.</p> : <ul className="workspace-list">
        {papers.map((paper) => <li key={paper.examVersionId}>
          <PaperTitle paper={paper} />
          <div className="workspace-actions">
            {!paper.publishedAt && <Link className="workspace-secondary workspace-link-button" to={`/classes/${classId}/papers/${paper.examId}/versions/${paper.examVersionId}/edit`}>Edit draft</Link>}
            {!paper.publishedAt && <button type="button" className="workspace-secondary" disabled={Boolean(busy)} onClick={() => void run(paper.examVersionId, () => workspaceApi.publishPrivate(classId, paper.examId, paper.examVersionId, identity), 'Paper published for this class.')}>Publish to class</button>}
            {paper.publishedAt && paper.visibility !== 'Public' && paper.publicRequestState !== 'Pending' && <button type="button" className="workspace-secondary" disabled={Boolean(busy)} onClick={() => void run(`public:${paper.examVersionId}`, () => workspaceApi.requestPublic(classId, paper.examId, paper.examVersionId, identity), 'Public review requested.')}>Request public</button>}
            {paper.publishedAt && <button type="button" className="workspace-primary" disabled={Boolean(busy)} onClick={() => void run(`assign:${paper.examVersionId}`, async () => { const r = await workspaceApi.assign(classId, paper.examId, paper.examVersionId, identity); if (!r.ok) throw new Error(await readError(r, 'Could not assign paper.')) }, 'Paper assigned.')}>Assign</button>}
          </div>
        </li>)}
      </ul>}
      <section className="workspace-subpanel"><h3><Library size={18} /> Public library</h3><p className="workspace-muted">Assign a public exam directly, or make a content-only copy when you want to adapt it. Copies are class drafts; add or confirm answer keys before publishing.</p>
        <ul className="workspace-list compact-list">{publicPapers.map((paper) => <li key={paper.examVersionId}><PaperTitle paper={paper} /><div className="workspace-actions"><button type="button" className="workspace-primary" disabled={Boolean(busy)} onClick={() => void run(`assign-public:${paper.examVersionId}`, async () => { const r = await workspaceApi.assign(classId, paper.examId, paper.examVersionId, identity); if (!r.ok) throw new Error(await readError(r, 'Could not assign public paper.')) }, 'Public paper assigned.')}>Assign</button><button type="button" className="workspace-secondary" disabled={Boolean(busy)} onClick={() => void run(`copy:${paper.examVersionId}`, () => workspaceApi.copyPublic(classId, paper.examId, paper.examVersionId, identity), 'Public paper copied into this class.')}>Content-only copy (no answer keys)</button></div></li>)}</ul>
      </section>
    </div>
  )
}

function MembersTab({ classId, identity, details, onChanged }: { classId: string; identity: WorkspaceIdentity; details: WorkspaceClassDetails; onChanged: () => Promise<void> }) {
  const allowedInviteRoles = details.role === 'Owner' ? ['Teacher', 'Student'] : details.role === 'Teacher' ? ['Student'] : []
  const [inviteRole, setInviteRole] = useState<WorkspaceRole>(allowedInviteRoles[0] ?? 'Student')
  const [created, setCreated] = useState<InvitationCreated | null>(null)
  const [invites, setInvites] = useState<InvitationSummary[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const loadInvitesFromEffect = useEffectEvent(loadInvites)
  useEffect(() => { void loadInvitesFromEffect() }, [classId, identity])
  async function loadInvites() { try { setInvites(await workspaceApi.invitations(classId, identity)) } catch { setInvites([]) } }
  async function invite() { setBusy(true); setError(''); setCreated(null); try { setCreated(await workspaceApi.invite(classId, inviteRole, identity)); await loadInvites() } catch (e) { setError(e instanceof Error ? e.message : 'Invitation could not be created.') } finally { setBusy(false) } }
  async function revoke(item: InvitationSummary) { setBusy(true); setError(''); try { const r = await workspaceApi.revokeInvitation(classId, item.invitationId, identity); if (!r.ok) throw new Error(await readError(r, 'Invitation could not be revoked.')); if (created?.invitationId === item.invitationId) setCreated(null); await loadInvites() } catch (e) { setError(e instanceof Error ? e.message : 'Invitation could not be revoked.') } finally { setBusy(false) } }
  async function copyInvite() { if (!created) return; const link = `${window.location.origin}/classes/invite#token=${created.token}`; try { await navigator.clipboard?.writeText(link) } catch { /* clipboard may be unavailable in tests or locked browsers */ } }
  async function remove(member: RosterEntry) { setBusy(true); setError(''); try { const r = await workspaceApi.removeMember(classId, member, identity); if (!r.ok) throw new Error(await readError(r, 'Member could not be removed.')); await onChanged() } catch (e) { setError(e instanceof Error ? e.message : 'Member could not be removed.') } finally { setBusy(false) } }
  async function change(member: RosterEntry, role: WorkspaceRole) { setBusy(true); setError(''); try { const r = await workspaceApi.changeRole(classId, member, role, identity); if (!r.ok) throw new Error(await readError(r, 'Role could not be changed.')); await onChanged() } catch (e) { setError(e instanceof Error ? e.message : 'Role could not be changed.') } finally { setBusy(false) } }
  return <div className="workspace-stack">
    {error && <p className="workspace-error" role="alert">{error}</p>}
    {allowedInviteRoles.length > 0 && <div className="workspace-subpanel"><h3>Invite members</h3><div className="workspace-inline-form"><label htmlFor="invite-role">Role</label><select id="invite-role" value={inviteRole} onChange={(e) => setInviteRole(e.target.value)}>{allowedInviteRoles.map((role) => <option key={role} value={role}>{role}</option>)}</select><button type="button" className="workspace-primary" disabled={busy} onClick={() => void invite()}><Plus size={16} /> Create invite</button></div>{created && <p className="workspace-success" role="status">Invite link: <code>{`${window.location.origin}/classes/invite#token=${created.token}`}</code> <button type="button" className="workspace-secondary inline" onClick={() => void copyInvite()}>Copy invite</button></p>}</div>}
    <h3><Users size={18} /> Members</h3><ul className="workspace-list">{details.members.map((member) => <li key={`${member.actorKind}:${member.actorId}`}><div><strong>{member.displayName ?? member.email ?? member.actorId}</strong><span>{member.email ?? member.actorKind}</span></div><div className="workspace-actions"><RoleBadge role={member.role} />{details.role === 'Owner' && member.role !== 'Owner' && <select aria-label={`Change role for ${member.displayName ?? member.email ?? member.actorId}`} value={member.role} disabled={busy} onChange={(e) => void change(member, e.target.value)}><option value="Teacher">Teacher</option><option value="Student">Student</option></select>}{member.role !== 'Owner' && (details.role === 'Owner' || member.role === 'Student') && <button type="button" className="workspace-danger" disabled={busy} onClick={() => void remove(member)}>Remove</button>}</div></li>)}</ul>
    <h3>Open invites</h3>{invites.length === 0 ? <p className="workspace-empty">No open invites.</p> : <ul className="workspace-list compact-list">{invites.map((item) => <li key={item.invitationId}><div><strong>{item.role}</strong><span>Expires {formatDate(item.expiresAt)} {item.revokedAt ? '· revoked' : item.acceptedAt ? '· accepted' : ''}</span></div>{!item.revokedAt && !item.acceptedAt && <button type="button" className="workspace-danger" disabled={busy} onClick={() => void revoke(item)}>Revoke</button>}</li>)}</ul>}
  </div>
}

function ResultsTab({ classId, identity, details, canTeach }: { classId: string; identity: WorkspaceIdentity; details: WorkspaceClassDetails; canTeach: boolean }) {
  const [results, setResults] = useState<ClassResults | null>(null)
  const [report, setReport] = useState<AttemptReport | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(canTeach)
  const [selectedAttempt, setSelectedAttempt] = useState('')
  const loadFromEffect = useEffectEvent(load)
  useEffect(() => { void loadFromEffect() }, [classId, identity, canTeach])
  async function load() { if (!canTeach) return; setLoading(true); setError(''); try { setResults(await workspaceApi.results(classId, identity)) } catch (e) { setError(e instanceof Error ? e.message : 'Results could not be loaded.') } finally { setLoading(false) } }
  async function openReport(attemptId: string) {
    setSelectedAttempt(attemptId); setReport(null); setError('')
    try { setReport(await workspaceApi.report(attemptId, identity)) }
    catch (e) { setError(e instanceof Error ? e.message : 'Report could not be loaded.') }
  }
  if (!canTeach) return <p className="workspace-empty">Students can open completed results from their attempt history after sitting an assigned paper. <Link to="/">Open practice library and history</Link>. The class roster is teacher-only.</p>
  if (loading) return <p role="status">Loading results...</p>
  if (error && !report) return <p className="workspace-error" role="alert">{error}</p>
  const view = results ?? { roster: details.members, assignments: details.assignments, cells: [] }
  return <div className="workspace-stack">
    {error && <p className="workspace-error" role="alert">{error}</p>}
    <div className="workspace-results" role="table" aria-label="Class results"><div className="workspace-results-row header" role="row"><span role="columnheader">Student</span>{view.assignments.map((paper) => <span role="columnheader" key={paper.examVersionId}>{paper.examName ?? paper.examCode ?? 'Paper'}</span>)}</div>{view.roster.filter((m) => m.role === 'Student').map((student) => <div className="workspace-results-row" role="row" key={student.candidateId ?? student.actorId}><span role="cell">{student.displayName ?? student.email ?? 'Student'}</span>{view.assignments.map((paper) => { const cell = view.cells.find((item) => item.candidateId === student.candidateId && item.examVersionId === paper.examVersionId); return <span role="cell" key={paper.examVersionId}>{cell?.attemptId ? <button type="button" className="workspace-report-link" onClick={() => void openReport(cell.attemptId!)}>{cell.band ?? cell.status}</button> : '—'}</span> })}</div>)}</div>
    {selectedAttempt && !report && <p role="status">Loading report...</p>}
    {report && <WorkspaceReport report={report} />}
  </div>
}

function WorkspaceReport({ report }: { report: AttemptReport }) {
  const band = report.band ?? report.writing?.overallBand ?? null
  return <aside className="workspace-report" aria-label="Selected attempt report">
    <h3>{report.sectionType} report</h3>
    <div className="workspace-report-band"><strong>{band === null ? 'Pending' : Number(band).toFixed(1)}</strong><span>band</span></div>
    <p>{report.correctCount} correct · {report.answeredCount} answered · {report.objectiveQuestionCount} objective questions.</p>
    {report.isBandProvisional && <p className="workspace-muted">Band conversion version {report.bandConversionVersion} is provisional practice feedback.</p>}
    {report.writing?.tasks?.length ? <ul className="workspace-list compact-list">{report.writing.tasks.map((task) => <li key={task.taskNumber}><div><strong>Writing Task {task.taskNumber}: {Number(task.overallBand).toFixed(1)}</strong><span>{task.wordCount} words</span>{task.feedback && <p>{task.feedback}</p>}</div></li>)}</ul> : null}
  </aside>
}

function InvitePage({ context }: { context: ShellContext }) {
  const { identity, profile } = context
  const navigate = useNavigate()
  const token = useMemo(() => new URLSearchParams(window.location.hash.replace(/^#/, '')).get('token') ?? '', [])
  const [preview, setPreview] = useState<InvitationPreview | null>(null)
  const [accepted, setAccepted] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const previewFromEffect = useEffectEvent(previewInvite)
  useEffect(() => { void previewFromEffect() }, [token, identity, profile])
  async function previewInvite() { if (!token || !hasWorkspaceToken(identity)) return; setBusy(true); setError(''); try { setPreview(await workspaceApi.previewInvite(token, identity)) } catch (e) { setError(e instanceof Error ? e.message : 'Invite could not be previewed.') } finally { setBusy(false) } }
  async function accept() { setBusy(true); setError(''); try { await workspaceApi.acceptInvite(token, identity); setAccepted(true) } catch (e) { setError(e instanceof Error ? e.message : 'Invite could not be accepted.') } finally { setBusy(false) } }
  return <section className="workspace-panel"><h2>Class invitation</h2>{!token && <p className="workspace-error" role="alert">This invitation link is missing its token.</p>}{!hasWorkspaceToken(identity) && <p className="workspace-alert">Sign in first. This page keeps the invitation token in the URL fragment and will preview it after sign-in.</p>}{busy && <p role="status">Checking invitation...</p>}{error && <p className="workspace-error" role="alert">{error}</p>}{preview && <div className="workspace-form-card"><h3>{preview.className}</h3><p>You were invited as <RoleBadge role={preview.role} />. Expires {formatDate(preview.expiresAt)}.</p><button type="button" className="workspace-primary" disabled={busy || accepted} onClick={() => void accept()}><CheckCircle2 size={16} /> {accepted ? 'Accepted' : 'Accept invitation'}</button>{accepted && <button type="button" className="workspace-secondary" onClick={() => navigate(`/classes/${preview.classId}`)}>Open class</button>}</div>}</section>
}

function ClassImportPage({ identity }: { identity: WorkspaceIdentity }) {
  const { classId = '' } = useParams()
  return <ImportPage adapter={workspaceImportAdapter(classId, identity)} returnPath={`/classes/${classId}?tab=papers`} loginPath="/classes" mediaUploadsEnabled={false} />
}

function ClassMarkingPage({ identity }: { identity: WorkspaceIdentity }) {
  const { classId = '' } = useParams()
  return <MarkingPage request={workspaceMarkingRequest(classId, identity)} backPath={`/classes/${classId}`} loginPath="/classes" classLabel="Class Writing queue" />
}

function PaperTitle({ paper }: { paper: WorkspacePaperSummary }) {
  const status = paper.publishedAt ? 'Published' : 'Draft'
  return <div><strong>{paper.name}</strong><span>{paper.code} · v{paper.versionNumber} · {status} · {paper.visibility ?? 'Public'} {paper.publicRequestState && `· public: ${paper.publicRequestState}`}</span></div>
}
function RoleBadge({ role }: { role: WorkspaceRole }) { return <span className="workspace-role">{role}</span> }
function tabLabel(tab: string) { return tab === 'assignments' ? 'Assignments' : tab === 'papers' ? 'Papers' : tab === 'members' ? 'Members' : 'Results' }
function formatDate(value: string) { return new Date(value).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) }

async function resolveExamSummary(classId: string, paper: AssignedExam, identity: WorkspaceIdentity): Promise<ExamSummary> {
  const [classPapers, publicPapers] = await Promise.all([
    workspaceApi.classPapers(classId, identity).catch(() => []),
    workspaceApi.publicPapers().catch(() => []),
  ])
  const found = [...classPapers, ...publicPapers].find((item) => item.examVersionId === paper.examVersionId)
  if (found?.sections?.length) return toExamSummary(found)
  const detail = await workspaceApi.versionDetails(paper.examId, paper.examVersionId, identity)
  return toExamSummary(detail)
}

type DetailSection = { type: string; durationSeconds: number; partCount?: number; questionCount?: number; parts?: { questionGroups?: { questions?: unknown[] }[] }[] }

function toExamSummary(item: WorkspacePaperSummary): ExamSummary {
  return {
    examId: item.examId,
    code: item.code ?? '',
    name: item.name ?? 'Assigned paper',
    examVersionId: item.examVersionId,
    versionNumber: item.versionNumber ?? 1,
    sections: ((item.sections ?? []) as DetailSection[]).map((section) => ({
      type: section.type,
      durationSeconds: section.durationSeconds,
      partCount: section.partCount ?? section.parts?.length ?? 0,
      questionCount: section.questionCount ?? section.parts?.reduce((sum, part) => sum + (part.questionGroups?.reduce((inner, group) => inner + (group.questions?.length ?? 0), 0) ?? 0), 0) ?? 0,
    })),
  }
}
