import { Flag, FlagOff } from 'lucide-react'
import type { AnswerValue, Group } from './examTypes'
import { answerText, readImage } from './examTypes'
import { ExamImage } from './ExamImage'
import type { NoteBlocks } from './questionGroupKinds'

type Props = {
  group: Group
  blocks: NoteBlocks
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  currentQuestionId: string
  disabled: boolean
  onAnswer: (questionId: string, value: AnswerValue) => void
  onReview: (questionId: string, flagged: boolean) => void
  onFocusQuestion: (questionId: string) => void
  registerInput: (questionId: string, element: HTMLInputElement | null) => void
}

export function NoteCompletionGroup({ group, blocks, answers, reviewFlags, currentQuestionId, disabled, onAnswer, onReview, onFocusQuestion, registerInput }: Props) {
  const numbers = group.questions.map((question) => question.number)
  const first = Math.min(...numbers)
  const last = Math.max(...numbers)
  return (
    <div className="question-group note-completion-group">
      <h2>{first === last ? `Question ${first}` : `Questions ${first}–${last}`}</h2>
      <ExamImage image={readImage(group.contentJson)} className="group-figure" />
      {blocks.map((tokens, index) => (
        <p key={index} className="note-completion-block">
          {tokens.map((token, tokenIndex) => {
            if (typeof token === 'string') return token
            const flagged = Boolean(reviewFlags[token.id])
            return (
              <span key={tokenIndex} className={`note-completion-blank${currentQuestionId === token.id ? ' current' : ''}`}
                onFocusCapture={() => onFocusQuestion(token.id)}>
                <span className="note-completion-number" aria-hidden="true">{token.number}</span>
                <input
                  ref={(element) => registerInput(token.id, element)}
                  aria-label={`Question ${token.number} answer`}
                  value={answerText(answers[token.id])}
                  onChange={(event) => { if (!disabled) onAnswer(token.id, event.target.value) }}
                  disabled={disabled} autoComplete="off" spellCheck={false} autoCapitalize="off"
                />
                <button type="button" className={`flag-button${flagged ? ' flagged' : ''}`}
                  disabled={disabled} aria-pressed={flagged}
                  aria-label={flagged ? `Remove review flag for question ${token.number}` : `Mark question ${token.number} for review`}
                  title={flagged ? 'Remove review flag' : 'Mark for review'}
                  onClick={() => { if (!disabled) onReview(token.id, !flagged) }}>
                  {flagged ? <FlagOff size={14} aria-hidden="true" /> : <Flag size={14} aria-hidden="true" />}
                </button>
              </span>
            )
          })}
        </p>
      ))}
    </div>
  )
}
