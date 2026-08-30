import { useEffectEvent } from 'react'
import { useEffect, useState } from 'react'
import { Award, Download, FileText, ListChecks, Loader2, PenLine } from 'lucide-react'
import { withCandidateAuth } from './candidateAuth'
import type { ReviewOutcome } from './ReviewView'

type GradedQuestionOutcome = {
  questionId: string
  number: number
  type: string
  answered: boolean
  isCorrect: boolean | null
  outcome: 'Correct' | 'Incorrect' | 'Unanswered' | 'PendingManual'
}

type WritingCriterionFeedback = {
  taskAchievement: string | null
  coherenceCohesion: string | null
  lexicalResource: string | null
  grammaticalRange: string | null
}

/** A marker's note against a quoted piece of the essay. */
type WritingAnnotationMark = { quote: string; comment: string }

type WritingTaskMark = {
  questionId: string
  taskNumber: number
  wordCount: number
  mode: 'Criteria' | 'Overall'
  taskAchievement: number | null
  coherenceCohesion: number | null
  lexicalResource: number | null
  grammaticalRange: number | null
  overallBand: number
  feedback: string | null
  markedAtUtc: string
  // Both absent on a mark given before this existed, which is why they are optional.
  criterionFeedback?: WritingCriterionFeedback | null
  annotations?: WritingAnnotationMark[] | null
}

type WritingMark = {
  schemaVersion: number
  overallBand: number
  markedAtUtc: string
  tasks: WritingTaskMark[]
}

type GradedAttemptReport = {
  attemptId: string
  sectionType: string
  correctCount: number
  objectiveQuestionCount: number
  answeredCount: number
  band: number | null
  bandConversionVersion: number
  isBandProvisional: boolean
  gradedAtUtc: string
  questions: GradedQuestionOutcome[]
  writing: WritingMark | null
}

type Props = {
  attemptId: string
  sectionType: string
  api: string
  onExit: () => void
  onReview: (outcomes: ReviewOutcome[]) => void
}

// Grading normally lands in well under a second, so poll fast at first and back off.
// Backing off matters: a submission whose grading failed would otherwise poll forever, and
// the public API allows 120 requests a minute.
const firstPollMs = 300
const maxPollMs = 3000
const giveUpAfterMs = 90_000

