import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch } from './api'
import type { SourceExam } from './sourceFormat'
import { createEmptySourceExam } from './sourceFormat'

type ImportOutcome = { outcome: string; code: string; questionCount: number; examId: string; examVersionId: string }

export function ImportPage() {
  const navigate = useNavigate()
  const [mode, setMode] = useState<'file' | 'manual'>('file')
  const [examCode, setExamCode] = useState('')
  const [examName, setExamName] = useState('')
  const [fileJson, setFileJson] = useState('')
  const [manual, setManual] = useState<SourceExam>(createEmptySourceExam())
  const [message, setMessage] = useState('')
  const [errors, setErrors] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const fileInput = useRef<HTMLInputElement>(null)

  async function onFile(event: React.ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    setErrors([])
    setMessage('')
    if (!file) { setFileJson(''); return }
    const text = await file.text()
    setFileJson(text)
    try {
      const parsed = JSON.parse(text) as SourceExam
      setExamCode((current) => current || parsed.id || '')
      setExamName((current) => current || parsed.title || '')
      setMessage(`Read "${file.name}" (${parsed.passages?.length ?? 0} passages).`)
    } catch {
      setMessage(`Read "${file.name}" but it is not valid JSON.`)
    }
  }

  async function submit(sourceJson: string) {
    setBusy(true)
    setErrors([])
    setMessage('')
    try {
      const response = await adminFetch('/api/admin/catalog/imports', {
        method: 'POST',
        body: JSON.stringify({
          ...(examCode ? { examCode } : {}),
          ...(examName ? { examName } : {}),
          sourceJson,
        }),
      })
      const result = await response.json() as ImportOutcome & { error?: string }
      if (!response.ok) { setErrors([result.error ?? `Import failed (${response.status}).`]); return }
      if (result.outcome === 'Duplicate') {
        setMessage(`Exam "${result.code}" already exists (draft) — opening it to edit answer keys.`)
        setTimeout(() => { navigate(`/admin/exams/${result.examId}/versions/${result.examVersionId}`) }, 800)
        return
      }
      setMessage(`Imported "${result.code}" (${result.questionCount} questions) as a draft.`)
      setTimeout(() => { navigate(`/admin/exams/${result.examId}/versions/${result.examVersionId}`) }, 800)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate('/admin/login'); return }
      setErrors(['Cannot reach the server.'])
    } finally {
      setBusy(false)
    }
  }

  function submitFile() {
    if (!fileJson.trim()) { setErrors(['Choose a JSON file first.']); return }
    void submit(fileJson)
  }

  function submitManual() {
    const problems = validateSource(manual)
    if (problems.length > 0) { setErrors(problems); return }
    void submit(JSON.stringify(manual, null, 2))
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div><p className="section-eyebrow">Content import</p><h1>Import exam</h1></div>
        <div className="admin-toolbar-actions"><Link to="/admin" role="button">Back to exam list</Link></div>
      </div>
      <div className="admin-tabs" role="tablist" aria-label="Import method">
        <button role="tab" aria-selected={mode === 'file'} className={mode === 'file' ? 'active' : ''} onClick={() => setMode('file')}>Upload JSON file</button>
        <button role="tab" aria-selected={mode === 'manual'} className={mode === 'manual' ? 'active' : ''} onClick={() => setMode('manual')}>Manual entry</button>
      </div>
      <div className="admin-import-form">
        <div className="admin-field-row">
          <div className="admin-field"><label htmlFor="import-code">Exam code (optional)</label><input id="import-code" value={examCode} onChange={(event) => setExamCode(event.target.value)} placeholder="Defaults to the source id" /></div>
          <div className="admin-field"><label htmlFor="import-name">Exam name (optional)</label><input id="import-name" value={examName} onChange={(event) => setExamName(event.target.value)} placeholder="Defaults to the source title" /></div>
        </div>
        {mode === 'file' ? (
          <>
            <div className="admin-field">
              <label htmlFor="import-file">Exam JSON file (dataset format)</label>
              <input id="import-file" ref={fileInput} type="file" accept=".json,application/json" onChange={(event) => void onFile(event)} />
            </div>
            <p className="admin-hint">Imported exams start as <strong>Draft</strong>: edit the answer keys and publish to make the exam available to candidates.</p>
            <button className="admin-primary" onClick={submitFile} disabled={busy || !fileJson}>{busy ? 'Importing...' : 'Import exam'}</button>
          </>
        ) : (
          <ManualExamForm source={manual} onChange={setManual} onSubmit={submitManual} busy={busy} />
        )}
        {message && <p className="admin-success" role="status">{message}</p>}
        {errors.length > 0 && (
          <ul className="admin-error-list" role="alert">
            {errors.map((error) => <li key={error}>{error}</li>)}
          </ul>
        )}
      </div>
    </section>
  )
}

