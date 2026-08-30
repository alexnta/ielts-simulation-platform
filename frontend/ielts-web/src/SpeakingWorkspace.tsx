import { useEffect, useMemo, useState } from 'react'
import { Mic2, Pause, Play, RotateCcw } from 'lucide-react'
import type { Section } from './examTypes'
import { parseJson } from './examTypes'

type CueCard = {
  topic: string
  bullets: string[]
  preparationSeconds: number
  talkSeconds: number
}

type Definition = { prompt?: string; cueCard?: CueCard }

/**
 * Speaking is practice, not an examination: nothing is recorded and nothing is
 * marked. What it gives a candidate is the prompts an examiner would put and
 * the clock they would put them against, which is the part that is hard to
 * rehearse alone.
 */
export function SpeakingWorkspace({ section }: { section: Section }) {
  const [partIndex, setPartIndex] = useState(0)
  const part = section.parts[partIndex]

  const prompts = useMemo(() => (part?.questionGroups ?? [])
    .flatMap((group) => group.questions)
    .map((question) => ({
      id: question.id,
      number: question.number,
      ...parseJson<Definition>(question.definitionJson, {}),
    })), [part])
  const cueCard = prompts.find((prompt) => prompt.cueCard)?.cueCard

  return (
    <section className="speaking-workspace" aria-label="Speaking practice">
      {section.parts.length > 1 && (
        <div className="part-tabs" role="tablist" aria-label="Speaking parts">
          {section.parts.map((candidate, index) => (
            <button
              key={candidate.id}
              role="tab"
              aria-selected={partIndex === index}
              className={partIndex === index ? 'active' : ''}
              onClick={() => setPartIndex(index)}
            >
              {candidate.title}
            </button>
          ))}
        </div>
      )}

      <div className="speaking-body">
        <p className="speaking-note" role="note">
          <Mic2 size={15} aria-hidden="true" />
          Nothing here is recorded or marked. Answer aloud, and keep to the clock.
        </p>

        {cueCard
          ? <CueCardPractice card={cueCard} />
          : (
            <ol className="speaking-prompts">
              {prompts.map((prompt) => <li key={prompt.id}>{prompt.prompt}</li>)}
            </ol>
          )}
      </div>
    </section>
  )
}

/**
 * The Part 2 card: a minute to prepare, then two minutes to talk. The two run
 * one after the other because that is how the real turn goes — the point is to
 * feel how long two minutes is with nobody stopping you.
 */
function CueCardPractice({ card }: { card: CueCard }) {
  // Everything is derived from how long the run has been going, so there is one
  // piece of state that moves and no decision inside the tick. It also keeps the
  // clock honest: a throttled background tab loses interval ticks, but elapsed
  // wall-clock time is still elapsed time.
  const [startedAt, setStartedAt] = useState<number | null>(null)
  const [consumed, setConsumed] = useState(0)
  // The clock reads from here, not from Date.now() during render: rendering has
  // to give the same answer twice for the same state.
  const [now, setNow] = useState(() => Date.now())

  useEffect(() => {
    if (startedAt === null) return
    const timer = window.setInterval(() => setNow(Date.now()), 250)
    return () => window.clearInterval(timer)
  }, [startedAt])

  const total = card.preparationSeconds + card.talkSeconds
  const used = Math.min(total, consumed + (startedAt === null ? 0 : Math.max(0, now - startedAt) / 1000))
  const started = startedAt !== null || consumed > 0
  const phase = !started ? 'idle'
    : used >= total ? 'done'
    : used < card.preparationSeconds ? 'preparing'
    : 'talking'
  const left = Math.ceil(phase === 'preparing' ? card.preparationSeconds - used : total - used)
  const running = startedAt !== null && phase !== 'done'

  function begin() {
    const at = Date.now()
    setConsumed(0)
    setNow(at)
    setStartedAt(at)
  }

  function toggle() {
    const at = Date.now()
    if (startedAt === null) { setNow(at); setStartedAt(at); return }
    setConsumed(used)
    setStartedAt(null)
  }

  function reset() {
    setStartedAt(null)
    setConsumed(0)
  }

  const label = phase === 'preparing' ? 'Preparing'
    : phase === 'talking' ? 'Speaking'
    : phase === 'done' ? 'Time' : 'Ready'

  return (
    <div className="speaking-cue">
      <article className="speaking-card">
        <h3>{card.topic}</h3>
        <p className="speaking-card-lead">You should say:</p>
        <ul>{card.bullets.map((bullet, index) => <li key={index}>{bullet}</li>)}</ul>
      </article>

      <div className={`speaking-timer ${phase}`}>
        <span className="speaking-phase">{label}</span>
        <strong aria-live="polite">
          {Math.floor(left / 60)}:{String(Math.max(0, left) % 60).padStart(2, '0')}
        </strong>
        <div className="admin-row-actions">
          {phase === 'idle' && (
            <button className="admin-primary" onClick={begin}>
              <Play size={15} aria-hidden="true" />Start the minute
            </button>
          )}
          {(phase === 'preparing' || phase === 'talking') && (
            <button onClick={toggle}>
              {running ? <Pause size={15} aria-hidden="true" /> : <Play size={15} aria-hidden="true" />}
              {running ? 'Pause' : 'Resume'}
            </button>
          )}
          {phase !== 'idle' && (
            <button onClick={reset}><RotateCcw size={15} aria-hidden="true" />Start again</button>
          )}
        </div>
        {phase === 'done' && (
          <p className="speaking-done" role="status">
            That is two minutes. In the test the examiner stops you here.
          </p>
        )}
      </div>
    </div>
  )
}
