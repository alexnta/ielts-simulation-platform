import { Flag, FlagOff, GripVertical, Undo2 } from 'lucide-react'
import { useState } from 'react'
import type { Group, Question } from './examTypes'
import { parseJson, readImage, answerText, type AnswerValue } from './examTypes'
import { ExamImage } from './ExamImage'

type Option = { id: string; label: string }
type TableCell = { text?: string; questionNumber?: number; questionId?: string; blankId?: string }
type TableSkeleton = { rows?: TableCell[][] }
type SummaryDefinition = { blankIndex?: number; wordBank?: string[]; summaryTemplate?: string }
type Definition = { prompt?: string; options?: Option[]; table?: TableSkeleton }

type SharedProps = {
  group: Group
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  onAnswer: (questionId: string, value: AnswerValue) => void
  onReview: (questionId: string, flagged: boolean) => void
}

export function MatchingGroup({ group, answers, reviewFlags, disabled, onAnswer, onReview }: SharedProps) {
  const options = parseJson<Definition>(group.questions[0]?.definitionJson ?? '', {}).options ?? []
  const [activeQuestionId, setActiveQuestionId] = useState('')
  const usedOptionIds = new Set(group.questions.map((question) => answerText(answers[question.id])).filter(Boolean))

  function assign(questionId: string, optionId: string) {
    if (disabled) return
    onAnswer(questionId, optionId)
  }

  function unassign(questionId: string) {
    if (disabled) return
    onAnswer(questionId, '')
  }

  return (
    <div className="question-group matching-group">
      <h2>{group.title}</h2>
      <p className="instructions">{group.instructions}</p>
      <ExamImage image={readImage(group.contentJson)} className="group-figure" />
      <ul className="matching-pool" aria-label="Answer options">
        {options.map((option) => {
          const used = usedOptionIds.has(option.id)
          return (
            <li key={option.id}>
              <button
                type="button"
                className={`matching-chip${used ? ' used' : ''}`}
                draggable={!disabled}
                onDragStart={(event) => event.dataTransfer.setData('text/plain', option.id)}
                onClick={() => { if (activeQuestionId) assign(activeQuestionId, option.id) }}
                disabled={disabled && !used}
                title={used ? 'Already used for a question' : 'Drag to a question or click after selecting a question'}
              >
                <GripVertical size={14} aria-hidden="true" />
                <span className="matching-chip-id">{option.id}</span>
                <span>{option.label}</span>
              </button>
            </li>
          )
        })}
      </ul>
      <ol className="matching-questions">
        {group.questions.map((question) => {
          const definition = parseJson<Definition>(question.definitionJson, {})
          const assigned = answerText(answers[question.id])
          const assignedOption = options.find((option) => option.id === assigned)
          return (
            <li
              key={question.id}
              className={`matching-row${activeQuestionId === question.id ? ' active' : ''}`}
              onDragOver={(event) => { if (!disabled) event.preventDefault() }}
              onDrop={(event) => {
                event.preventDefault()
                const optionId = event.dataTransfer.getData('text/plain')
                const known = options.some((option) => option.id === optionId)
                if (known) assign(question.id, optionId)
              }}
            >
              <span className="question-number">{question.number}</span>
              <button
                type="button"
                className="matching-row-select"
                onClick={() => setActiveQuestionId(question.id)}
                aria-pressed={activeQuestionId === question.id}
              >
                <span className="matching-prompt">{definition.prompt}</span>
              </button>
              <label className="matching-answer">
                <span className="sr-only">Assigned answer for question {question.number}</span>
                <select
                  value={assigned}
                  onChange={(event) => assign(question.id, event.target.value)}
                  onFocus={() => setActiveQuestionId(question.id)}
                  disabled={disabled}
                  aria-label={`Question ${question.number} answer`}
                >
                  <option value="">Not assigned</option>
                  {options.map((option) => (
                    <option key={option.id} value={option.id}>{option.id}. {option.label}</option>
                  ))}
                </select>
              </label>
              <button type="button" className="matching-unassign" onClick={() => unassign(question.id)} disabled={disabled || !assigned} title="Clear this answer" aria-label={`Clear answer for question ${question.number}`}>
                <Undo2 size={15} aria-hidden="true" />
              </button>
              {assignedOption && <span className="matching-assigned-label">{assignedOption.label}</span>}
              <button
                type="button"
                className={`flag-button${reviewFlags[question.id] ? ' flagged' : ''}`}
                onClick={() => onReview(question.id, !reviewFlags[question.id])}
                aria-pressed={Boolean(reviewFlags[question.id])}
                title={reviewFlags[question.id] ? 'Remove review flag' : 'Mark for review'}
              >
                {reviewFlags[question.id] ? <FlagOff size={17} aria-hidden="true" /> : <Flag size={17} aria-hidden="true" />}
              </button>
            </li>
          )
        })}
      </ol>
    </div>
  )
}