function ManualExamForm({ source, onChange, onSubmit, busy }: { source: SourceExam; onChange: (next: SourceExam) => void; onSubmit: () => void; busy: boolean }) {
  return (
    <div className="admin-manual">
      <div className="admin-field-row">
        <div className="admin-field"><label htmlFor="manual-id">Source id</label><input id="manual-id" value={source.id} onChange={(event) => onChange({ ...source, id: event.target.value })} /></div>
        <div className="admin-field"><label htmlFor="manual-title">Exam title</label><input id="manual-title" value={source.title} onChange={(event) => onChange({ ...source, title: event.target.value })} /></div>
      </div>
      {source.passages.map((passage, passageIndex) => (
        <fieldset key={`passage-${passageIndex}`} className="admin-passage">
          <legend>Passage {passageIndex + 1}</legend>
          <div className="admin-field-row">
            <div className="admin-field"><label htmlFor={`passage-title-${passageIndex}`}>Passage title</label><input id={`passage-title-${passageIndex}`} value={passage.title} onChange={(event) => updatePassage(onChange, source, passageIndex, { title: event.target.value })} /></div>
          </div>
          <div className="admin-field">
            <label htmlFor={`passage-content-${passageIndex}`}>Passage content (separate paragraphs with a blank line)</label>
            <textarea id={`passage-content-${passageIndex}`} rows={6} value={passage.content} onChange={(event) => updatePassage(onChange, source, passageIndex, { content: event.target.value })} />
          </div>
          {passage.question_groups.map((group, groupIndex) => (
            <fieldset key={`group-${passageIndex}-${groupIndex}`} className="admin-group">
              <legend>Question group {groupIndex + 1}</legend>
              <div className="admin-field-row">
                <div className="admin-field">
                  <label htmlFor={`group-type-${passageIndex}-${groupIndex}`}>Question type</label>
                  <select id={`group-type-${passageIndex}-${groupIndex}`} value={group.question_type} onChange={(event) => updateGroup(onChange, source, passageIndex, groupIndex, { question_type: event.target.value })}>
                    <option value="true-false-not-given">True/False/Not Given</option>
                    <option value="yes-no-not-given">Yes/No/Not Given</option>
                    <option value="multiple-choice">Multiple Choice</option>
                    <option value="short-answer">Short Answer</option>
                    <option value="summary-completion">Summary Completion</option>
                    <option value="table-completion">Table Completion</option>
                    <option value="matching-headings">Matching Headings</option>
                    <option value="matching-information">Matching Information</option>
                    <option value="matching-sentence-endings">Matching Sentence Endings</option>
                  </select>
                </div>
                <div className="admin-field"><label htmlFor={`group-instructions-${passageIndex}-${groupIndex}`}>Instructions</label><input id={`group-instructions-${passageIndex}-${groupIndex}`} value={group.instructions} onChange={(event) => updateGroup(onChange, source, passageIndex, groupIndex, { instructions: event.target.value })} /></div>
              </div>
              {group.questions.map((question, questionIndex) => (
                <div key={`question-${passageIndex}-${groupIndex}-${questionIndex}`} className="admin-question">
                  <div className="admin-field">
                    <label htmlFor={`question-text-${passageIndex}-${groupIndex}-${questionIndex}`}>Question {questionIndex + 1}</label>
                    <input id={`question-text-${passageIndex}-${groupIndex}-${questionIndex}`} value={question.text ?? ''} onChange={(event) => updateQuestion(onChange, source, passageIndex, groupIndex, questionIndex, { text: event.target.value })} placeholder="Question text" />
                  </div>
                  <div className="admin-field">
                    <label htmlFor={`question-answer-${passageIndex}-${groupIndex}-${questionIndex}`}>Answer(s) (separate multiple answers with ;)</label>
                    <input id={`question-answer-${passageIndex}-${groupIndex}-${questionIndex}`} value={(question.accepted_answers ?? []).join('; ')} onChange={(event) => updateQuestion(onChange, source, passageIndex, groupIndex, questionIndex, { accepted_answers: event.target.value.split(';').map((item) => item.trim()).filter(Boolean) })} placeholder="e.g. True" />
                  </div>
                  {(group.question_type === 'multiple-choice') && (
                    <div className="admin-field">
                      <label htmlFor={`question-options-${passageIndex}-${groupIndex}-${questionIndex}`}>Options (one option per line)</label>
                      <textarea id={`question-options-${passageIndex}-${groupIndex}-${questionIndex}`} rows={3} value={(question.options ?? []).map((option) => option.text).join('\n')} onChange={(event) => updateQuestion(onChange, source, passageIndex, groupIndex, questionIndex, { options: event.target.value.split('\n').map((text, index) => ({ id: `option-${index + 1}`, text: text.trim() })).filter((option) => option.text) })} />
                    </div>
                  )}
                </div>
              ))}
              <div className="admin-row-actions">
                <button onClick={() => addQuestion(onChange, source, passageIndex, groupIndex)}>Add question</button>
                <button className="admin-danger" onClick={() => removeQuestion(onChange, source, passageIndex, groupIndex)}>Remove last question</button>
              </div>
            </fieldset>
          ))}
          <div className="admin-row-actions">
            <button onClick={() => addGroup(onChange, source, passageIndex)}>Add question group</button>
            <button onClick={() => addPassage(onChange, source)}>Add passage</button>
            <button className="admin-danger" onClick={() => onChange({ ...source, passages: source.passages.slice(0, -1) })} disabled={source.passages.length <= 1}>Remove last passage</button>
          </div>
        </fieldset>
      ))}
      <button className="admin-primary" onClick={onSubmit} disabled={busy}>{busy ? 'Importing...' : 'Import manually entered exam'}</button>
    </div>
  )
}

