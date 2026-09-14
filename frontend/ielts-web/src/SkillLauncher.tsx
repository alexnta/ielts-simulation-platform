import { useState, type ReactNode } from 'react'
import { ArrowRight, BookOpenText, Clock3, Headphones, LayoutList, Mic2, PenLine, Search } from 'lucide-react'
import type { AttemptHistoryEntry } from './candidateAuth'
import type { ExamSummary, Skill } from './examTypes'
import './libraryEnhancements.css'

/** "Full" runs Listening, Reading and Writing back to back as one sitting. */
export type LauncherMode = Skill | 'Full'

const skills: { name: LauncherMode; label: string; description: string }[] = [
  { name: 'Listening', label: 'Listening', description: 'Listen and answer questions across each part.' },
  { name: 'Reading', label: 'Reading', description: 'Read Academic passages and complete the questions.' },
  { name: 'Writing', label: 'Writing', description: 'Practise the Writing prompts available in this paper.' },
  { name: 'Full', label: 'Full test', description: 'Sit Listening, Reading and Writing back to back, each with its own timer.' },
  { name: 'Speaking', label: 'Speaking', description: 'Rehearse the examiner\u2019s questions and the Part 2 card against the clock.' },
]

const skillIcons: Record<LauncherMode, typeof Headphones> = {
  Listening: Headphones,
  Reading: BookOpenText,
  Writing: PenLine,
  Speaking: Mic2,
  Full: LayoutList,
}

const fullTestOrder: Skill[] = ['Listening', 'Reading', 'Writing']

/**
 * Whether this tab can start this paper.
 *
 * Every exam used to be listed under every skill, greyed out with "This exam
 * has no Reading section". With one exam that was a hint; with seventeen it was
 * fifteen dead cards above the two real ones on the Listening tab, and a
 * candidate scrolling for the test they came to sit. A tab now lists what it can
 * start, and says so plainly when that is nothing.
 */
function canSit(exam: ExamSummary, mode: LauncherMode): boolean {
  const available = exam.sections.map((section) => section.type)
  return mode === 'Full'
    ? fullTestOrder.every((skill) => available.includes(skill))
    : available.includes(mode)
}

type LibraryFilter = 'all' | 'not-started' | 'in-progress' | 'completed'

const finishedStatuses = new Set(['Submitted', 'Expired'])
const openStatuses = new Set(['Created', 'InProgress'])

function normalize(value: string): string {
  return value.trim().toLocaleLowerCase()
}

function matchesSearch(exam: ExamSummary, mode: LauncherMode, search: string): boolean {
  const query = normalize(search)
  if (!query) return true
  const sections = mode === 'Full' ? fullTestOrder : [mode]
  return [exam.name, exam.code, ...sections].some((value) => normalize(value).includes(query))
}

function statusFor(exam: ExamSummary, mode: LauncherMode, history: AttemptHistoryEntry[] | undefined): LibraryFilter {
  if (!history) return 'all'
  const sectionTypes = mode === 'Full' ? fullTestOrder : [mode]
  const related = history.filter((entry) => (
    entry.examVersionId === exam.examVersionId
    && sectionTypes.includes(entry.sectionType as Skill)
  ))
  if (mode === 'Full') {
    const sessions = new Map<string, AttemptHistoryEntry[]>()
    for (const entry of related) {
      if (!entry.testSessionId) continue
      sessions.set(entry.testSessionId, [...(sessions.get(entry.testSessionId) ?? []), entry])
    }
    for (const sessionEntries of sessions.values()) {
      const finished = new Set(sessionEntries.filter((entry) => finishedStatuses.has(entry.status)).map((entry) => entry.sectionType))
      if (fullTestOrder.every((skill) => finished.has(skill))) return 'completed'
      if (sessionEntries.some((entry) => openStatuses.has(entry.status) || finishedStatuses.has(entry.status))) return 'in-progress'
    }
    return 'not-started'
  }
  if (related.some((entry) => openStatuses.has(entry.status))) return 'in-progress'
  return related.some((entry) => finishedStatuses.has(entry.status)) ? 'completed' : 'not-started'
}

function formatDuration(seconds: number): string {
  const totalSeconds = Math.max(0, Math.round(seconds))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const remainingSeconds = totalSeconds % 60
  const parts: string[] = []
  if (hours > 0) parts.push(`${hours} hr`)
  if (minutes > 0) parts.push(`${minutes} min`)
  if (parts.length === 0 || remainingSeconds > 0) parts.push(`${remainingSeconds} sec`)
  return parts.join(' ')
}

