import { Pause, Play, RotateCcw, Volume2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import type { Group, Part, Section } from './examTypes'
import { parseJson } from './examTypes'
import { QuestionInput } from './ReadingWorkspace'
import { isMatchingGroup, isSummaryCompletionGroup, isTableCompletionGroup } from './questionGroupKinds'
import { MatchingGroup, SummaryCompletionGroup, TableCompletionGroup } from './QuestionRenderers'

type MediaMeta = {
  url?: string
  mimeType?: string
  title?: string
  allowPause?: boolean
  allowSeek?: boolean
  allowReplay?: boolean
}

type Props = {
  section: Section
  answers: Record<string, string>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  onAnswer: (questionId: string, value: string) => void
  onReview: (questionId: string, flagged: boolean) => void
}

export function ListeningWorkspace({ section, answers, reviewFlags, disabled, onAnswer, onReview }: Props) {
  const [partIndex, setPartIndex] = useState(0)
  const part = section.parts[partIndex]

  return (
    <div className="listening-workspace">
      {section.parts.length > 1 && (
        <div className="part-tabs" role="tablist" aria-label="Listening parts">
          {section.parts.map((candidate, index) => (
            <button key={candidate.id} role="tab" aria-selected={partIndex === index} className={partIndex === index ? 'active' : ''} onClick={() => setPartIndex(index)}>
              Part {candidate.number}
            </button>
          ))}
        </div>
      )}
      {part?.questionGroups.map((group) => (
        <PartBlock key={group.id} part={part} group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
      ))}
    </div>
  )
}

function PartBlock({ part, group, answers, reviewFlags, disabled, onAnswer, onReview }: { part: Part; group: Group } & Omit<Props, 'section'>) {
  const content = parseJson<{ kind?: string; media?: MediaMeta }>(group.contentJson, {})
  const isAudioGroup = content.kind === 'audio'

  return (
    <section className="listening-part" aria-label={`${part.title} questions`}>
      {isAudioGroup && <AudioController media={content.media} disabled={disabled} partTitle={part.title} />}
      {isTableCompletionGroup(group) ? (
        <TableCompletionGroup group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
      ) : isMatchingGroup(group) ? (
        <MatchingGroup group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
      ) : isSummaryCompletionGroup(group) ? (
        <SummaryCompletionGroup group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
      ) : (
        <div className="question-group">
          <h2>{group.title}</h2>
          <p className="instructions">{group.instructions}</p>
          {group.questions.map((question) => (
            <article key={question.id} className="reading-question">
              <div className="question-heading">
                <span className="question-number">{question.number}</span>
              </div>
              <QuestionInput question={question} value={answers[question.id] ?? ''} disabled={disabled} onChange={(value) => onAnswer(question.id, value)} />
            </article>
          ))}
        </div>
      )}
    </section>
  )
}

function AudioController({ media, disabled, partTitle }: { media?: MediaMeta; disabled: boolean; partTitle: string }) {
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const [playing, setPlaying] = useState(false)
  const [position, setPosition] = useState(0)
  const [duration, setDuration] = useState(0)
  const [volume, setVolume] = useState(1)
  const [error, setError] = useState('')

  useEffect(() => {
    const audio = audioRef.current
    if (!audio) return
    const sync = () => setPosition(audio.currentTime)
    const loadMetadata = () => setDuration(audio.duration)
    const handlePlay = () => setPlaying(true)
    const handlePause = () => setPlaying(false)
    const handleEnded = () => setPlaying(false)
    const handleError = () => setError('The audio for this part could not be loaded.')
    audio.addEventListener('timeupdate', sync)
    audio.addEventListener('loadedmetadata', loadMetadata)
    audio.addEventListener('play', handlePlay)
    audio.addEventListener('pause', handlePause)
    audio.addEventListener('ended', handleEnded)
    audio.addEventListener('error', handleError)
    return () => {
      audio.removeEventListener('timeupdate', sync)
      audio.removeEventListener('loadedmetadata', loadMetadata)
      audio.removeEventListener('play', handlePlay)
      audio.removeEventListener('pause', handlePause)
      audio.removeEventListener('ended', handleEnded)
      audio.removeEventListener('error', handleError)
    }
  }, [])

  if (!media?.url) {
    return <div className="audio-controller audio-missing">No audio is available for {partTitle}.</div>
  }

  const allowPause = media.allowPause !== false
  const allowSeek = media.allowSeek !== false
  const allowReplay = media.allowReplay !== false

  function togglePlay() {
    const audio = audioRef.current
    if (!audio) return
    if (audio.paused) {
      void audio.play()
    } else if (allowPause) {
      audio.pause()
    }
  }

  function replay() {
    const audio = audioRef.current
    if (!audio || !allowReplay) return
    audio.currentTime = 0
    void audio.play()
  }

  function seek(value: number) {
    const audio = audioRef.current
    if (!audio || !allowSeek) return
    audio.currentTime = value
    setPosition(value)
  }

  return (
    <div className="audio-controller">
      <audio ref={audioRef} src={media.url} preload="metadata" />
      <div className="audio-main">
        <button type="button" className="audio-play" onClick={togglePlay} disabled={disabled && !playing} aria-label={playing ? (allowPause ? 'Pause audio' : 'Audio is playing') : 'Play audio'}>
          {playing ? <Pause size={22} aria-hidden="true" /> : <Play size={22} aria-hidden="true" />}
        </button>
        <div className="audio-info">
          <strong>{media.title ?? partTitle}</strong>
          <span className="audio-time">{formatAudioTime(position)} / {formatAudioTime(duration)}</span>
        </div>
        <button type="button" className="audio-replay" onClick={replay} disabled={disabled || !allowReplay} title={allowReplay ? 'Replay from the start' : 'Replay is not allowed in this test'} aria-label="Replay audio from the start">
          <RotateCcw size={17} aria-hidden="true" />
        </button>
        <label className="audio-volume">
          <Volume2 size={16} aria-hidden="true" />
          <span className="sr-only">Volume</span>
          <input
            type="range"
            min={0}
            max={1}
            step={0.05}
            value={volume}
            onChange={(event) => {
              const next = Number(event.target.value)
              setVolume(next)
              if (audioRef.current) audioRef.current.volume = next
            }}
            aria-label="Volume"
          />
        </label>
      </div>
      <label className="audio-seek">
        <span className="sr-only">Audio position</span>
        <input
          type="range"
          min={0}
          max={duration || 0}
          step={0.5}
          value={position}
          disabled={!allowSeek}
          onChange={(event) => seek(Number(event.target.value))}
          aria-label={allowSeek ? 'Audio position' : 'Seeking is disabled for this audio'}
        />
      </label>
      {!allowSeek && <p className="audio-policy">Seeking is disabled for this part.</p>}
      {!allowReplay && <p className="audio-policy">Replay is disabled for this part.</p>}
      {error && <p className="audio-error" role="alert">{error}</p>}
    </div>
  )
}

function formatAudioTime(seconds: number) {
  if (!Number.isFinite(seconds)) return '0:00'
  const whole = Math.floor(seconds)
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`
}
