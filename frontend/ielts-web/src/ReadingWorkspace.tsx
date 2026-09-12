import { Flag, FlagOff, Highlighter, StickyNote } from 'lucide-react'
import { useMemo, useRef, useState, type ReactNode } from 'react'
import type { AttemptNote, PassageHighlight } from './annotationsDb'
import type { Part, Question, Section } from './examTypes'
import { parseJson, readImage, answerText, answerList, type AnswerValue } from './examTypes'
import { MatchingGroup, SummaryCompletionGroup, TableCompletionGroup } from './QuestionRenderers'
import { isMatchingGroup, isSummaryCompletionGroup, isTableCompletionGroup, parseNoteCompletion } from './questionGroupKinds'
import { ExamImage } from './ExamImage'
import { QuestionNavBar } from './QuestionNavBar'
import { ResizableSplit } from './ResizableSplit'
import { NotesPanel } from './NotesPanel'
import { NoteCompletionGroup } from './NoteCompletionGroup'

type Option = { id: string; label: string }
type Definition = { prompt?: string; options?: Option[]; blankId?: string; maxSelections?: number }
type PassageBlock = { id?: string; type: 'heading' | 'paragraph'; text: string }

export type HighlightSeed = {
  partId: string
  blockKey: string
  quote: string
  prefix: string
  suffix: string
}

type Props = {
  section: Section
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  disabled: boolean
  highlights: PassageHighlight[]
  notes: AttemptNote[]
  onAnswer: (questionId: string, value: AnswerValue) => void
  onReview: (questionId: string, flagged: boolean) => void
  onCreateHighlight: (seed: HighlightSeed) => void
  onRemoveHighlight: (id: string) => void
  onAddNote: (input: { anchorId: string; anchorLabel: string; text: string }) => void
  onRemoveNote: (id: string) => void
}

