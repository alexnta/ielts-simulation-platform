import { useEffect, useEffectEvent, useState } from 'react'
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
  const [attempt, setAttempt] = useState<Attempt | null>(null)
  const [notFound, setNotFound] = useState(false)
  const [reviewing, setReviewing] = useState<ReviewOutcome[] | null>(null)
  const loadFromEffect = useEffectEvent(load)

  useEffect(() => { void loadFromEffect() }, [attemptId])

  async function load() {
    setNotFound(false)
    try {
      const response = await fetch(`${api}/api/attempts/${attemptId}`, { headers: withCandidateAuth() })
      // A signed-in candidate's attempt answers not-found to anyone else, so a
      // 404 here is equally "no such attempt" and "not yours". Both are the same
      // dead end for the reader, and saying which would leak the difference.
      if (!response.ok) { setNotFound(true); return }
      setAttempt(await response.json() as Attempt)
    } catch {
      setNotFound(true)
    }
  }

  if (notFound) {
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

  if (!attempt) {
    return <main className="result-page"><section className="result-view"><p>Loading your result...</p></section></main>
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

      {reviewing
        ? <ReviewView attempt={attempt} outcomes={reviewing} onBack={() => setReviewing(null)} />
        : <ResultView
            attemptId={attempt.attemptId}
            sectionType={attempt.sectionType}
            api={api}
            onExit={() => navigate('/')}
            onReview={setReviewing}
          />}
    </main>
  )
}
