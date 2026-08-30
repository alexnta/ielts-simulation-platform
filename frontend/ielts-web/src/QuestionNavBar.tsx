import { ChevronLeft, ChevronRight, Flag } from 'lucide-react'
import { isAnswered, type AnswerValue } from './examTypes'

export type NavQuestion = { id: string; number: number }
export type NavGroup = { id: string; label: string; questions: NavQuestion[] }

type Props = {
  groups: NavGroup[]
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  currentQuestionId: string
  onQuestion: (questionId: string) => void
}

export function QuestionNavBar({ groups, answers, reviewFlags, currentQuestionId, onQuestion }: Props) {
  // Flattened across groups, because moving on from the last question of one
  // passage means the first of the next, not a dead end.
  const ordered = groups.flatMap((group) => group.questions)
  const position = ordered.findIndex((question) => question.id === currentQuestionId)
  const previous = position > 0 ? ordered[position - 1] : null
  const next = position >= 0 && position < ordered.length - 1 ? ordered[position + 1] : null

  return (
    <footer className="question-nav-bar" aria-label="Question navigation">
      <div className="question-nav-legend">
        <span className="legend-title">Questions</span>
        <span><span className="answered-dot" aria-hidden="true" /> Answered</span>
        <span><Flag size={11} aria-hidden="true" /> Review flag</span>
      </div>
      <div className="question-nav-steps">
        <button
          type="button"
          className="question-nav-step"
          onClick={() => previous && onQuestion(previous.id)}
          disabled={!previous}
          aria-label={previous ? `Go to question ${previous.number}` : 'Already at the first question'}
        >
          <ChevronLeft size={15} aria-hidden="true" />Previous
        </button>
        <button
          type="button"
          className="question-nav-step"
          onClick={() => next && onQuestion(next.id)}
          disabled={!next}
          aria-label={next ? `Go to question ${next.number}` : 'Already at the last question'}
        >
          Next<ChevronRight size={15} aria-hidden="true" />
        </button>
      </div>
      <div className="question-nav-groups">
        {groups.map((group) => (
          <div className="question-nav-group" key={group.id}>
            <span className="question-nav-label">{group.label}</span>
            <div className="question-nav-numbers" role="group" aria-label={`${group.label} questions`}>
              {group.questions.map((question) => {
                const answered = isAnswered(answers[question.id])
                const flagged = Boolean(reviewFlags[question.id])
                const current = currentQuestionId === question.id
                return (
                  <button
                    key={question.id}
                    type="button"
                    className={`question-nav-number${current ? ' current' : ''}${answered ? ' answered' : ''}${flagged ? ' flagged' : ''}`}
                    onClick={() => onQuestion(question.id)}
                    aria-current={current ? 'true' : undefined}
                    aria-label={`Question ${question.number}, ${answered ? 'answered' : 'not answered'}${flagged ? ', marked for review' : ''}${current ? ', current question' : ''}`}
                  >
                    {question.number}
                    {flagged && <Flag size={10} aria-hidden="true" />}
                  </button>
                )
              })}
            </div>
          </div>
        ))}
      </div>
    </footer>
  )
}
