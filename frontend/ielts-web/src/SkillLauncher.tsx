import { BookOpenText, Clock3, Headphones, LayoutList, Mic2, PenLine } from 'lucide-react'
import type { ExamSummary, Skill } from './examTypes'

/** "Full" runs Listening, Reading and Writing back to back as one sitting. */
export type LauncherMode = Skill | 'Full'

const skills: { name: LauncherMode; label: string; description: string }[] = [
  { name: 'Listening', label: 'Listening', description: 'Listen and answer questions across each part.' },
  { name: 'Reading', label: 'Reading', description: 'Read Academic passages and complete the questions.' },
  { name: 'Writing', label: 'Writing', description: 'Complete Task 1 and Task 2 in one timed workspace.' },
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
    ? fullTestOrder.filter((skill) => available.includes(skill)).length >= 2
    : available.includes(mode)
}

type Props = {
  exams: ExamSummary[]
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
}

export function SkillLauncher({
  exams, candidateName, candidateNameLocked = false, selectedSkill, busy, message,
  onCandidateNameChange, onSelectSkill, onStart, onStartFullTest,
}: Props) {
  const selected = skills.find((skill) => skill.name === selectedSkill) ?? skills[1]
  const SelectedIcon = skillIcons[selectedSkill]
  const isFull = selectedSkill === 'Full'
  const startable = exams.filter((exam) => canSit(exam, selectedSkill))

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
          <p>Computer-delivered exam practice</p>
        </div>
      </header>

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

            </button>
          )
        })}
      </nav>

      <section id="library-content" className="library-content" aria-live="polite">
        <div className="skill-summary">
          <SelectedIcon size={22} aria-hidden="true" />
          <div>
            <h2>{selected.label}{isFull ? '' : ' practice tests'}</h2>
            <p>{selected.description}</p>
          </div>
        </div>

        {startable.length === 0
          ? <div className="empty-library">{exams.length === 0
              ? 'No published practice exam is available.'
              : `No published exam has a ${isFull ? 'full' : selected.label} section yet.`}</div>
          : startable.map((exam, index) => (
              <ExamCard
                key={exam.examVersionId}
                exam={exam}
                index={index + 1}
                mode={selectedSkill}
                busy={busy}
                onStart={onStart}
                onStartFullTest={onStartFullTest}
              />
            ))}

        <p className="library-status" role="status">{message}</p>
        <p className="disclaimer">Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores are not official IELTS scores.</p>
      </section>
    </main>
  )
}

function ExamCard({ exam, index, mode, busy, onStart, onStartFullTest }: {
  exam: ExamSummary
  index: number
  mode: LauncherMode
  busy: boolean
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
      .reduce((sum, section) => sum + section.durationSeconds, 0) / 60
    return (
      <article className="exam-list-item">
        <div className="exam-number" aria-hidden="true">{String(index).padStart(2, '0')}</div>
        <div className="exam-copy">
          <p className="exam-type">IELTS Academic — full test</p>
          <h3>{exam.name}</h3>
          <div className="exam-metadata">
            <span><Clock3 size={16} aria-hidden="true" />{Math.round(totalMinutes)} minutes total</span>
            <span>{fullSections.join(' → ')}</span>
          </div>
        </div>
        <button className="start-button" disabled={busy} onClick={() => onStartFullTest(exam, fullSections)}>
          {busy ? 'Preparing...' : 'Start full test'}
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
        <div className="exam-metadata">
          <span><Clock3 size={16} aria-hidden="true" />{Math.round(section.durationSeconds / 60)} minutes</span>
          <span>{section.partCount} {section.partCount === 1 ? 'part' : 'parts'}</span>
          <span>{section.questionCount} {section.questionCount === 1 ? 'question' : 'questions'}</span>
        </div>
      </div>
      <button className="start-button" disabled={busy} onClick={() => onStart(exam, mode as Skill)}>
        {busy ? 'Preparing...' : `Start ${mode}`}
      </button>
    </article>
  )
}