function partLabel(mode: LauncherMode, count: number): string {
  if (mode === 'Writing') return `${count} writing ${count === 1 ? 'prompt' : 'prompts'}`
  return `${count} ${count === 1 ? 'part' : 'parts'}`
}

function questionLabel(mode: LauncherMode, count: number): string {
  if (mode === 'Writing') return `${count} ${count === 1 ? 'writing response' : 'writing responses'}`
  return `${count} ${count === 1 ? 'question' : 'questions'}`
}

type Props = {
  exams: ExamSummary[]
  accountPanel?: ReactNode
  candidateName: string
  /** Signed in: the name comes from the account, so it is shown but not editable here. */
  candidateNameLocked?: boolean
  selectedSkill: LauncherMode
  busy: boolean
  message: string
  onCandidateNameChange: (value: string) => void
  onSelectSkill: (skill: LauncherMode) => void
  onStart: (exam: ExamSummary, skill: Skill) => void
  onStartFullTest: (exam: ExamSummary, sections: Skill[]) => void
  /** Present only for signed-in candidates; enables library completion filters. */
  history?: AttemptHistoryEntry[]
}

export function SkillLauncher({
  exams, accountPanel, candidateName, candidateNameLocked = false, selectedSkill, busy, message,
  onCandidateNameChange, onSelectSkill, onStart, onStartFullTest, history,
}: Props) {
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<LibraryFilter>('all')
  const selected = skills.find((skill) => skill.name === selectedSkill) ?? skills[1]
  const SelectedIcon = skillIcons[selectedSkill]
  const isFull = selectedSkill === 'Full'
  const signedInFilters = history !== undefined
  const hasFilters = Boolean(search) || (signedInFilters && statusFilter !== 'all')
  const startable = exams.filter((exam) => canSit(exam, selectedSkill))
  const visibleExams = startable.filter((exam) => {
    if (!matchesSearch(exam, selectedSkill, search)) return false
    if (!signedInFilters || statusFilter === 'all') return true
    return statusFor(exam, selectedSkill, history) === statusFilter
  })

  return (
    <main className="library-shell">
      <a className="skip-link" href="#library-content">Skip to practice library</a>
      <header className="library-header">
        <div className="library-brand">
          <span className="brand-mark" aria-hidden="true">I</span>
          <div>
            <strong>IELTS Simulation</strong>
            <span>Academic practice</span>
          </div>
        </div>
        <div className="library-header-actions">
          <nav className="library-quick-links" aria-label="Your practice">
            <a href="/" aria-current="page">Practice library</a>
            <a href="/classes">My classes</a>
            {candidateNameLocked && <a href="#my-attempts">My results</a>}
          </nav>
        </div>
      </header>

      {accountPanel && <div className="library-account-area">{accountPanel}</div>}

      <section className="library-intro">
        <div>
          <p className="section-eyebrow">Practice library</p>
          <h1>Choose a skill to practise</h1>
          <p>Work in a timed computer-delivered environment with your progress saved as you answer.</p>
        </div>
        <label>
          Candidate display name <span>(optional)</span>
          <input
            value={candidateName}
            onChange={(event) => onCandidateNameChange(event.target.value)}
            placeholder="Your name"
            readOnly={candidateNameLocked}
            aria-describedby={candidateNameLocked ? 'candidate-name-locked' : undefined}
          />
          {candidateNameLocked && (
            <span id="candidate-name-locked" className="candidate-account-hint">
              From your account. Change it in your account settings.
            </span>
          )}
        </label>
      </section>

      <nav className="skill-tabs" aria-label="IELTS skills">
        {skills.map((skill) => {
          const Icon = skillIcons[skill.name]
          return (
            <button key={skill.name} className={selectedSkill === skill.name ? 'active' : ''} onClick={() => onSelectSkill(skill.name)} aria-pressed={selectedSkill === skill.name}>
              <Icon size={19} aria-hidden="true" />
              {skill.label}
              <span className="skill-count" aria-hidden="true">{exams.filter((exam) => canSit(exam, skill.name)).length}</span>
            </button>
          )
        })}
      </nav>

      <section id="library-content" className="library-content" tabIndex={-1}>
        <div className="skill-summary">
          <SelectedIcon size={22} aria-hidden="true" />
          <div>
            <h2>{selected.label}{isFull ? '' : ' practice tests'}</h2>
            <p>{selected.description}</p>
          </div>
        </div>

        <div className="library-filters" aria-label="Filter practice papers">
          <label>
            Search papers
            <span className="library-search-field">
            <Search size={18} aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Search by paper name, code or skill"
            />
            </span>
          </label>
          {signedInFilters && (
            <label>
              Completion status
              <select value={statusFilter} onChange={(event) => setStatusFilter(event.target.value as LibraryFilter)}>
                <option value="all">All papers</option>
                <option value="not-started">Not started</option>
                <option value="in-progress">In progress</option>
                <option value="completed">Completed</option>
              </select>
            </label>
          )}
        </div>

        <div className="library-results-bar">
          <p role="status">Showing {visibleExams.length} of {startable.length} {startable.length === 1 ? 'paper' : 'papers'}</p>
          {hasFilters && <button type="button" onClick={() => { setSearch(''); setStatusFilter('all') }}>Clear filters</button>}
        </div>

        <div className="exam-grid">
        {startable.length === 0
          ? <div className="empty-library">{exams.length === 0
              ? 'No published practice exam is available.'
              : `No published exam has ${isFull ? 'all Listening, Reading and Writing sections' : `a ${selected.label} section`} yet.`}</div>
          : visibleExams.length === 0
            ? <div className="empty-library">No papers match this search or status filter.</div>
            : visibleExams.map((exam, index) => (
              <ExamCard
                key={exam.examVersionId}
                exam={exam}
                index={index + 1}
                mode={selectedSkill}
                busy={busy}
                status={statusFor(exam, selectedSkill, history)}
                onStart={onStart}
                onStartFullTest={onStartFullTest}
              />
            ))}
        </div>

        <p className="library-status" role="status">{message}</p>
        <p className="disclaimer">Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores are not official IELTS scores.</p>
      </section>
    </main>
  )
}

