import { Flag, FlagOff, Pause, Play, RotateCcw, Volume2 } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { Group, Part, Section } from './examTypes'
import { ExamImage } from './ExamImage'
import { parseJson, readImage, type AnswerValue } from './examTypes'
import { QuestionInput } from './ReadingWorkspace'
import { isMatchingGroup, isSummaryCompletionGroup, isTableCompletionGroup } from './questionGroupKinds'
import { MatchingGroup, SummaryCompletionGroup, TableCompletionGroup } from './QuestionRenderers'
import { QuestionNavBar } from './QuestionNavBar'
import './listeningEnhancements.css'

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
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  onAnswer: (questionId: string, value: AnswerValue) => void
  onReview: (questionId: string, flagged: boolean) => void
  onPlaybackChange?: (playing: boolean, title: string) => void
}

export function ListeningWorkspace({ section, answers, reviewFlags, disabled, onAnswer, onReview, onPlaybackChange }: Props) {
  const [partIndex, setPartIndex] = useState(0)
  const [selectedQuestionId, setSelectedQuestionId] = useState('')
  const questionRefs = useRef<Record<string, HTMLElement | null>>({})
  const part = section.parts[partIndex]
  const questions = useMemo(() => getPartQuestions(part), [part])
  const currentQuestionId = questions.some((question) => question.id === selectedQuestionId) ? selectedQuestionId : questions[0]?.id ?? ''

  const questionById = useMemo(() => new Map(section.parts.flatMap((candidate) => getPartQuestions(candidate)).map((question) => [question.id, question])), [section])
  const navGroups = useMemo(() => section.parts.map((candidate) => ({
    id: candidate.id,
    label: `Part ${candidate.number}`,
    questions: getPartQuestions(candidate).map((question) => ({ id: question.id, number: question.number })),
  })), [section])

  const registerQuestionRef = useCallback((questionId: string, element: HTMLElement | null) => {
    questionRefs.current[questionId] = element
  }, [])

  function goToQuestion(questionId: string) {
    const question = questionById.get(questionId)
    if (!question) return
    const containingPartIndex = section.parts.findIndex((candidate) => getPartQuestions(candidate).some((item) => item.id === question.id))
    if (containingPartIndex !== partIndex) setPartIndex(containingPartIndex)
    setSelectedQuestionId(question.id)
    window.setTimeout(() => questionRefs.current[question.id]?.scrollIntoView({ block: 'center', behavior: 'smooth' }), 0)
  }

  // One recording per part: the audio player belongs to the part, not to each question group.
  const partMedia = part?.questionGroups
    .map((group) => parseJson<{ kind?: string; media?: MediaMeta }>(group.contentJson, {}))
    .find((content) => content.kind === 'audio' && content.media)?.media

  return (
    <>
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
        {partMedia && (
          <AudioController media={partMedia} disabled={disabled} partTitle={part?.title ?? ''} onPlaybackChange={onPlaybackChange} />
        )}
        {part?.questionGroups.map((group) => (
          <PartBlock key={group.id} group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} currentQuestionId={currentQuestionId} onAnswer={onAnswer} onReview={onReview} onCurrentQuestion={setSelectedQuestionId} registerQuestionRef={registerQuestionRef} />
        ))}
      </div>
      <QuestionNavBar groups={navGroups} answers={answers} reviewFlags={reviewFlags} currentQuestionId={currentQuestionId} onQuestion={goToQuestion} />
    </>
  )
}

type PartBlockProps = {
  group: Group
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  currentQuestionId: string
  onAnswer: (questionId: string, value: AnswerValue) => void
  onReview: (questionId: string, flagged: boolean) => void
  onCurrentQuestion: (questionId: string) => void
  registerQuestionRef: (questionId: string, element: HTMLElement | null) => void
}