export function ReadingWorkspace({ section, answers, reviewFlags, disabled, highlights, notes, onAnswer, onReview, onCreateHighlight, onRemoveHighlight, onAddNote, onRemoveNote }: Props) {
  const [partIndex, setPartIndex] = useState(0)
  const [selectedQuestionId, setSelectedQuestionId] = useState('')
  const [mobilePane, setMobilePane] = useState<'passage' | 'questions'>('passage')
  const [notesOpen, setNotesOpen] = useState(false)
  const questionRefs = useRef<Record<string, HTMLElement | null>>({})
  const part = section.parts[partIndex]
  const questions = getPartQuestions(part)
  const currentQuestionId = questions.some((question) => question.id === selectedQuestionId) ? selectedQuestionId : questions[0]?.id ?? ''

  const questionById = useMemo(() => new Map(section.parts.flatMap((candidate) => getPartQuestions(candidate)).map((question) => [question.id, question])), [section])
  const navGroups = useMemo(() => section.parts.map((candidate) => ({
    id: candidate.id,
    label: `Passage ${candidate.number}`,
    questions: getPartQuestions(candidate).map((question) => ({ id: question.id, number: question.number })),
  })), [section])
  const partHighlights = useMemo(() => highlights.filter((highlight) => highlight.partId === part?.id), [highlights, part?.id])

  function goToQuestion(question: Question) {
    const containingPartIndex = section.parts.findIndex((candidate) => getPartQuestions(candidate).some((item) => item.id === question.id))
    if (containingPartIndex !== partIndex) setPartIndex(containingPartIndex)
    setSelectedQuestionId(question.id)
    setMobilePane('questions')
    window.setTimeout(() => {
      const target = questionRefs.current[question.id]
      target?.scrollIntoView({ block: 'center', behavior: 'smooth' })
      if (target instanceof HTMLInputElement) target.focus({ preventScroll: true })
    }, 0)
  }

  return (
    <>
      <div className="part-tabs-row">
        <div className="part-tabs" role="tablist" aria-label="Reading passages">
          {section.parts.map((candidate, index) => (
            <button key={candidate.id} role="tab" aria-selected={partIndex === index} className={partIndex === index ? 'active' : ''} onClick={() => setPartIndex(index)}>
              Passage {candidate.number}
            </button>
          ))}
        </div>
        <button type="button" className={`notes-toggle${notesOpen ? ' active' : ''}`} onClick={() => setNotesOpen((open) => !open)} aria-pressed={notesOpen}>
          <StickyNote size={15} aria-hidden="true" />
          Notes
          {notes.length > 0 && <span className="notes-count" aria-label={`${notes.length} notes`}>{notes.length}</span>}
        </button>
      </div>
      <div className="mobile-pane-tabs" role="tablist" aria-label="Reading panes">
        <button className={mobilePane === 'passage' ? 'active' : ''} onClick={() => setMobilePane('passage')}>Passage</button>
        <button className={mobilePane === 'questions' ? 'active' : ''} onClick={() => setMobilePane('questions')}>Questions</button>
      </div>
      <div className="reading-workspace">
        <ResizableSplit
          storageKey="ielts-reading-split-ratio"
          ariaLabel="Reading passage and questions"
          left={(
            <Passage
              className={`reading-passage${mobilePane === 'passage' ? ' active' : ''}`}
              part={part}
              highlights={partHighlights}
              disabled={disabled}
              onCreateHighlight={onCreateHighlight}
              onRemoveHighlight={onRemoveHighlight}
            />
          )}
          right={(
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

                const noteBlocks = parseNoteCompletion(group)
                if (noteBlocks) {
                  return <NoteCompletionGroup key={group.id} group={group} blocks={noteBlocks}
                    answers={answers} reviewFlags={reviewFlags} currentQuestionId={currentQuestionId}
                    disabled={disabled} onAnswer={onAnswer} onReview={onReview}
                    onFocusQuestion={setSelectedQuestionId}
                    registerInput={(id, element) => { questionRefs.current[id] = element }} />
                }

                return (
                  <div className="question-group" key={group.id}>
                    <h2>{group.title}</h2>
                    <p className="instructions">{group.instructions}</p>
                    <ExamImage image={readImage(group.contentJson)} className="group-figure" />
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
                        <QuestionInput question={question} value={answers[question.id]} disabled={disabled} onChange={(value) => onAnswer(question.id, value)} />
                      </article>
                    ))}
                  </div>
                )
              })}
            </section>
          )}
        />
        {notesOpen && (
          <NotesPanel
            notes={notes}
            disabled={disabled}
            anchorId={part?.id ?? ''}
            anchorLabel={part?.title ?? 'Passage'}
            onAdd={(text) => onAddNote({ anchorId: part?.id ?? '', anchorLabel: part?.title ?? 'Passage', text })}
            onRemove={onRemoveNote}
            onClose={() => setNotesOpen(false)}
          />
        )}
      </div>
      <QuestionNavBar groups={navGroups} answers={answers} reviewFlags={reviewFlags} currentQuestionId={currentQuestionId} onQuestion={(questionId) => { const question = questionById.get(questionId); if (question) goToQuestion(question) }} />
    </>
  )
}

type PendingHighlight = { top: number; left: number; seed: Omit<HighlightSeed, 'partId'> }