function updatePassage(setSource: (next: SourceExam) => void, source: SourceExam, index: number, patch: Partial<SourceExam['passages'][number]>) {
  const passages = source.passages.map((passage, i) => i === index ? { ...passage, ...patch } : passage)
  setSource({ ...source, passages })
}

function updateGroup(setSource: (next: SourceExam) => void, source: SourceExam, passageIndex: number, groupIndex: number, patch: Partial<SourceExam['passages'][number]['question_groups'][number]>) {
  const passages = source.passages.map((passage, i) => i === passageIndex
    ? { ...passage, question_groups: passage.question_groups.map((group, j) => j === groupIndex ? { ...group, ...patch } : group) }
    : passage)
  setSource({ ...source, passages })
}

function updateQuestion(setSource: (next: SourceExam) => void, source: SourceExam, passageIndex: number, groupIndex: number, questionIndex: number, patch: Partial<SourceExam['passages'][number]['question_groups'][number]['questions'][number]>) {
  const passages = source.passages.map((passage, i) => i === passageIndex
    ? { ...passage, question_groups: passage.question_groups.map((group, j) => j === groupIndex
      ? { ...group, questions: group.questions.map((question, k) => k === questionIndex ? { ...question, ...patch } : question) }
      : group) }
    : passage)
  setSource({ ...source, passages })
}

function addQuestion(setSource: (next: SourceExam) => void, source: SourceExam, passageIndex: number, groupIndex: number) {
  const passages = source.passages.map((passage, i) => i === passageIndex
    ? { ...passage, question_groups: passage.question_groups.map((group, j) => j === groupIndex
      ? { ...group, questions: [...group.questions, { id: `q-${Date.now()}-${passageIndex}${groupIndex}${group.questions.length}`, question_order: group.questions.length + 1, text: '', accepted_answers: [] }] }
      : group) }
    : passage)
  setSource({ ...source, passages })
}

function removeQuestion(setSource: (next: SourceExam) => void, source: SourceExam, passageIndex: number, groupIndex: number) {
  const passages = source.passages.map((passage, i) => i === passageIndex
    ? { ...passage, question_groups: passage.question_groups.map((group, j) => j === groupIndex
      ? { ...group, questions: group.questions.slice(0, -1) }
      : group) }
    : passage)
  setSource({ ...source, passages })
}

function addGroup(setSource: (next: SourceExam) => void, source: SourceExam, passageIndex: number) {
  const passages = source.passages.map((passage, i) => i === passageIndex
    ? { ...passage, question_groups: [...passage.question_groups, { id: `group-${Date.now()}-${passageIndex}${passage.question_groups.length}`, group_order: passage.question_groups.length + 1, question_type: 'true-false-not-given', instructions: '', questions: [] }] }
    : passage)
  setSource({ ...source, passages })
}

function addPassage(setSource: (next: SourceExam) => void, source: SourceExam) {
  setSource({ ...source, passages: [...source.passages, { id: `passage-${Date.now()}-${source.passages.length}`, passage_number: source.passages.length + 1, title: '', content: '', question_groups: [] }] })
}

function validateSource(source: SourceExam) {
  const errors: string[] = []
  if (!source.id.trim()) errors.push('Source id is required.')
  if (!source.title.trim()) errors.push('Exam title is required.')
  if (source.passages.length === 0) errors.push('At least one passage is required.')
  for (const [passageIndex, passage] of source.passages.entries()) {
    if (!passage.title.trim()) errors.push(`Passage ${passageIndex + 1}: title is required.`)
    if (!passage.content.trim()) errors.push(`Passage ${passageIndex + 1}: content is required.`)
    if (passage.question_groups.length === 0) errors.push(`Passage ${passageIndex + 1}: at least one question group is required.`)
    for (const [groupIndex, group] of passage.question_groups.entries()) {
      if (!group.instructions.trim()) errors.push(`Passage ${passageIndex + 1}, group ${groupIndex + 1}: instructions are required.`)
      if (group.questions.length === 0) errors.push(`Passage ${passageIndex + 1}, group ${groupIndex + 1}: at least one question is required.`)
      for (const [questionIndex, question] of group.questions.entries()) {
        if (!question.text?.trim()) errors.push(`Passage ${passageIndex + 1}, group ${groupIndex + 1}, question ${questionIndex + 1}: question text is required.`)
        if ((question.accepted_answers ?? []).length === 0) errors.push(`Passage ${passageIndex + 1}, group ${groupIndex + 1}, question ${questionIndex + 1}: answer is required.`)
      }
    }
  }
  return errors
}