export function TableCompletionGroup({ group, answers, reviewFlags, disabled, onAnswer, onReview }: SharedProps) {
  const skeleton = parseJson<Definition>(group.questions[0]?.definitionJson ?? '', {}).table
  const questionsByNumber = new Map(group.questions.map((question) => [question.number, question]))
  const rows = skeleton?.rows ?? []
  const headerRowCount = countLeadingFixedRows(rows)

  return (
    <div className="question-group table-group">
      <h2>{group.title}</h2>
      <p className="instructions">{group.instructions}</p>
      <ExamImage image={readImage(group.contentJson)} className="group-figure" />
      <table className="completion-table">
        <tbody>
          {rows.map((row, rowIndex) => {
            const isHeader = rowIndex < headerRowCount
            return (
              <tr key={rowIndex} className={isHeader ? 'table-header-row' : ''}>
                {row.map((cell, cellIndex) => {
                  const question = cell.questionNumber !== undefined ? questionsByNumber.get(cell.questionNumber) : undefined
                  if (!question) {
                    return <td key={cellIndex}>{cell.text}</td>
                  }

                  return (
                    <td key={cellIndex} className="table-blank-cell">
                      {cell.text && <span className="cell-prefix">{cell.text}</span>}
                      <span className="cell-input">
                        <input
                          value={answerText(answers[question.id])}
                          onChange={(event) => onAnswer(question.id, event.target.value)}
                          disabled={disabled}
                          autoComplete="off"
                          aria-label={`Question ${question.number} answer${cell.text ? ` (${cell.text})` : ''}`}
                        />
                        <span className="question-number" aria-hidden="true">{question.number}</span>
                        <button
                          type="button"
                          className={`flag-button${reviewFlags[question.id] ? ' flagged' : ''}`}
                          onClick={() => onReview(question.id, !reviewFlags[question.id])}
                          aria-pressed={Boolean(reviewFlags[question.id])}
                          title={reviewFlags[question.id] ? 'Remove review flag' : 'Mark for review'}
                        >
                          {reviewFlags[question.id] ? <FlagOff size={14} aria-hidden="true" /> : <Flag size={14} aria-hidden="true" />}
                        </button>
                      </span>
                    </td>
                  )
                })}
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

export function SummaryCompletionGroup({ group, answers, reviewFlags, disabled, onAnswer, onReview }: SharedProps) {
  const first = group.questions[0]
  const firstDefinition = parseJson<SummaryDefinition>(first?.definitionJson ?? '', {})
  const template = firstDefinition.summaryTemplate ?? ''
  const wordBank = firstDefinition.wordBank ?? []
  const questionsByIndex = new Map<number, Question>()
  for (const question of group.questions) {
    const definition = parseJson<SummaryDefinition>(question.definitionJson, {})
    if (definition.blankIndex !== undefined) questionsByIndex.set(definition.blankIndex, question)
  }

  const segments = template.split(/\{\{gap[^}]*\}\}/g)
  return (
    <div className="question-group summary-group">
      <h2>{group.title}</h2>
      <p className="instructions">{group.instructions}</p>
      <ExamImage image={readImage(group.contentJson)} className="group-figure" />
      <ul className="matching-pool summary-bank" aria-label="Word box">
        {wordBank.map((word) => <li key={word} className="word-chip">{word}</li>)}
      </ul>
      <p className="summary-template">
        {segments.map((segment, index) => (
          <span key={index}>
            {segment}
            {index < segments.length - 1 && (() => {
              const question = questionsByIndex.get(index)
              if (!question) return <span className="summary-gap-missing">_____</span>
              return (
                <span className="summary-blank">
                  <select
                    value={answerText(answers[question.id])}
                    onChange={(event) => onAnswer(question.id, event.target.value)}
                    disabled={disabled}
                    aria-label={`Blank ${question.number}`}
                  >
                    <option value="">{question.number} - choose a word</option>
                    {wordBank.map((word) => <option key={word} value={word}>{word}</option>)}
                  </select>
                  <button
                    type="button"
                    className={`flag-button${reviewFlags[question.id] ? ' flagged' : ''}`}
                    onClick={() => onReview(question.id, !reviewFlags[question.id])}
                    aria-pressed={Boolean(reviewFlags[question.id])}
                    title={reviewFlags[question.id] ? 'Remove review flag' : 'Mark for review'}
                  >
                    {reviewFlags[question.id] ? <FlagOff size={14} aria-hidden="true" /> : <Flag size={14} aria-hidden="true" />}
                  </button>
                </span>
              )
            })()}
            </span>
        ))}
      </p>
    </div>
  )
}

function countLeadingFixedRows(rows: TableCell[][]) {
  let count = 0
  for (const row of rows) {
    if (row.some((cell) => cell.questionNumber !== undefined)) break
    count++
  }

  return count
}