function Passage({ className, part, highlights, disabled, onCreateHighlight, onRemoveHighlight }: {
  className: string
  part?: Part
  highlights: PassageHighlight[]
  disabled: boolean
  onCreateHighlight: (seed: HighlightSeed) => void
  onRemoveHighlight: (id: string) => void
}) {
  const group = part?.questionGroups[0]
  const content = parseJson<{ title?: string; blocks?: PassageBlock[] }>(group?.contentJson ?? '', {})
  const sectionRef = useRef<HTMLElement | null>(null)
  const [pending, setPending] = useState<PendingHighlight | null>(null)

  function handleMouseUp() {
    if (disabled) { setPending(null); return }
    const selection = window.getSelection()
    const section = sectionRef.current
    if (!selection || selection.isCollapsed || selection.rangeCount === 0 || !section) { setPending(null); return }

    const range = selection.getRangeAt(0)
    if (!section.contains(range.commonAncestorContainer)) { setPending(null); return }

    const startElement = range.startContainer.nodeType === Node.TEXT_NODE ? range.startContainer.parentElement : range.startContainer as HTMLElement
    const endElement = range.endContainer.nodeType === Node.TEXT_NODE ? range.endContainer.parentElement : range.endContainer as HTMLElement
    const block = startElement?.closest<HTMLElement>('[data-block-key]') ?? null
    const endBlock = endElement?.closest<HTMLElement>('[data-block-key]') ?? null
    if (!block || !endBlock || block !== endBlock) { setPending(null); return }

    const offsets = getRangeOffsets(block, range)
    const blockText = block.textContent ?? ''
    if (!offsets) { setPending(null); return }

    const quote = blockText.slice(offsets.start, offsets.end).trim()
    if (quote.length < 2) { setPending(null); return }

    const rect = range.getBoundingClientRect()
    const sectionRect = section.getBoundingClientRect()
    const left = Math.min(Math.max(rect.left - sectionRect.left + rect.width / 2, 70), Math.max(section.clientWidth - 70, 70))
    setPending({
      top: Math.max(rect.top - sectionRect.top + section.scrollTop - 6, 30),
      left,
      seed: {
        blockKey: block.dataset.blockKey ?? '',
        quote,
        prefix: blockText.slice(Math.max(0, offsets.start - 24), offsets.start).trimStart(),
        suffix: blockText.slice(offsets.end, offsets.end + 24).trimEnd(),
      },
    })
  }

  function createHighlight() {
    if (!pending || !part) return
    onCreateHighlight({ ...pending.seed, partId: part.id })
    window.getSelection()?.removeAllRanges()
    setPending(null)
  }

  return (
    <section ref={sectionRef} className={className} aria-label={`${part?.title ?? 'Reading'} passage`} onMouseUp={handleMouseUp} onScroll={() => setPending(null)} onKeyDown={(event) => { if (event.key === 'Escape') setPending(null) }}>
      <article className="passage-content">
        <p className="passage-label">{part?.title}</p>
        <h1>{content.title ?? group?.title}</h1>
        <ExamImage image={readImage(group?.contentJson)} className="passage-figure" />
        {content.blocks?.map((block, index) => {
          const blockKey = block.id ?? `block-${index}`
          const blockHighlights = highlights.filter((highlight) => highlight.blockKey === blockKey)
          return block.type === 'heading'
            ? <h2 key={blockKey} data-block-key={blockKey}>{renderMarkedText(block.text, blockHighlights, disabled, onRemoveHighlight)}</h2>
            : <p key={blockKey} data-block-key={blockKey}>{renderMarkedText(block.text, blockHighlights, disabled, onRemoveHighlight)}</p>
        })}
      </article>
      {!disabled && (
        <p className="passage-hint"><Highlighter size={14} aria-hidden="true" /> Select passage text to highlight it.</p>
      )}
      {pending && (
        <div className="highlight-popover" role="toolbar" aria-label="Selected text actions" style={{ top: pending.top, left: pending.left }} onMouseUp={(event) => event.stopPropagation()}>
          <button type="button" onClick={createHighlight}><Highlighter size={14} aria-hidden="true" />Highlight</button>
          <button type="button" onClick={() => setPending(null)}>Close</button>
        </div>
      )}
    </section>
  )
}

function getRangeOffsets(block: Element, range: Range): { start: number; end: number } | null {
  const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT)
  let seen = 0
  let start = -1
  let end = -1
  let node: Node | null
  while ((node = walker.nextNode()) !== null) {
    const length = node.textContent?.length ?? 0
    if (start < 0 && node === range.startContainer) start = seen + range.startOffset
    if (end < 0 && node === range.endContainer) end = seen + range.endOffset
    seen += length
  }
  if (start < 0 || end < 0 || end <= start) return null
  return { start, end }
}

function renderMarkedText(text: string, highlights: PassageHighlight[], disabled: boolean, onRemoveHighlight: (id: string) => void): ReactNode[] {
  if (highlights.length === 0) return [text]

  const ranges: { start: number; end: number; id: string }[] = []
  for (const highlight of highlights) {
    let start = -1
    if (highlight.prefix) {
      const anchored = text.indexOf(highlight.prefix + highlight.quote)
      if (anchored >= 0) start = anchored + highlight.prefix.length
    }
    if (start < 0) start = text.indexOf(highlight.quote)
    if (start < 0) continue
    const end = start + highlight.quote.length
    if (end > text.length) continue
    if (ranges.some((range) => start < range.end && end > range.start)) continue
    ranges.push({ start, end, id: highlight.id })
  }

  if (ranges.length === 0) return [text]
  ranges.sort((left, right) => left.start - right.start)

  const nodes: ReactNode[] = []
  let cursor = 0
  for (const range of ranges) {
    if (range.start > cursor) nodes.push(text.slice(cursor, range.start))
    nodes.push(
      <mark
        key={range.id}
        className="passage-highlight"
        tabIndex={disabled ? undefined : 0}
        role={disabled ? undefined : 'button'}
        aria-label={disabled ? undefined : 'Highlighted text. Activate to remove this highlight.'}
        title={disabled ? undefined : 'Remove this highlight'}
        onClick={() => { if (!disabled) onRemoveHighlight(range.id) }}
        onKeyDown={(event) => {
          if (disabled || (event.key !== 'Enter' && event.key !== ' ')) return
          event.preventDefault()
          onRemoveHighlight(range.id)
        }}
      >
        {text.slice(range.start, range.end)}
      </mark>,
    )
    cursor = range.end
  }
  if (cursor < text.length) nodes.push(text.slice(cursor))
  return nodes
}

