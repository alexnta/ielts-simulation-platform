import { Flag } from 'lucide-react'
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
  return (
    <footer className="question-nav-bar" aria-label="Question navigation">
      <div className="question-nav-legend">
        <span className="legend-title">Questions</span>
        <span><span className="answered-dot" aria-hidden="true" /> Answered</span>
        <span><Flag size={11} aria-hidden="true" /> Review flag</span>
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
