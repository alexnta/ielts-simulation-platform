import { useState } from 'react'
import { GraduationCap } from 'lucide-react'
import { joinClass, type StudentClass } from './candidateAuth'
import type { ExamSummary, Skill } from './examTypes'

/**
 * What a student's teacher has set them, above the open library rather than
 * instead of it: a class adds papers, it does not take the rest away.
 *
 * <p>Only drawn for a signed-in candidate. Sitting a test without an account
 * still works exactly as it did — there is simply nobody for a class to be a
 * list of.
 */
export function ClassesPanel({ classes, exams, busy, onJoined, onStart }: {
  classes: StudentClass[]
  exams: ExamSummary[]
  busy: boolean
  onJoined: () => void
  onStart: (exam: ExamSummary, skill: Skill) => void
}) {
  const [code, setCode] = useState('')
  const [error, setError] = useState('')
  const [joining, setJoining] = useState(false)

  async function join() {
    setJoining(true)
    setError('')
    const result = await joinClass(code)
    setJoining(false)
    if (!result.ok) {
      setError(result.error)
      return
    }
    setCode('')
    onJoined()
  }

  return (
    <section className="classes-panel" aria-labelledby="my-classes-heading">
      <div className="classes-header">
        <GraduationCap size={20} aria-hidden="true" />
        <div>
          <h2 id="my-classes-heading">My classes</h2>
          <p>Papers your teacher has set. Everything else in the library stays open to you.</p>
        </div>
      </div>

      <form
        className="class-join"
        onSubmit={(event) => { event.preventDefault(); void join() }}
      >
        <label htmlFor="class-code">Class code</label>
        <input
          id="class-code"
          value={code}
          onChange={(event) => setCode(event.target.value)}
          placeholder="ABC123"
          maxLength={16}
          autoComplete="off"
          spellCheck={false}
        />
        <button type="submit" disabled={joining || !code.trim()}>
          {joining ? 'Joining...' : 'Join class'}
        </button>
      </form>
      {error && <p className="class-join-error" role="alert">{error}</p>}

      {classes.length === 0 ? (
        <p className="classes-empty">
          You are not in a class yet. Enter the code your teacher gave you.
        </p>
      ) : (
        <ul className="class-list">
          {classes.map((item) => (
            <li key={item.classId} className="class-card">
              <div className="class-card-header">
                <h3>{item.name}</h3>
                {item.archived && <span className="class-archived">Archived</span>}
              </div>
              {item.assignments.length === 0 ? (
                <p className="classes-empty">Nothing set for this class yet.</p>
              ) : (
                <ul className="class-papers">
                  {item.assignments.map((paper) => {
                    const exam = exams.find((candidate) => candidate.examVersionId === paper.examVersionId)
                    const skills = (exam?.sections ?? []).map((section) => section.type as Skill)
                    return (
                      <li key={paper.examVersionId}>
                        <div>
                          <strong>{paper.examName ?? exam?.name ?? 'Assigned paper'}</strong>
                          <span className="class-paper-code">{paper.examCode ?? ''}</span>
                        </div>
                        <div className="class-paper-actions">
                          {skills.length === 0
                            // The paper is set but is not in the published list the
                            // library was built from - withdrawn, or replaced by a
                            // newer version. Saying so beats a button that fails.
                            ? <span className="class-paper-note">Not available right now</span>
                            : skills.map((skill) => (
                                <button
                                  key={skill}
                                  type="button"
                                  disabled={busy || item.archived}
                                  onClick={() => exam && onStart(exam, skill)}
                                >
                                  Start {skill}
                                </button>
                              ))}
                        </div>
                      </li>
                    )
                  })}
                </ul>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