export function QuestionInput({ question, value, disabled, onChange }: { question: Question; value: AnswerValue | undefined; disabled: boolean; onChange: (value: AnswerValue) => void }) {
  const definition = parseJson<Definition>(question.definitionJson, {})
  const promptId = `question-${question.id}-prompt`
  const options = question.type === 'TrueFalseNotGiven'
    ? [{ id: 'True', label: 'TRUE' }, { id: 'False', label: 'FALSE' }, { id: 'Not Given', label: 'NOT GIVEN' }]
    : question.type === 'YesNoNotGiven'
      ? [{ id: 'Yes', label: 'YES' }, { id: 'No', label: 'NO' }, { id: 'Not Given', label: 'NOT GIVEN' }]
      : definition.options

  const selected = answerList(value)
  const maxSelections = definition.maxSelections ?? 2
  const atLimit = selected.length >= maxSelections

  function toggle(optionId: string) {
    if (disabled) return
    onChange(selected.includes(optionId)
      ? selected.filter((item) => item !== optionId)
      : atLimit ? selected : [...selected, optionId])
  }

  return (
    <div className="question-body">
      <p id={promptId}>{definition.prompt ?? 'Answer this question.'}</p>
      <ExamImage image={readImage(question.definitionJson)} className="question-figure" />
      {question.type === 'GapFill' ? (
        <label className="gap-answer">
          <span>Answer</span>
          <input value={answerText(value)} onChange={(event) => onChange(event.target.value)} disabled={disabled} aria-describedby={promptId} autoComplete="off" />
        </label>
      ) : question.type === 'MultipleSelect' && options ? (
        <fieldset className="answer-options answer-options-multi" aria-describedby={promptId}>
          <legend className="multi-select-hint">
            Choose {maxSelections === 2 ? 'TWO' : maxSelections} answers
            <span className={selected.length === maxSelections ? 'multi-count complete' : 'multi-count'}>{selected.length} of {maxSelections} selected</span>
          </legend>
          {options.map((option) => {
            const checked = selected.includes(option.id)
            return (
              <label key={option.id} className={checked ? 'option-selected' : undefined}>
                <input
                  type="checkbox"
                  checked={checked}
                  onChange={() => toggle(option.id)}
                  disabled={disabled || (!checked && atLimit)}
                  aria-label={`${option.id}. ${option.label}`}
                />
                <span className="option-letter" aria-hidden="true">{option.id}</span>
                <span>{option.label}</span>
              </label>
            )
          })}
        </fieldset>
      ) : options ? (
        <div className="answer-options" role="radiogroup" aria-labelledby={promptId}>
          {options.map((option) => {
            const checked = answerText(value) === option.id
            return (
              <label key={option.id} className={checked ? 'option-selected' : undefined}>
                <input
                  type="radio"
                  name={`question-${question.id}`}
                  value={option.id}
                  checked={checked}
                  onClick={() => onChange(checked ? '' : option.id)}
                  onKeyDown={(event) => {
                    if (!checked || (event.key !== ' ' && event.key !== 'Enter')) return
                    event.preventDefault()
                    onChange('')
                  }}
                  onChange={() => undefined}
                  disabled={disabled}
                />
                <span className="option-letter" aria-hidden="true">{option.id}</span>
                <span>{option.label}</span>
              </label>
            )
          })}
        </div>
      ) : <p className="unsupported-question">This question type is not available.</p>}
    </div>
  )
}

function getPartQuestions(part: Part | undefined) {
  return part?.questionGroups.flatMap((group) => group.questions) ?? []
}
