import { useState } from 'react'
import { ArrowLeft, Check, CircleHelp, X } from 'lucide-react'
import type { AnswerValue, Attempt, Question } from './examTypes'
import { answerList, answerText, parseJson, readImage } from './examTypes'
import { ExamImage } from './ExamImage'

export type ReviewOutcome = {
  questionId: string
  number: number
  outcome: 'Correct' | 'Incorrect' | 'Unanswered' | 'PendingManual'
}

type Definition = { prompt?: string; options?: { id: string; label: string }[] }
type PassageBlock = { id?: string; type: 'heading' | 'paragraph'; text: string }
type GroupContent = { kind?: string; title?: string; blocks?: PassageBlock[] }

/**
 * Post-submission review. It shows what the candidate chose and whether each answer was
 * right, but never the correct answer — answer keys stay server-side by design, and the
 * product decision is that learners see which questions they lost, not the key.
 */
export function ReviewView({ attempt, outcomes, onBack }: { attempt: Attempt; outcomes: ReviewOutcome[]; onBack: () => void }) {
  const section = attempt.snapshot.sections.find((item) => item.type === attempt.sectionType) ?? attempt.snapshot.sections[0]
  const byQuestion = new Map(outcomes.map((outcome) => [outcome.questionId, outcome]))
  const [openPassage, setOpenPassage] = useState<string>('')

  return (
    <section className="review-view">
      <div className="review-toolbar">
        <button onClick={onBack}><ArrowLeft size={15} aria-hidden="true" />Back to your score</button>
        <p className="review-note">Your answers are shown below with a right or wrong mark. Correct answers are not revealed.</p>
      </div>

      {section?.parts.map((part) => {
        const passage = part.questionGroups
          .map((group) => parseJson<GroupContent>(group.contentJson, {}))
          .find((content) => content.kind === 'passage' && content.blocks?.length)
        const open = openPassage === part.id
        return (
          <article className="review-part" key={part.id}>
            <header className="review-part-header">
              <h3>{part.title}</h3>
              {passage && (
                <button
                  className="review-passage-toggle"
                  onClick={() => setOpenPassage(open ? '' : part.id)}
                  aria-expanded={open}
                >{open ? 'Hide passage' : 'Show passage'}</button>
              )}
            </header>

            {open && passage && (
              <div className="review-passage">
                {passage.title && <h4>{passage.title}</h4>}
                {passage.blocks?.map((block, index) => (
                  block.type === 'heading'
                    ? <h5 key={block.id ?? index}>{block.text}</h5>
                    : <p key={block.id ?? index}>{block.text}</p>
                ))}
              </div>
            )}

            <ol className="review-questions">
              {part.questionGroups.flatMap((group) => group.questions).map((question) => (
                <ReviewRow
                  key={question.id}
                  question={question}
                  value={attempt.answers[question.id]}
                  outcome={byQuestion.get(question.id)?.outcome ?? 'Unanswered'}
                />
              ))}
            </ol>
          </article>
        )
      })}
    </section>
  )
}

function ReviewRow({ question, value, outcome }: { question: Question; value: AnswerValue | undefined; outcome: ReviewOutcome['outcome'] }) {
  const definition = parseJson<Definition>(question.definitionJson, {})
  return (
    <li className={`review-row outcome-${outcome.toLowerCase()}`}>
      <span className="review-number">{question.number}</span>
      <div className="review-body">
        <p className="review-prompt">{definition.prompt}</p>
        <ExamImage image={readImage(question.definitionJson)} className="review-figure" />
        <p className="review-answer">
          <span>Your answer:</span> <strong>{describeAnswer(value, definition) || <em>not answered</em>}</strong>
        </p>
      </div>
      <span className={`review-badge badge-${outcome.toLowerCase()}`}>
        {outcome === 'Correct' && <><Check size={14} aria-hidden="true" />Correct</>}
        {outcome === 'Incorrect' && <><X size={14} aria-hidden="true" />Incorrect</>}
        {outcome === 'Unanswered' && <>Not answered</>}
        {outcome === 'PendingManual' && <><CircleHelp size={14} aria-hidden="true" />Awaiting marking</>}
      </span>
    </li>
  )
}

/** Shows an option's label rather than its bare id so the review reads like the exam did. */
function describeAnswer(value: AnswerValue | undefined, definition: Definition): string {
  const label = (id: string) => {
    const option = definition.options?.find((item) => item.id === id)
    return option ? `${option.id}. ${option.label}` : id
  }

  const list = answerList(value)
  if (list.length > 1) return list.map(label).join('  ·  ')
  const text = answerText(value).trim()
  if (!text) return list.length === 1 ? label(list[0]) : ''
  return definition.options ? label(text) : text
}