function PartBlock({ group, answers, reviewFlags, disabled, currentQuestionId, onAnswer, onReview, onCurrentQuestion, registerQuestionRef }: PartBlockProps) {
  const groupImage = readImage(group.contentJson)

  return (
    <section className="listening-part" aria-label={`${group.title} questions`}>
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
          <ExamImage image={groupImage} className="group-figure" />
          {group.questions.map((question) => (
            <article
              key={question.id}
              ref={(element) => { registerQuestionRef(question.id, element) }}
              className={`reading-question${currentQuestionId === question.id ? ' current' : ''}`}
              onFocusCapture={() => onCurrentQuestion(question.id)}
            >
              <div className="question-heading">
                <span className="question-number">{question.number}</span>
                <button className={`flag-button${reviewFlags[question.id] ? ' flagged' : ''}`} onClick={() => onReview(question.id, !reviewFlags[question.id])} title={reviewFlags[question.id] ? 'Remove review flag' : 'Mark for review'} aria-pressed={Boolean(reviewFlags[question.id])}>
                  {reviewFlags[question.id] ? <FlagOff size={17} aria-hidden="true" /> : <Flag size={17} aria-hidden="true" />}
                  {reviewFlags[question.id] ? 'Flagged' : 'Review'}
                </button>
              </div>
              <QuestionInput question={question} value={answers[question.id]} disabled={disabled} onChange={(value) => onAnswer(question.id, value)} />
            </article>
          ))}
        </div>
      )}
    </section>
  )
}

type AudioControllerProps = { media?: MediaMeta; disabled: boolean; partTitle: string; onPlaybackChange?: (playing: boolean, title: string) => void }

export function AudioController(props: AudioControllerProps) {
  const media = props.media
  if (!media?.url) {
    return <div className="audio-controller audio-missing">No audio is available for {props.partTitle}.</div>
  }
  const sourceKey = `${media.url}::${media.title ?? props.partTitle}`
  return <AudioControllerInner key={sourceKey} media={media as MediaMeta & { url: string }} disabled={props.disabled} partTitle={props.partTitle} onPlaybackChange={props.onPlaybackChange} />
}

type AudioControllerReadyProps = AudioControllerProps & { media: MediaMeta & { url: string } }