function ExamCard({ exam, index, mode, busy, status, onStart, onStartFullTest }: {
  exam: ExamSummary
  index: number
  mode: LauncherMode
  busy: boolean
  status: LibraryFilter
  onStart: (exam: ExamSummary, skill: Skill) => void
  onStartFullTest: (exam: ExamSummary, sections: Skill[]) => void
}) {
  // Only a paper this tab can start is rendered, so there is no unavailable
  // state left to draw: canSit decided that before the list was built.
  const available = exam.sections.map((section) => section.type)

  if (mode === 'Full') {
    const fullSections = fullTestOrder.filter((skill) => available.includes(skill))
    const totalMinutes = exam.sections
      .filter((section) => fullSections.includes(section.type as Skill))
      .reduce((sum, section) => sum + section.durationSeconds, 0)
    return (
      <article className="exam-list-item">
        <div className="exam-number" aria-hidden="true">{String(index).padStart(2, '0')}</div>
        <div className="exam-copy">
          <p className="exam-type">IELTS Academic — full test</p>
          <h3>{exam.name}</h3>
          <p className="exam-code">{exam.code}</p>
          <div className="exam-metadata">
            <span><Clock3 size={16} aria-hidden="true" />{formatDuration(totalMinutes)} total</span>
            <span>{fullSections.length} timed sections</span>
            <span>{fullSections.join(' → ')}</span>
          </div>
        </div>
        {status !== 'all' && <span className="exam-progress-label">{status === 'in-progress' ? 'In progress' : status === 'completed' ? 'Completed' : 'Not started'}</span>}
        <button className="start-button" disabled={busy} onClick={() => onStartFullTest(exam, fullSections)}>
          {busy ? 'Preparing...' : 'Start full test'}<ArrowRight size={17} aria-hidden="true" />
        </button>
      </article>
    )
  }

  const section = exam.sections.find((item) => item.type === mode)!
  return (
    <article className="exam-list-item">
      <div className="exam-number" aria-hidden="true">{String(index).padStart(2, '0')}</div>
      <div className="exam-copy">
        <p className="exam-type">IELTS Academic</p>
        <h3>{exam.name}</h3>
        <p className="exam-code">{exam.code}</p>
        <div className="exam-metadata">
          <span><Clock3 size={16} aria-hidden="true" />{formatDuration(section.durationSeconds)}</span>
          <span>{partLabel(mode, section.partCount)}</span>
          <span>{questionLabel(mode, section.questionCount)}</span>
        </div>
      </div>
      {status !== 'all' && <span className="exam-progress-label">{status === 'in-progress' ? 'In progress' : status === 'completed' ? 'Completed' : 'Not started'}</span>}
      <button className="start-button" disabled={busy} onClick={() => onStart(exam, mode as Skill)}>
        {busy ? 'Preparing...' : `Start ${mode}`}<ArrowRight size={17} aria-hidden="true" />
      </button>
    </article>
  )
}
