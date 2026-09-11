import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { ArrowLeft } from 'lucide-react'
import { withCandidateAuth } from './candidateAuth'
import type { Attempt } from './examTypes'
import { ResultView } from './ResultView'
import { ReviewView, type ReviewOutcome } from './ReviewView'

const api = import.meta.env.VITE_API_URL ?? ''

/**
 * The score lives on its own page rather than under the finished paper. Leaving
 * it inside the exam shell meant a candidate read their band with the countdown
 * still above it and the passage or the audio player still below — the test
 * appeared to be running while its result was being shown. A result is also
 * something to come back to, so it has a URL of its own.
 */
export function ResultPage() {
  const { attemptId = '' } = useParams()
  const navigate = useNavigate()
  const [loadResult, setLoadResult] = useState<{ attemptId: string; state: 'loading' | 'unavailable' | 'retryable'; attempt: Attempt | null }>(() => ({
    attemptId,
    state: 'loading',
    attempt: null,
  }))
  const [reviewing, setReviewing] = useState<{ attemptId: string; outcomes: ReviewOutcome[] } | null>(null)
  const [retryToken, setRetryToken] = useState(0)
  const requestSequence = useRef(0)

  useEffect(() => {
    const controller = new AbortController()
    const sequence = requestSequence.current + 1
    requestSequence.current = sequence

    async function load() {
      try {
        const response = await fetch(`${api}/api/attempts/${attemptId}`, {
          headers: withCandidateAuth(),
          signal: controller.signal,
        })
        if (controller.signal.aborted || requestSequence.current !== sequence) return

        // A signed-in candidate's attempt answers not-found/forbidden to anyone
        // else, so 404 and 403 stay the same dead end for the reader. Saying
        // which would leak ownership/existence.
        if (response.status === 404 || response.status === 403) {
          setLoadResult({ attemptId, state: 'unavailable', attempt: null })
          return
        }
        if (!response.ok) {
          setLoadResult({ attemptId, state: 'retryable', attempt: null })
          return
        }
        const loaded = await response.json() as Attempt
        if (controller.signal.aborted || requestSequence.current !== sequence) return
        setLoadResult({ attemptId, state: 'loading', attempt: loaded })
      } catch {
        if (!controller.signal.aborted && requestSequence.current === sequence) setLoadResult({ attemptId, state: 'retryable', attempt: null })
      }
    }

    void load()
    return () => controller.abort()
  }, [attemptId, retryToken])

  const loadState = loadResult.attemptId === attemptId ? loadResult.state : 'loading'
  const attempt = loadResult.attemptId === attemptId ? loadResult.attempt : null

  if (loadState === 'unavailable') {
    return (
      <main className="result-page">
        <section className="result-view">
          <h2>That result is not available</h2>
          <p>The test may have been sat on another device, or under a different account.</p>
          <div className="result-actions">
            <button className="admin-primary" onClick={() => navigate('/')}>Back to practice library</button>
          </div>
        </section>
      </main>
    )
  }

  if (loadState === 'retryable') {
    return (
      <main className="result-page">
        <section className="result-view" aria-live="polite">
          <h2>We could not load your result</h2>
          <p>There was a temporary connection or server problem. Your submitted attempt may still be available.</p>
          <div className="result-actions">
            <button className="admin-primary" onClick={() => {
              setLoadResult({ attemptId, state: 'loading', attempt: null })
              setRetryToken((value) => value + 1)
            }}>Try again</button>
            <button className="result-exit" onClick={() => navigate('/')}>Back to practice library</button>
          </div>
        </section>
      </main>
    )
  }

  if (!attempt) {
    return <main className="result-page"><section className="result-view" aria-live="polite"><p>Loading your result...</p></section></main>
  }

  return (
    <main className="result-page">
      <header className="result-page-header">
        <button className="result-page-back" onClick={() => navigate('/')}>
          <ArrowLeft size={15} aria-hidden="true" />Practice library
        </button>
        <div>
          <p className="section-eyebrow">{attempt.snapshot.examName}</p>
          <h1>{attempt.sectionType} result</h1>
          <p className="result-page-candidate">{attempt.candidateName || 'Anonymous'}</p>
        </div>
      </header>

      {reviewing?.attemptId === attempt.attemptId
        ? <ReviewView attempt={attempt} outcomes={reviewing.outcomes} onBack={() => setReviewing(null)} />
        : <ResultView
            attemptId={attempt.attemptId}
            sectionType={attempt.sectionType}
            api={api}
            onExit={() => navigate('/')}
            onReview={(outcomes) => setReviewing({ attemptId: attempt.attemptId, outcomes })}
          />}
    </main>
  )
}
