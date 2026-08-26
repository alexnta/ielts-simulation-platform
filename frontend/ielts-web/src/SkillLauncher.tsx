import { BookOpenText, Clock3, Headphones, Mic2, PenLine } from 'lucide-react'
import type { ExamSummary, Skill } from './examTypes'

const skills: { name: Skill; label: string; description: string }[] = [
  { name: 'Listening', label: 'Listening', description: 'Listen and answer questions across each part.' },
  { name: 'Reading', label: 'Reading', description: 'Read Academic passages and complete the questions.' },
  { name: 'Writing', label: 'Writing', description: 'Complete Task 1 and Task 2 in one timed workspace.' },
  { name: 'Speaking', label: 'Speaking', description: 'Speaking practice will be added after the current MVP.' },
]

const skillIcons = {
  Listening: Headphones,
  Reading: BookOpenText,
  Writing: PenLine,
  Speaking: Mic2,
}

type Props = {
  exams: ExamSummary[]
  candidateName: string
  selectedSkill: Skill
  busy: boolean
  message: string
  onCandidateNameChange: (value: string) => void
  onSelectSkill: (skill: Skill) => void
  onStart: (exam: ExamSummary, skill: Skill) => void
}

export function SkillLauncher({ exams, candidateName, selectedSkill, busy, message, onCandidateNameChange, onSelectSkill, onStart }: Props) {
  const activeExam = exams[0]
  const section = activeExam?.sections.find((item) => item.type === selectedSkill)
  const available = (selectedSkill === 'Reading' || selectedSkill === 'Writing' || selectedSkill === 'Listening') && Boolean(section)
  const selected = skills.find((skill) => skill.name === selectedSkill) ?? skills[1]
  const SelectedIcon = skillIcons[selectedSkill]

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
          <a className="library-admin-link" href="/admin">Admin</a>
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
          <input value={candidateName} onChange={(event) => onCandidateNameChange(event.target.value)} placeholder="Your name" />
        </label>
      </section>

      <nav className="skill-tabs" aria-label="IELTS skills">
        {skills.map((skill) => {
          const Icon = skillIcons[skill.name]
          return (
            <button key={skill.name} className={selectedSkill === skill.name ? 'active' : ''} onClick={() => onSelectSkill(skill.name)} aria-pressed={selectedSkill === skill.name}>
              <Icon size={19} aria-hidden="true" />
              {skill.label}
              {skill.name === 'Speaking' && <span className="soon-label">Soon</span>}
            </button>
          )
        })}
      </nav>

      <section id="library-content" className="library-content" aria-live="polite">
        <div className="skill-summary">
          <SelectedIcon size={22} aria-hidden="true" />
          <div>
            <h2>{selected.label} practice tests</h2>
            <p>{selected.description}</p>
          </div>
        </div>

        {activeExam ? (
          <article className={`exam-list-item${available ? '' : ' unavailable'}`}>
            <div className="exam-number" aria-hidden="true">01</div>
            <div className="exam-copy">
              <p className="exam-type">IELTS Academic</p>
              <h3>{activeExam.name}</h3>
              {section ? (
                <div className="exam-metadata">
                  <span><Clock3 size={16} aria-hidden="true" />{Math.round(section.durationSeconds / 60)} minutes</span>
                  <span>{section.partCount} {section.partCount === 1 ? 'part' : 'parts'}</span>
                  <span>{section.questionCount} {section.questionCount === 1 ? 'question' : 'questions'}</span>
                </div>
              ) : <p className="availability-note">This skill is not available in the current practice release.</p>}
              {section && !available && <p className="availability-note">The exam content is ready. The candidate workspace is coming next.</p>}
            </div>
            <button className="start-button" disabled={!available || busy} onClick={() => onStart(activeExam, selectedSkill)}>
              {busy ? 'Preparing...' : available ? `Start ${selectedSkill}` : 'Coming soon'}
            </button>
          </article>
        ) : (
          <div className="empty-library">No published practice exam is available.</div>
        )}

        <p className="library-status" role="status">{message}</p>
        <p className="disclaimer">Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores are not official IELTS scores.</p>
      </section>
    </main>
  )
}