function AudioControllerInner({ media, disabled, partTitle, onPlaybackChange }: AudioControllerReadyProps) {
  const audioRef = useRef<HTMLAudioElement | null>(null)
  const [playing, setPlaying] = useState(false)
  const [position, setPosition] = useState(0)
  const [duration, setDuration] = useState(0)
  const [volume, setVolume] = useState(1)
  const [error, setError] = useState('')
  const [buffering, setBuffering] = useState(false)
  const [canPlay, setCanPlay] = useState(false)
  const [ended, setEnded] = useState(false)
  const [started, setStarted] = useState(false)
  const trackTitle = media.title ?? partTitle
  const mediaUrl = media.url
  const allowPause = media.allowPause !== false
  const allowSeek = media.allowSeek !== false
  const allowReplay = media.allowReplay !== false

  useEffect(() => {
    const audio = audioRef.current
    if (!audio) return
    const sync = () => {
      setPosition(audio.currentTime)
      if (audio.currentTime > 0) setStarted(true)
    }
    const loadMetadata = () => setDuration(Number.isFinite(audio.duration) ? audio.duration : 0)
    const handleWaiting = () => setBuffering(true)
    const handleStalled = () => {
      setBuffering(true)
      setError('Audio loading stalled. Check the connection and try again.')
    }
    const handleCanPlay = () => {
      setCanPlay(true)
      setBuffering(false)
      setError('')
    }
    const handlePlay = () => {
      setPlaying(true)
      setStarted(true)
      setEnded(false)
      setError('')
    }
    const handlePlaying = () => {
      setPlaying(true)
      setStarted(true)
      setBuffering(false)
      setError('')
    }
    const handlePause = () => setPlaying(false)
    const handleEnded = () => {
      setPlaying(false)
      setEnded(true)
    }
    const handleError = () => {
      setPlaying(false)
      setBuffering(false)
      setError('The audio for this part could not be loaded.')
    }
    audio.addEventListener('timeupdate', sync)
    audio.addEventListener('loadedmetadata', loadMetadata)
    audio.addEventListener('waiting', handleWaiting)
    audio.addEventListener('stalled', handleStalled)
    audio.addEventListener('canplay', handleCanPlay)
    audio.addEventListener('play', handlePlay)
    audio.addEventListener('playing', handlePlaying)
    audio.addEventListener('pause', handlePause)
    audio.addEventListener('ended', handleEnded)
    audio.addEventListener('error', handleError)
    return () => {
      audio.removeEventListener('timeupdate', sync)
      audio.removeEventListener('loadedmetadata', loadMetadata)
      audio.removeEventListener('waiting', handleWaiting)
      audio.removeEventListener('stalled', handleStalled)
      audio.removeEventListener('canplay', handleCanPlay)
      audio.removeEventListener('play', handlePlay)
      audio.removeEventListener('playing', handlePlaying)
      audio.removeEventListener('pause', handlePause)
      audio.removeEventListener('ended', handleEnded)
      audio.removeEventListener('error', handleError)
    }
  }, [mediaUrl])
  useEffect(() => {
    if (audioRef.current) audioRef.current.volume = volume
  }, [volume])

  useEffect(() => {
    if (!onPlaybackChange) return
    onPlaybackChange(playing, playing ? trackTitle : '')
    return () => { onPlaybackChange(false, '') }
  }, [playing, trackTitle, onPlaybackChange])


  async function playAudio() {
    const audio = audioRef.current
    if (!audio) return
    if (ended && !allowReplay) {
      setError('Replay is disabled for this part.')
      return
    }
    setError('')
    setBuffering(!canPlay)
    try {
      await audio.play()
    } catch {
      setPlaying(false)
      setBuffering(false)
      setError('The browser blocked playback. Press Play again and check that audio is allowed for this site.')
    }
  }

  function togglePlay() {
    const audio = audioRef.current
    if (!audio) return
    if (audio.paused) {
      void playAudio()
    } else if (allowPause) {
      audio.pause()
    }
  }

  function replay() {
    const audio = audioRef.current
    if (!audio || !allowReplay) return
    audio.currentTime = 0
    setPosition(0)
    setEnded(false)
    void playAudio()
  }

  const retryWouldRestartLockedAudio = started && !allowReplay && !allowSeek

  function retryLoad() {
    const audio = audioRef.current
    if (!audio || retryWouldRestartLockedAudio) return
    setError('')
    setBuffering(true)
    setCanPlay(false)
    audio.load()
  }

  function seek(value: number) {
    const audio = audioRef.current
    if (!audio || !allowSeek) return
    audio.currentTime = value
    setPosition(value)
    setEnded(false)
  }

  const status = error
    ? ''
    : buffering
      ? 'Buffering audio…'
      : playing
        ? 'Audio is playing.'
        : canPlay
          ? 'Audio is ready.'
          : 'Loading audio metadata…'

  return (
    <div className="audio-controller">
      <audio ref={audioRef} src={media.url} preload="metadata" />
      <div className="audio-main">
        <button type="button" className="audio-play" onClick={togglePlay} disabled={disabled && !playing} aria-label={playing ? (allowPause ? 'Pause audio' : 'Audio is playing') : 'Play audio'}>
          {playing ? <Pause size={22} aria-hidden="true" /> : <Play size={22} aria-hidden="true" />}
        </button>
        <div className="audio-info">
          <strong>{trackTitle}</strong>
          <span className="audio-time">{formatAudioTime(position)} / {formatAudioTime(duration)}</span>
          {status && <p className={`audio-status${buffering ? ' audio-status-buffering' : ''}`} role="status">{status}</p>}
        </div>
        {playing && !allowPause && <span className="audio-live-badge" role="status">Audio is playing</span>}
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
      {error && (
        <div className="audio-error-actions">
          <p className="audio-error" role="alert">{retryWouldRestartLockedAudio ? `${error} Retry is unavailable because reloading would restart audio, and replay and seeking are disabled for this part.` : error}</p>
          {!retryWouldRestartLockedAudio && <button type="button" className="audio-retry" onClick={retryLoad} disabled={disabled}>Retry loading audio</button>}
        </div>
      )}
    </div>
  )
}

function getPartQuestions(part: Part | undefined) {
  return part?.questionGroups.flatMap((group) => group.questions) ?? []
}

function formatAudioTime(seconds: number) {
  if (!Number.isFinite(seconds)) return '0:00'
  const whole = Math.floor(seconds)
  return `${Math.floor(whole / 60)}:${String(whole % 60).padStart(2, '0')}`
}
