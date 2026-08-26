import { Flag, FlagOff, RotateCcw, Save, Send } from 'lucide-react'
import { useRef, useState } from 'react'
import type { Part, Question, Section } from './examTypes'
import { parseJson } from './examTypes'
import { MatchingGroup, SummaryCompletionGroup, TableCompletionGroup } from './QuestionRenderers'
import { isMatchingGroup, isSummaryCompletionGroup, isTableCompletionGroup } from './questionGroupKinds'

type Option = { id: string; label: string }
type Definition = { prompt?: string; options?: Option[]; blankId?: string }
type PassageBlock = { id?: string; type: 'heading' | 'paragraph'; text: string }

type Props = {
  section: Section
  answers: Record<string, string>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  secondsLeft: number
  connectionState: string
  saveStatus: string
  busy: boolean
  onAnswer: (questionId: string, value: string) => void
  onReview: (questionId: string, flagged: boolean) => void
  onSave: () => void
  onSubmit: () => void
}

export function ReadingWorkspace({ section, answers, reviewFlags, disabled, secondsLeft, connectionState, saveStatus, busy, onAnswer, onReview, onSave, onSubmit }: Props) {
  const [partIndex, setPartIndex] = useState(0)
  const [selectedQuestionId, setSelectedQuestionId] = useState('')
  const [mobilePane, setMobilePane] = useState<'passage' | 'questions'>('passage')
  const [navigatorOpen, setNavigatorOpen] = useState(false)
  const questionRefs = useRef<Record<string, HTMLElement | null>>({})
  const part = section.parts[partIndex]
  const questions = getPartQuestions(part)
  const currentQuestionId = questions.some((question) => question.id === selectedQuestionId) ? selectedQuestionId : questions[0]?.id ?? ''

  function goToQuestion(question: Question) {
    const containingPartIndex = section.parts.findIndex((candidate) => getPartQuestions(candidate).some((item) => item.id === question.id))
    if (containingPartIndex !== partIndex) setPartIndex(containingPartIndex)
    setSelectedQuestionId(question.id)
    setMobilePane('questions')
    window.setTimeout(() => questionRefs.current[question.id]?.scrollIntoView({ block: 'center', behavior: 'smooth' }), 0)
  }

  return (
    <>
      <div className="part-tabs" role="tablist" aria-label="Reading passages">
        {section.parts.map((candidate, index) => (
          <button key={candidate.id} role="tab" aria-selected={partIndex === index} className={partIndex === index ? 'active' : ''} onClick={() => setPartIndex(index)}>
            Passage {candidate.number}
          </button>
        ))}
      </div>
      <div className="mobile-pane-tabs" role="tablist" aria-label="Reading panes">
        <button className={mobilePane === 'passage' ? 'active' : ''} onClick={() => setMobilePane('passage')}>Passage</button>
        <button className={mobilePane === 'questions' ? 'active' : ''} onClick={() => setMobilePane('questions')}>Questions</button>
      </div>
      <div className="reading-workspace">
      <div className="reading-layout">
        <section className={`reading-passage${mobilePane === 'passage' ? ' active' : ''}`} aria-label={`${part?.title ?? 'Reading'} passage`}>
          <Passage part={part} />
        </section>
        <section className={`reading-questions${mobilePane === 'questions' ? ' active' : ''}`} aria-label="Reading questions">
          {part?.questionGroups.map((group) => {
            if (isTableCompletionGroup(group)) {
              return <TableCompletionGroup key={group.id} group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
            }

            if (isMatchingGroup(group)) {
              return <MatchingGroup key={group.id} group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
            }

            if (isSummaryCompletionGroup(group)) {
              return <SummaryCompletionGroup key={group.id} group={group} answers={answers} reviewFlags={reviewFlags} disabled={disabled} onAnswer={onAnswer} onReview={onReview} />
            }

            return (
              <div className="question-group" key={group.id}>
                <h2>{group.title}</h2>
                <p className="instructions">{group.instructions}</p>
                {group.questions.map((question) => (
                  <article
                    key={question.id}
                    ref={(element) => { questionRefs.current[question.id] = element }}
                    className={`reading-question${currentQuestionId === question.id ? ' current' : ''}`}
                    onFocusCapture={() => setSelectedQuestionId(question.id)}
                  >
                    <div className="question-heading">
                      <span className="question-number">{question.number}</span>
                      <button className={`flag-button${reviewFlags[question.id] ? ' flagged' : ''}`} onClick={() => onReview(question.id, !reviewFlags[question.id])} title={reviewFlags[question.id] ? 'Remove review flag' : 'Mark for review'} aria-pressed={Boolean(reviewFlags[question.id])}>
                        {reviewFlags[question.id] ? <FlagOff size={17} aria-hidden="true" /> : <Flag size={17} aria-hidden="true" />}
                        {reviewFlags[question.id] ? 'Flagged' : 'Review'}
                      </button>
                    </div>
                    <QuestionInput question={question} value={answers[question.id] ?? ''} disabled={disabled} onChange={(value) => onAnswer(question.id, value)} />
                  </article>
                ))}
              </div>
            )
          })}
        </section>
      </div>
      <aside className="reading-sidebar" aria-label="Reading test navigation">
        <SidebarContent section={section} answers={answers} reviewFlags={reviewFlags} currentQuestionId={currentQuestionId} secondsLeft={secondsLeft} connectionState={connectionState} saveStatus={saveStatus} busy={busy} disabled={disabled} onQuestion={goToQuestion} onSave={onSave} onSubmit={onSubmit} />
      </aside>
      </div>
      <button className="mobile-navigator-toggle" onClick={() => setNavigatorOpen(true)}><Flag size={16} aria-hidden="true" />Questions and review</button>
      {navigatorOpen && <div className="navigator-backdrop" onMouseDown={() => setNavigatorOpen(false)}><aside className="mobile-navigator" aria-label="Reading test navigation" onMouseDown={(event) => event.stopPropagation()}><SidebarContent section={section} answers={answers} reviewFlags={reviewFlags} currentQuestionId={currentQuestionId} secondsLeft={secondsLeft} connectionState={connectionState} saveStatus={saveStatus} busy={busy} disabled={disabled} onQuestion={(question) => { goToQuestion(question); setNavigatorOpen(false) }} onSave={onSave} onSubmit={onSubmit} /></aside></div>}
    </>
  )
}

