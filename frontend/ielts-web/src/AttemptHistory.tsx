import { History } from 'lucide-react'
import type { AttemptHistoryEntry } from './candidateAuth'
import type { ExamSummary } from './examTypes'

type Props = {
  entries: AttemptHistoryEntry[]
  exams: ExamSummary[]
  onOpenResult: (attemptId: string) => void
  /** Optional until the shell wires resume into the saved-attempt loader. */
  onResume?: (attemptId: string) => void
}

const dateFormat = new Intl.DateTimeFormat(undefined, {
  day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
})

/**
 * What this candidate has sat. A score is not shown here — it belongs to the
 * report, which is one click away — so an unmarked Writing attempt is not made
 * to look like a graded one.
 */
export function AttemptHistory({ entries, exams, onOpenResult, onResume }: Props) {
  if (entries.length === 0) {
    return (
      <section className="attempt-history" aria-labelledby="attempt-history-title">
        <h2 id="attempt-history-title"><History size={18} aria-hidden="true" /> Your tests</h2>
        <p className="candidate-account-hint">Nothing yet. Anything you sit while signed in will appear here.</p>
      </section>
    )
  }

  const examName = (examId: string, examVersionId: string) =>
    exams.find((exam) => exam.examId === examId && exam.examVersionId === examVersionId)?.name
      ?? exams.find((exam) => exam.examId === examId)?.name
      ?? 'Exam no longer listed'

  return (
    <section className="attempt-history" aria-labelledby="attempt-history-title">
      <h2 id="attempt-history-title"><History size={18} aria-hidden="true" /> Your tests</h2>
      <table className="attempt-history-table">
        <thead>
          <tr>
            <th scope="col">Taken</th>
            <th scope="col">Exam</th>
            <th scope="col">Section</th>
            <th scope="col">Status</th>
            <th scope="col"><span className="visually-hidden">Action</span></th>
          </tr>
        </thead>
        <tbody>
          {entries.map((entry) => (
            <tr key={entry.attemptId}>
              <td>{dateFormat.format(new Date(entry.submittedAtUtc ?? entry.createdAt))}</td>
              <td>{examName(entry.examId, entry.examVersionId)}</td>
              <td>{entry.sectionType}{entry.testSessionId ? ' (full test)' : ''}</td>
              <td><span className={`attempt-status attempt-status-${entry.status.toLowerCase()}`}>{entry.status}</span></td>
              <td>
                {/* Expired is a finished paper too: running out of time is how
                    most people end a section, and it is marked exactly the same
                    way, so it has a result to look at. */}
                {entry.status === 'Submitted' || entry.status === 'Expired'
                  ? (
                    <button
                      type="button"
                      className="candidate-account-link"
                      onClick={() => onOpenResult(entry.attemptId)}
                    >
                      See result
                    </button>
                  )
                  : entry.status === 'InProgress' && onResume
                    ? (
                      <button
                        type="button"
                        className="candidate-account-link"
                        onClick={() => onResume(entry.attemptId)}
                      >
                        Resume
                      </button>
                    )
                    : <span className="candidate-account-hint">Not submitted</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}
