import { useEffectEvent } from 'react'
import { useEffect, useState } from 'react'
import { Award, Download, FileText, Loader2 } from 'lucide-react'

type GradedQuestionOutcome = {
  questionId: string
  number: number
  type: string
  answered: boolean
  isCorrect: boolean | null
  outcome: 'Correct' | 'Incorrect' | 'Unanswered' | 'PendingManual'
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
}

type Props = {
  attemptId: string
  sectionType: string
  api: string
  onExit: () => void
}

export function ResultView({ attemptId, sectionType, api, onExit }: Props) {
  const [report, setReport] = useState<GradedAttemptReport | null>(null)
  const [polling, setPolling] = useState(true)
  const [pdfState, setPdfState] = useState<'idle' | 'requested' | 'ready' | 'failed'>('idle')
  const [pdfHref, setPdfHref] = useState('')
  const fetchReportFromEffect = useEffectEvent(fetchReport)

  useEffect(() => {
    if (!polling) return
    const interval = window.setInterval(() => void fetchReportFromEffect(), 2000)
    return () => window.clearInterval(interval)
  }, [polling])

  async function fetchReport() {
    try {
      const response = await fetch(`${api}/api/reports/attempts/${attemptId}`)
      if (!response.ok) return
      const loaded = await response.json() as GradedAttemptReport
      setReport(loaded)
      setPolling(false)
    } catch {
      // Stay in the polling state; the report may still be grading.
    }
  }

  async function requestPdf() {
    setPdfState('requested')
    try {
      const enqueued = await fetch(`${api}/api/reports/attempts/${attemptId}/pdf`, { method: 'POST' })
      if (!enqueued.ok) throw new Error('PDF request failed')
      const job = await enqueued.json() as { jobId: string }
      for (let attempt = 0; attempt < 30; attempt++) {
        await new Promise((resolve) => window.setTimeout(resolve, 1000))
        const status = await fetch(`${api}/api/reports/pdf/${job.jobId}`)
        if (!status.ok) continue
        const body = await status.json() as { status: string; error?: string }
        if (body.status === 'Completed') {
          setPdfHref(`${api}/api/reports/pdf/${job.jobId}/file`)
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

  if (!report) {
    return (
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
      ) : (
        <p className="result-pending">This section is marked manually, so no band is available yet.</p>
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
          ? <a className="result-pdf-link" href={pdfHref} download><Download size={16} aria-hidden="true" />Download PDF report</a>
          : <button onClick={() => void requestPdf()} disabled={pdfState === 'requested'}>
              {pdfState === 'requested' ? <Loader2 className="result-spinner-inline" size={15} aria-hidden="true" /> : <FileText size={15} aria-hidden="true" />}
              {pdfState === 'requested' ? 'Preparing PDF...' : 'Download PDF report'}
            </button>}
        {pdfState === 'failed' && <p className="result-pdf-error" role="status">The PDF could not be generated. Please try again.</p>}
        <button className="result-exit" onClick={onExit}>Back to practice library</button>
      </div>
    </section>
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