function SidebarContent({ section, answers, reviewFlags, currentQuestionId, secondsLeft, connectionState, saveStatus, busy, disabled, onQuestion, onSave, onSubmit }: Omit<Props, 'onAnswer' | 'onReview'> & { currentQuestionId: string; onQuestion: (question: Question) => void }) {
  return <>
    <div className="sidebar-timer"><span>Time remaining</span><strong>{formatTime(secondsLeft)}</strong></div>
    {!disabled && <button className="sidebar-submit" onClick={onSubmit}><Send size={16} aria-hidden="true" />Submit test</button>}
    <div className="sidebar-save"><span>Connection: {connectionState}</span><span role="status">Autosave: {saveStatus}</span>{!disabled && <button onClick={onSave} disabled={busy}><Save size={15} aria-hidden="true" />Save / restore</button>}<p><RotateCcw size={14} aria-hidden="true" /> Pending local changes are restored when you reconnect.</p></div>
    <p className="sidebar-review-note"><Flag size={15} aria-hidden="true" /> Use the Review control on a question to flag it for later.</p>
    <div className="sidebar-parts">
      {section.parts.map((part) => <section key={part.id}><h2>Passage {part.number}</h2><nav className="question-palette" aria-label={`Passage ${part.number} questions`}>{getPartQuestions(part).map((question) => {
        const answered = Boolean(answers[question.id]?.trim())
        const flagged = Boolean(reviewFlags[question.id])
        return <button key={question.id} className={`${currentQuestionId === question.id ? 'current ' : ''}${answered ? 'answered ' : ''}${flagged ? 'flagged' : ''}`} onClick={() => onQuestion(question)} aria-label={`Question ${question.number}, ${answered ? 'answered' : 'not answered'}${flagged ? ', marked for review' : ''}`}>{question.number}{flagged && <Flag size={10} aria-hidden="true" />}</button>
      })}</nav></section>)}
    </div>
  </>
}

function Passage({ part }: { part?: Part }) {
  const group = part?.questionGroups[0]
  const content = parseJson<{ title?: string; blocks?: PassageBlock[] }>(group?.contentJson ?? '', {})
  return (
    <article className="passage-content">
      <p className="passage-label">{part?.title}</p>
      <h1>{content.title ?? group?.title}</h1>
      {content.blocks?.map((block, index) => block.type === 'heading'
        ? <h2 key={block.id ?? index}>{block.text}</h2>
        : <p key={block.id ?? index}>{block.text}</p>)}
    </article>
  )
}

export function QuestionInput({ question, value, disabled, onChange }: { question: Question; value: string; disabled: boolean; onChange: (value: string) => void }) {
  const definition = parseJson<Definition>(question.definitionJson, {})
  const promptId = `question-${question.id}-prompt`
  const options = question.type === 'TrueFalseNotGiven'
    ? [{ id: 'True', label: 'TRUE' }, { id: 'False', label: 'FALSE' }, { id: 'Not Given', label: 'NOT GIVEN' }]
    : question.type === 'YesNoNotGiven'
      ? [{ id: 'Yes', label: 'YES' }, { id: 'No', label: 'NO' }, { id: 'Not Given', label: 'NOT GIVEN' }]
      : definition.options

  return (
    <div className="question-body">
      <p id={promptId}>{definition.prompt ?? 'Answer this question.'}</p>
      {question.type === 'GapFill' ? (
        <label className="gap-answer">
          <span>Answer</span>
          <input value={value} onChange={(event) => onChange(event.target.value)} disabled={disabled} aria-describedby={promptId} autoComplete="off" />
        </label>
      ) : options ? (
        <div className="answer-options" role="radiogroup" aria-labelledby={promptId}>
          {options.map((option) => (
            <label key={option.id}>
              <input type="radio" name={`question-${question.id}`} value={option.id} checked={value === option.id} onChange={() => onChange(option.id)} disabled={disabled} />
              <span>{option.label}</span>
            </label>
          ))}
        </div>
      ) : <p className="unsupported-question">This question type is not available.</p>}
    </div>
  )
}

function getPartQuestions(part: Part | undefined) {
  return part?.questionGroups.flatMap((group) => group.questions) ?? []
}

function formatTime(seconds: number) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