export function ResultView({ attemptId, sectionType, api, onExit, onReview }: Props) {
  const [report, setReport] = useState<GradedAttemptReport | null>(null)
  const [polling, setPolling] = useState(true)
  const [gaveUp, setGaveUp] = useState(false)
  const [pdfState, setPdfState] = useState<'idle' | 'requested' | 'ready' | 'failed'>('idle')
  const [pdfHref, setPdfHref] = useState('')
  const fetchReportFromEffect = useEffectEvent(fetchReport)

  useEffect(() => {
    if (!polling) return
    let timer = 0
    let cancelled = false
    let delay = firstPollMs
    const deadline = Date.now() + giveUpAfterMs

    const tick = async () => {
      if (cancelled) return
      const found = await fetchReportFromEffect()
      if (cancelled || found) return
      if (Date.now() >= deadline) { setPolling(false); setGaveUp(true); return }
      delay = Math.min(Math.round(delay * 1.5), maxPollMs)
      timer = window.setTimeout(() => void tick(), delay)
    }

    timer = window.setTimeout(() => void tick(), firstPollMs)
    return () => { cancelled = true; window.clearTimeout(timer) }
  }, [polling])

  /** Returns true once the report exists, which stops the polling loop. */
  async function fetchReport() {
    try {
      // An attempt a candidate signed in for is theirs alone, so the report is
      // refused without their token. Anonymous sittings send no header and are
      // readable by whoever holds the id, which is what makes a walk-in work.
      const response = await fetch(`${api}/api/reports/attempts/${attemptId}`, {
        headers: withCandidateAuth(),
      })
      if (!response.ok) return false
      const loaded = await response.json() as GradedAttemptReport
      setReport(loaded)
      setPolling(false)
      return true
    } catch {
      // Still grading, or briefly offline; the caller decides whether to retry.
      return false
    }
  }

  function retry() {
    setGaveUp(false)
    setPolling(true)
  }

  async function requestPdf() {
    setPdfState('requested')
    try {
      const enqueued = await fetch(`${api}/api/reports/attempts/${attemptId}/pdf`, {
        method: 'POST', headers: withCandidateAuth(),
      })
      if (!enqueued.ok) throw new Error('PDF request failed')
      const job = await enqueued.json() as { jobId: string }
      for (let attempt = 0; attempt < 30; attempt++) {
        await new Promise((resolve) => window.setTimeout(resolve, 1000))
        const status = await fetch(`${api}/api/reports/pdf/${job.jobId}`, { headers: withCandidateAuth() })
        if (!status.ok) continue
        const body = await status.json() as { status: string; error?: string }
        if (body.status === 'Completed') {
          // The file is behind the same ownership check, and a plain <a href>
          // cannot carry the token, so it is fetched here and handed to the link
          // as a blob instead.
          const file = await fetch(`${api}/api/reports/pdf/${job.jobId}/file`, {
            headers: withCandidateAuth(),
          })
          if (!file.ok) break
          setPdfHref(URL.createObjectURL(await file.blob()))
          setPdfState('ready')
          return
        }

        if (body.status === 'Failed') break
      }

      setPdfState('failed')
    } catch {
      setPdfState('failed')
    }
  }

  // The blob outlives the fetch that made it, so it has to be handed back.
  useEffect(() => () => { if (pdfHref.startsWith('blob:')) URL.revokeObjectURL(pdfHref) }, [pdfHref])

  if (!report) {
    return gaveUp ? (
      <section className="result-view" aria-live="polite">
        <h2>Your {sectionType} test has been submitted</h2>
        <p>Your answers are saved, but the score is taking longer than expected to appear.</p>
        <div className="result-actions">
          <button className="admin-primary" onClick={retry}>Check again</button>
          <button className="result-exit" onClick={onExit}>Back to practice library</button>
        </div>
      </section>
    ) : (
      <section className="result-view" aria-live="polite">
        <Loader2 className="result-spinner" size={28} aria-hidden="true" />
        <h2>Your {sectionType} test has been submitted</h2>
        <p>Your answers are being marked. This usually takes a few seconds.</p>
      </section>
    )
  }

  const answeredLabel = `${report.answeredCount} of ${report.objectiveQuestionCount} objective questions answered`
  return (
    <section className="result-view" aria-live="polite">
      <p className="section-eyebrow">Practice result</p>
      <h2>{sectionType} score report</h2>
      {report.band !== null ? (
        <div className="result-band">
          <Award size={34} aria-hidden="true" />
          <strong>{report.band.toFixed(1)}</strong>
          <span>band</span>
        </div>
      ) : report.writing ? (
        <div className="result-band">
          <Award size={34} aria-hidden="true" />
          <strong>{report.writing.overallBand.toFixed(1)}</strong>
          <span>band</span>
        </div>
      ) : (
        <p className="result-pending">This section is marked by a teacher, so no band is available yet.</p>
      )}
      {report.band !== null && report.isBandProvisional && (
        <p className="result-disclaimer">Band conversion version {report.bandConversionVersion} is provisional practice feedback, not an official IELTS result.</p>
      )}
      <div className="result-scores">
        <div><strong>{report.correctCount}</strong><span>correct</span></div>
        <div><strong>{report.objectiveQuestionCount}</strong><span>objective questions</span></div>
        <div><strong>{report.answeredCount}</strong><span>answered</span></div>
      </div>
      <p className="result-answered-note">{answeredLabel}.</p>
      {isWritingSection(report) && <WritingResult report={report} />}
      <h3>Question outcomes</h3>
      <ul className="result-questions">
        {report.questions.map((question) => (
          <li key={question.questionId} className={`result-question ${question.outcome.toLowerCase()}`}>
            <span className="result-question-number" aria-hidden="true">{question.number}</span>
            <span className="result-question-label">Question {question.number}</span>
            <span className={`result-outcome outcome-${question.outcome.toLowerCase()}`}>{outcomeLabel(question.outcome)}</span>
          </li>
        ))}
      </ul>
      <div className="result-actions">
        {pdfState === 'ready'
          ? <a className="result-pdf-link" href={pdfHref} download={`ielts-${sectionType.toLowerCase()}-report.pdf`}><Download size={16} aria-hidden="true" />Download PDF report</a>
          : <button onClick={() => void requestPdf()} disabled={pdfState === 'requested'}>
              {pdfState === 'requested' ? <Loader2 className="result-spinner-inline" size={15} aria-hidden="true" /> : <FileText size={15} aria-hidden="true" />}
              {pdfState === 'requested' ? 'Preparing PDF...' : 'Download PDF report'}
            </button>}
        <button className="result-review" onClick={() => onReview(report.questions.map((question) => ({ questionId: question.questionId, number: question.number, outcome: question.outcome })))}>
          <ListChecks size={15} aria-hidden="true" />Review your answers
        </button>
        {pdfState === 'failed' && <p className="result-pdf-error" role="status">The PDF could not be generated. Please try again.</p>}
        <button className="result-exit" onClick={onExit}>Back to practice library</button>
      </div>
    </section>
  )
}

/** A criterion band, with the marker's comment on it when they wrote one. */
function CriterionRow({ label, band, note }: { label: string; band: number | null; note?: string | null }) {
  return (
    <li>
      {label} {band?.toFixed(1)}
      {note && <span className="writing-criterion-note">{note}</span>}
    </li>
  )
}

function outcomeLabel(outcome: GradedQuestionOutcome['outcome']) {
  switch (outcome) {
    case 'Correct': return 'Correct'
    case 'Incorrect': return 'Incorrect'
    case 'PendingManual': return 'Marked manually'
    default: return 'Not answered'
  }
}

function isWritingSection(report: GradedAttemptReport) {
  return report.sectionType === 'Writing' || report.questions.some((question) => question.outcome === 'PendingManual')
}

function WritingResult({ report }: { report: GradedAttemptReport }) {
  if (!report.writing) {
    return (
      <section className="writing-result">
        <h3>Writing</h3>
        <p className="writing-pending" role="status">
          <PenLine size={16} aria-hidden="true" />
          Your writing has been submitted and is waiting for a teacher to mark it. Your band and feedback will appear here once marking is finished.
        </p>
      </section>
    )
  }

  return (
    <section className="writing-result">
      <h3>Writing feedback</h3>
      {report.writing.tasks.map((task) => (
        <article className="writing-task" key={task.questionId}>
          <div className="writing-task-head">
            <span>Task {task.taskNumber} · {task.wordCount} words</span>
            <strong>{task.overallBand.toFixed(1)}</strong>
          </div>
          {task.mode === 'Criteria' && (
            <ul className="writing-criteria">
              <CriterionRow label="Task Achievement" band={task.taskAchievement} note={task.criterionFeedback?.taskAchievement} />
              <CriterionRow label="Coherence & Cohesion" band={task.coherenceCohesion} note={task.criterionFeedback?.coherenceCohesion} />
              <CriterionRow label="Lexical Resource" band={task.lexicalResource} note={task.criterionFeedback?.lexicalResource} />
              <CriterionRow label="Grammatical Range" band={task.grammaticalRange} note={task.criterionFeedback?.grammaticalRange} />
            </ul>
          )}
          {task.feedback && <p className="writing-feedback">{task.feedback}</p>}
          {(task.annotations?.length ?? 0) > 0 && (
            <div className="writing-notes">
              <h4>Notes on your writing</h4>
              <ul>
                {task.annotations!.map((annotation, index) => (
                  <li key={index}>
                    <blockquote>{annotation.quote}</blockquote>
                    <p>{annotation.comment}</p>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </article>
      ))}
      <p className="result-disclaimer">Writing is marked by a teacher. Task 2 counts double towards the Writing band.</p>
    </section>
  )
}
