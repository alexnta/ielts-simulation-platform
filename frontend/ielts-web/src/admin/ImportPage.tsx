import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { AdminUnauthorizedError, adminFetch } from './api'
import { MediaUploadField } from './MediaUploadField'
import type {
  SourceExam,
  SourceGroup,
  SourceListeningPart,
  SourcePassage,
  SourceSection,
  SourceSkill,
  SourceImage,
  SourceWritingTask,
} from './sourceFormat'
import {
  createEmptyListeningPart,
  createEmptyPassage,
  createEmptySection,
  createEmptySourceExam,
  createEmptyWritingTask,
  validateSource,
} from './sourceFormat'

export type ImportOutcome = { outcome: string; code: string; questionCount: number; versionNumber: number; examId: string; examVersionId: string }

export type ImportDraftRevision = string | number | null

export type ImportDraftSource = { sourceJson?: string; revision?: ImportDraftRevision; error?: string }

export type ImportCreateDraftRequest = {
  examCode?: string
  examName?: string
  sourceJson: string
}

export type ImportPageAdapter = {
  loadDraft: (examId: string, versionId: string) => Promise<ImportDraftSource>
  saveDraft: (examId: string, versionId: string, sourceJson: string, expectedRevision?: ImportDraftRevision) => Promise<ImportOutcome & { revision?: ImportDraftRevision; error?: string }>
  createDraft: (request: ImportCreateDraftRequest) => Promise<ImportOutcome & { error?: string }>
}

const adminImportAdapter: ImportPageAdapter = {
  async loadDraft(examId, versionId) {
    const response = await adminFetch(
      `/api/admin/catalog/exams/${examId}/versions/${versionId}/source`)
    const body = await response.json() as ImportDraftSource
    if (!response.ok) throw Object.assign(new Error(body.error ?? `The draft could not be loaded (${response.status}).`), { body })
    return body
  },
  async saveDraft(examId, versionId, sourceJson, expectedRevision) {
    const response = await adminFetch(
      `/api/admin/catalog/exams/${examId}/versions/${versionId}/source`,
      { method: 'PUT', body: JSON.stringify({ sourceJson, ...(expectedRevision !== undefined ? { expectedRevision } : {}) }) })
    const body = await response.json() as ImportOutcome & { revision?: ImportDraftRevision; error?: string }
    if (!response.ok) throw Object.assign(new Error(body.error ?? `Save failed (${response.status}).`), { body })
    return body
  },
  async createDraft(request) {
    const response = await adminFetch('/api/admin/catalog/imports', {
      method: 'POST',
      body: JSON.stringify(request),
    })
    const body = await response.json() as ImportOutcome & { error?: string }
    if (!response.ok) throw Object.assign(new Error(body.error ?? `Import failed (${response.status}).`), { body })
    return body
  },
}

const skills: SourceSkill[] = ['Reading', 'Writing', 'Listening']

const questionTypes = [
  ['true-false-not-given', 'True/False/Not Given'],
  ['yes-no-not-given', 'Yes/No/Not Given'],
  ['multiple-choice', 'Multiple Choice'],
  ['multiple-select', 'Multiple Select (choose TWO or more)'],
  ['short-answer', 'Short Answer / Gap Fill'],
  ['summary-completion', 'Summary Completion (word bank)'],
  ['table-completion', 'Table Completion'],
  ['matching-headings', 'Matching Headings'],
  ['matching-information', 'Matching Information'],
  ['matching-sentence-endings', 'Matching Sentence Endings'],
] as const

export function ImportPage({
  adapter = adminImportAdapter,
  returnPath = '/admin',
  loginPath = '/admin/login',
  mediaUploadsEnabled = true,
}: {
  adapter?: ImportPageAdapter
  returnPath?: string
  loginPath?: string
  mediaUploadsEnabled?: boolean
}) {
  const navigate = useNavigate()
  // With ids in the route this is the editor for an existing draft rather than
  // the form for a new exam. The difference is where it saves to.
  const { examId, versionId } = useParams()
  const editing = Boolean(examId && versionId)
  const [mode, setMode] = useState<'file' | 'manual'>(editing ? 'manual' : 'file')
  const [loadError, setLoadError] = useState('')
  const [loading, setLoading] = useState(editing)
  const [examCode, setExamCode] = useState('')
  const [examName, setExamName] = useState('')
  const [fileJson, setFileJson] = useState('')
  const [manual, setManual] = useState<SourceExam>(() => createEmptySourceExam('Reading'))
  const [draftRevision, setDraftRevision] = useState<ImportDraftRevision>(null)
  const [message, setMessage] = useState('')
  const [errors, setErrors] = useState<string[]>([])
  const [busy, setBusy] = useState(false)
  const fileInput = useRef<HTMLInputElement>(null)
  const loadDraftFromEffect = useEffectEvent(loadDraft)

  useEffect(() => { void loadDraftFromEffect() }, [examId, versionId])

  /** Reads back the file this draft was built from, so it can be edited. */
  async function loadDraft() {
    if (!examId || !versionId) return
    setLoading(true)
    setLoadError('')
    try {
      const body = await adapter.loadDraft(examId, versionId)
      const parsed = JSON.parse(body.sourceJson ?? '{}') as SourceExam
      setManual(parsed)
      setExamCode(parsed.id ?? '')
      setExamName(parsed.title ?? '')
      setDraftRevision(body.revision ?? null)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate(loginPath); return }
      setLoadError(exception instanceof Error ? exception.message : 'Cannot reach the server.')
    } finally {
      setLoading(false)
    }
  }

  /** Overwrites the draft in place, keeping its id and version number. */
  async function saveDraft(sourceJson: string) {
    setBusy(true)
    setErrors([])
    setMessage('')
    try {
      if (!examId || !versionId) { setErrors(['Draft route is missing its exam or version id.']); return }
      const result = await adapter.saveDraft(examId, versionId, sourceJson, draftRevision)
      setDraftRevision(result.revision ?? draftRevision)
      setMessage(`Saved. "${result.code}" now has ${result.questionCount} questions.`)
      setTimeout(() => { navigate(editing ? `/admin/exams/${examId}/versions/${versionId}` : returnPath) }, 900)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate(loginPath); return }
      setErrors([exception instanceof Error ? exception.message : 'Cannot reach the server.'])
    } finally {
      setBusy(false)
    }
  }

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
      const summary = parsed.sections
        ? `${parsed.sections.length} section(s): ${parsed.sections.map((section) => section.type).join(', ')}`
        : `${parsed.passages?.length ?? 0} passages`
      setMessage(`Read "${file.name}" (${summary}).`)
    } catch {
      setMessage(`Read "${file.name}" but it is not valid JSON.`)
    }
  }

  async function submit(sourceJson: string) {
    setBusy(true)
    setErrors([])
    setMessage('')
    try {
      const result = await adapter.createDraft({
        ...(examCode ? { examCode } : {}),
        ...(examName ? { examName } : {}),
        sourceJson,
      })
      if (result.outcome === 'Duplicate') {
        setMessage(`Exam "${result.code}" already holds this material — opening the version it is in.`)
        setTimeout(() => { navigate(returnPath === '/admin' ? `/admin/exams/${result.examId}/versions/${result.examVersionId}` : returnPath) }, 800)
        return
      }
      if (result.outcome === 'Revised') {
        setMessage(`"${result.code}" already exists and this file differs, so it landed as version `
          + `${result.versionNumber} (${result.questionCount} questions), a draft. `
          + 'The published version is untouched until you publish this one.')
        setTimeout(() => { navigate(returnPath === '/admin' ? `/admin/exams/${result.examId}/versions/${result.examVersionId}` : returnPath) }, 1600)
        return
      }
      setMessage(`Imported "${result.code}" (${result.questionCount} questions) as a draft.`)
      setTimeout(() => { navigate(returnPath === '/admin' ? `/admin/exams/${result.examId}/versions/${result.examVersionId}` : returnPath) }, 800)
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { navigate(loginPath); return }
      setErrors([exception instanceof Error ? exception.message : 'Cannot reach the server.'])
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
    const sourceJson = JSON.stringify(manual, null, 2)
    void (editing ? saveDraft(sourceJson) : submit(sourceJson))
  }

  return (
    <section className="admin-content">
      <div className="admin-toolbar">
        <div>
          <p className="section-eyebrow">{editing ? 'Draft content' : 'Content import'}</p>
          <h1>{editing ? 'Edit exam' : 'Create exam'}</h1>
        </div>
        <div className="admin-toolbar-actions">
          {editing
            ? <Link to={returnPath === '/admin' ? `/admin/exams/${examId}/versions/${versionId}` : returnPath} role="button">Back to answer keys</Link>
            : <Link to={returnPath} role="button">Back to exam list</Link>}
        </div>
      </div>
      {loadError && <p className="admin-error" role="alert">{loadError}</p>}
      {loading && <p>Loading the draft...</p>}
      {!editing && (
      <div className="admin-tabs" role="tablist" aria-label="Import method">
        <button role="tab" aria-selected={mode === 'file'} className={mode === 'file' ? 'active' : ''} onClick={() => setMode('file')}>Upload JSON file</button>
        <button role="tab" aria-selected={mode === 'manual'} className={mode === 'manual' ? 'active' : ''} onClick={() => setMode('manual')}>Build by hand</button>
      </div>
      )}
      <div className="admin-import-form">
        <div className="admin-field-row">
          <div className="admin-field"><label htmlFor="import-code">Exam code (optional)</label><input id="import-code" value={examCode} onChange={(event) => setExamCode(event.target.value)} placeholder="Defaults to the source id" /></div>
          <div className="admin-field"><label htmlFor="import-name">Exam name (optional)</label><input id="import-name" value={examName} onChange={(event) => setExamName(event.target.value)} placeholder="Defaults to the source title" /></div>
        </div>
        {mode === 'file' ? (
          <>
            <div className="admin-field">
              <label htmlFor="import-file">Exam JSON file</label>
              <input id="import-file" ref={fileInput} type="file" accept=".json,application/json" onChange={(event) => void onFile(event)} />
            </div>
            <p className="admin-hint">Accepts a Reading-only file (top-level <code>passages</code>) or a multi-skill file with a <code>sections</code> array of Reading, Writing and Listening. Imported exams start as <strong>Draft</strong>: check the answer keys, then publish to release them to candidates.</p>
            <button className="admin-primary" onClick={submitFile} disabled={busy || !fileJson}>{busy ? 'Importing...' : 'Import exam'}</button>
          </>
        ) : (
          <ManualExamForm source={manual} onChange={setManual} onSubmit={submitManual} busy={busy} editing={editing} mediaUploadsEnabled={mediaUploadsEnabled} />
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

function ManualExamForm({ source, onChange, onSubmit, busy, editing = false, mediaUploadsEnabled = true }: {
  source: SourceExam
  onChange: (next: SourceExam) => void
  onSubmit: () => void
  busy: boolean
  editing?: boolean
  mediaUploadsEnabled?: boolean
}) {
  const sections = source.sections ?? []
  const present = new Set(sections.map((section) => section.type))

  function patchSection(index: number, next: SourceSection) {
    onChange({ ...source, sections: sections.map((section, i) => i === index ? next : section) })
  }

  function addSection(skill: SourceSkill) {
    onChange({ ...source, sections: [...sections, createEmptySection(skill)] })
  }

  function removeSection(index: number) {
    onChange({ ...source, sections: sections.filter((_, i) => i !== index) })
  }

  return (
    <div className="admin-manual">
      <div className="admin-field-row">
        <div className="admin-field"><label htmlFor="manual-id">Source id</label><input id="manual-id" value={source.id} onChange={(event) => onChange({ ...source, id: event.target.value })} placeholder="e.g. CAM-READING-TEST-04" /></div>
        <div className="admin-field"><label htmlFor="manual-title">Exam title</label><input id="manual-title" value={source.title} onChange={(event) => onChange({ ...source, title: event.target.value })} /></div>
      </div>

      <div className="admin-row-actions">
        <span className="admin-hint">Add a skill:</span>
        {skills.map((skill) => (
          <button key={skill} onClick={() => addSection(skill)} disabled={present.has(skill)} title={present.has(skill) ? `${skill} is already in this exam` : `Add a ${skill} section`}>
            {skill}
          </button>
        ))}
      </div>

      {sections.map((section, sectionIndex) => (
        <fieldset key={`${section.type}-${sectionIndex}`} className="admin-passage">
          <legend>{section.type} section</legend>
          <div className="admin-field-row">
            <div className="admin-field">
              <label htmlFor={`section-duration-${sectionIndex}`}>Duration (seconds)</label>
              <input
                id={`section-duration-${sectionIndex}`}
                type="number"
                min={60}
                value={section.duration_seconds ?? ''}
                onChange={(event) => patchSection(sectionIndex, { ...section, duration_seconds: Number(event.target.value) || undefined })}
              />
            </div>
            <div className="admin-row-actions">
              <button className="admin-danger" onClick={() => removeSection(sectionIndex)}>Remove {section.type}</button>
            </div>
          </div>

          {section.type === 'Reading' && (
            <PassagesEditor
              passages={section.passages}
              onChange={(passages) => patchSection(sectionIndex, { ...section, passages })}
              keyPrefix={`s${sectionIndex}`}
              mediaUploadsEnabled={mediaUploadsEnabled}
            />
          )}
          {section.type === 'Writing' && (
            <WritingEditor
              tasks={section.tasks}
              onChange={(tasks) => patchSection(sectionIndex, { ...section, tasks })}
              keyPrefix={`s${sectionIndex}`}
              mediaUploadsEnabled={mediaUploadsEnabled}
            />
          )}
          {section.type === 'Listening' && (
            <ListeningEditor
              parts={section.parts}
              onChange={(parts) => patchSection(sectionIndex, { ...section, parts })}
              keyPrefix={`s${sectionIndex}`}
              mediaUploadsEnabled={mediaUploadsEnabled}
            />
          )}
        </fieldset>
      ))}

      <button className="admin-primary" onClick={onSubmit} disabled={busy}>
        {busy ? 'Saving...' : editing ? 'Save changes to draft' : 'Create exam as draft'}
      </button>
    </div>
  )
}

function WritingEditor({ tasks, onChange, keyPrefix, mediaUploadsEnabled }: {
  tasks: SourceWritingTask[]
  onChange: (next: SourceWritingTask[]) => void
  keyPrefix: string
  mediaUploadsEnabled: boolean
}) {
  function patch(index: number, changes: Partial<SourceWritingTask>) {
    onChange(tasks.map((task, i) => i === index ? { ...task, ...changes } : task))
  }

  return (
    <>
      {tasks.map((task, index) => {
        const id = `${keyPrefix}-task-${index}`
        return (
          <fieldset key={id} className="admin-group">
            <legend>Task {task.task}</legend>
            <div className="admin-field-row">
              <div className="admin-field">
                <label htmlFor={`${id}-title`}>Task title</label>
                <input id={`${id}-title`} value={task.title ?? ''} onChange={(event) => patch(index, { title: event.target.value })} />
              </div>
              <div className="admin-field">
                <label htmlFor={`${id}-words`}>Minimum words</label>
                <input id={`${id}-words`} type="number" min={1} value={task.minimum_words ?? ''} onChange={(event) => patch(index, { minimum_words: Number(event.target.value) || undefined })} />
              </div>
            </div>
            <div className="admin-field">
              <label htmlFor={`${id}-prompt`}>Task prompt</label>
              <textarea id={`${id}-prompt`} rows={5} value={task.prompt} onChange={(event) => patch(index, { prompt: event.target.value })} placeholder="The chart below shows..." />
            </div>
            <ImageFields image={task.image} onChange={(image) => patch(index, { image })} idPrefix={id} hint="Task 1 usually needs a chart, table or diagram." mediaUploadsEnabled={mediaUploadsEnabled} />
          </fieldset>
        )
      })}
      <p className="admin-hint">Writing tasks are always marked by hand, so they carry no answer key and produce no band score.</p>
      <div className="admin-row-actions">
        <button onClick={() => onChange([...tasks, createEmptyWritingTask(tasks.length + 1)])}>Add task</button>
        <button className="admin-danger" onClick={() => onChange(tasks.slice(0, -1))} disabled={tasks.length <= 1}>Remove last task</button>
      </div>
    </>
  )
}

function ListeningEditor({ parts, onChange, keyPrefix, mediaUploadsEnabled }: {
  parts: SourceListeningPart[]
  onChange: (next: SourceListeningPart[]) => void
  keyPrefix: string
  mediaUploadsEnabled: boolean
}) {
  function patch(index: number, changes: Partial<SourceListeningPart>) {
    onChange(parts.map((part, i) => i === index ? { ...part, ...changes } : part))
  }

  return (
    <>
      {parts.map((part, index) => {
        const id = `${keyPrefix}-lpart-${index}`
        return (
          <fieldset key={id} className="admin-group">
            <legend>Part {part.part_number}</legend>
            <div className="admin-field-row">
              <div className="admin-field">
                <label htmlFor={`${id}-title`}>Part title</label>
                <input id={`${id}-title`} value={part.title} onChange={(event) => patch(index, { title: event.target.value })} />
              </div>
              <MediaUrlField
                id={`${id}-audio`}
                label="Audio"
                value={part.audio.url}
                onChange={(url) => patch(index, { audio: { ...part.audio, url } })}
                placeholder="/media/listening-part-1.mp3"
                hint={mediaUploadsEnabled ? 'Upload the recording, or type a path already on the server.' : 'Type an existing media URL. Uploads are not available in this workspace.'}
                mediaUploadsEnabled={mediaUploadsEnabled}
              />
            </div>
            <div className="admin-row-actions">
              <label><input type="checkbox" checked={part.audio.allowPause ?? true} onChange={(event) => patch(index, { audio: { ...part.audio, allowPause: event.target.checked } })} /> Allow pause</label>
              <label><input type="checkbox" checked={part.audio.allowSeek ?? true} onChange={(event) => patch(index, { audio: { ...part.audio, allowSeek: event.target.checked } })} /> Allow seek</label>
              <label><input type="checkbox" checked={part.audio.allowReplay ?? true} onChange={(event) => patch(index, { audio: { ...part.audio, allowReplay: event.target.checked } })} /> Allow replay</label>
            </div>
            <ImageFields image={part.image} onChange={(image) => patch(index, { image })} idPrefix={id} hint="Add a map or plan when this part has labelling questions." mediaUploadsEnabled={mediaUploadsEnabled} />
            <GroupsEditor
              groups={part.question_groups}
              onChange={(question_groups) => patch(index, { question_groups })}
              keyPrefix={id}
            />
          </fieldset>
        )
      })}
      <div className="admin-row-actions">
        <button onClick={() => onChange([...parts, createEmptyListeningPart(parts.length + 1)])}>Add part</button>
        <button className="admin-danger" onClick={() => onChange(parts.slice(0, -1))} disabled={parts.length <= 1}>Remove last part</button>
      </div>
    </>
  )
}

function PassagesEditor({ passages, onChange, keyPrefix, mediaUploadsEnabled }: {
  passages: SourcePassage[]
  onChange: (next: SourcePassage[]) => void
  keyPrefix: string
  mediaUploadsEnabled: boolean
}) {
  function patch(index: number, changes: Partial<SourcePassage>) {
    onChange(passages.map((passage, i) => i === index ? { ...passage, ...changes } : passage))
  }

  return (
    <>
      {passages.map((passage, index) => {
        const id = `${keyPrefix}-passage-${index}`
        return (
          <fieldset key={id} className="admin-group">
            <legend>Passage {passage.passage_number}</legend>
            <div className="admin-field">
              <label htmlFor={`${id}-title`}>Passage title</label>
              <input id={`${id}-title`} value={passage.title} onChange={(event) => patch(index, { title: event.target.value })} />
            </div>
            <div className="admin-field">
              <label htmlFor={`${id}-content`}>Passage content (separate paragraphs with a blank line)</label>
              <textarea id={`${id}-content`} rows={8} value={passage.content} onChange={(event) => patch(index, { content: event.target.value })} />
            </div>
            <ImageFields image={passage.image} onChange={(image) => patch(index, { image })} idPrefix={id} hint="Optional figure shown beside the passage." mediaUploadsEnabled={mediaUploadsEnabled} />
            <GroupsEditor
              groups={passage.question_groups}
              onChange={(question_groups) => patch(index, { question_groups })}
              keyPrefix={id}
            />
          </fieldset>
        )
      })}
      <div className="admin-row-actions">
        <button onClick={() => onChange([...passages, createEmptyPassage(passages.length + 1)])}>Add passage</button>
        <button className="admin-danger" onClick={() => onChange(passages.slice(0, -1))} disabled={passages.length <= 1}>Remove last passage</button>
      </div>
    </>
  )
}

function GroupsEditor({ groups, onChange, keyPrefix }: { groups: SourceGroup[]; onChange: (next: SourceGroup[]) => void; keyPrefix: string }) {
  function patchGroup(index: number, changes: Partial<SourceGroup>) {
    onChange(groups.map((group, i) => i === index ? { ...group, ...changes } : group))
  }

  function addGroup() {
    onChange([...groups, {
      id: `${keyPrefix}-group-${groups.length + 1}`,
      group_order: groups.length + 1,
      question_type: 'true-false-not-given',
      instructions: '',
      questions: [],
    }])
  }

  return (
    <>
      {groups.map((group, groupIndex) => {
        const id = `${keyPrefix}-g${groupIndex}`
        const summary = group.question_type === 'summary-completion'
        const multi = group.question_type === 'multiple-select'
        const choices = group.question_type === 'multiple-choice' || multi ||
          group.question_type.startsWith('matching-')
        return (
          <fieldset key={id} className="admin-group">
            <legend>Question group {groupIndex + 1}</legend>
            <div className="admin-field-row">
              <div className="admin-field">
                <label htmlFor={`${id}-type`}>Question type</label>
                <select id={`${id}-type`} value={group.question_type} onChange={(event) => patchGroup(groupIndex, { question_type: event.target.value })}>
                  {questionTypes.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                </select>
              </div>
              <div className="admin-field">
                <label htmlFor={`${id}-instructions`}>Instructions (shown above the questions)</label>
                <textarea id={`${id}-instructions`} rows={3} value={group.instructions} onChange={(event) => patchGroup(groupIndex, { instructions: event.target.value })} />
              </div>
            </div>

            {summary && (
              <div className="admin-field">
                <label htmlFor={`${id}-bank`}>Word bank (one phrase per line)</label>
                <textarea id={`${id}-bank`} rows={4} value={(group.word_bank ?? []).join('\n')} onChange={(event) => patchGroup(groupIndex, { word_bank: event.target.value.split('\n').map((word) => word.trim()).filter(Boolean) })} />
                <p className="admin-hint">Put the summary text with <code>{'{{gap1}}'}</code>, <code>{'{{gap2}}'}</code> … markers into the first question below. Each answer must match a word bank entry exactly.</p>
              </div>
            )}

            {group.questions.map((question, questionIndex) => {
              const qid = `${id}-q${questionIndex}`
              return (
                <div key={qid} className="admin-question">
                  <div className="admin-field">
                    <label htmlFor={`${qid}-number`}>Question number (must be unique across the whole exam)</label>
                    <input
                      id={`${qid}-number`}
                      type="number"
                      min={1}
                      value={question.question_order}
                      onChange={(event) => patchGroup(groupIndex, {
                        questions: group.questions.map((item, i) => i === questionIndex
                          ? { ...item, question_order: Number(event.target.value) || item.question_order }
                          : item),
                      })}
                    />
                  </div>
                  <div className="admin-field">
                    <label htmlFor={`${qid}-text`}>{summary && questionIndex === 0 ? 'Summary template' : `Question ${questionIndex + 1}`}</label>
                    <textarea
                      id={`${qid}-text`}
                      rows={summary && questionIndex === 0 ? 5 : 2}
                      value={question.text ?? ''}
                      onChange={(event) => patchGroup(groupIndex, {
                        questions: group.questions.map((item, i) => i === questionIndex ? { ...item, text: event.target.value } : item),
                      })}
                      placeholder={summary && questionIndex === 0 ? 'The writer argues that {{gap1}} led to {{gap2}}...' : 'Question text'}
                    />
                  </div>
                  <div className="admin-field">
                    <label htmlFor={`${qid}-answer`}>{summary ? 'Answer (must match a word bank entry)' : multi ? 'Correct letters — list every letter of the one correct set, separated by ;' : 'Answer(s) — separate alternatives with ;'}</label>
                    <input
                      id={`${qid}-answer`}
                      value={summary ? (question.answer ?? '') : (question.accepted_answers ?? []).join('; ')}
                      onChange={(event) => patchGroup(groupIndex, {
                        questions: group.questions.map((item, i) => i === questionIndex
                          ? summary
                            ? { ...item, answer: event.target.value }
                            : { ...item, accepted_answers: event.target.value.split(';').map((answer) => answer.trim()).filter(Boolean) }
                          : item),
                      })}
                      placeholder={summary ? 'strategic alliance' : multi ? 'C; D' : 'e.g. True'}
                    />
                  </div>
                  {choices && (
                    <div className="admin-field">
                      <label htmlFor={`${qid}-options`}>Options (one per line, written as <code>A. Label</code>)</label>
                      <textarea
                        id={`${qid}-options`}
                        rows={4}
                        value={(question.options ?? []).map((option) => `${option.id}. ${option.text}`).join('\n')}
                        onChange={(event) => patchGroup(groupIndex, {
                          questions: group.questions.map((item, i) => i === questionIndex
                            ? { ...item, options: parseOptions(event.target.value) }
                            : item),
                        })}
                        placeholder={'A. Section A\nB. Section B'}
                      />
                    </div>
                  )}
                </div>
              )
            })}

            <div className="admin-row-actions">
              <button onClick={() => patchGroup(groupIndex, {
                questions: [...group.questions, {
                  id: `${id}-q-${group.questions.length + 1}`,
                  question_order: nextQuestionOrder(groups),
                  text: '',
                  ...(summary ? { answer: '' } : { accepted_answers: [] }),
                }],
              })}>Add question</button>
              <button className="admin-danger" onClick={() => patchGroup(groupIndex, { questions: group.questions.slice(0, -1) })} disabled={group.questions.length === 0}>Remove last question</button>
            </div>
          </fieldset>
        )
      })}
      <div className="admin-row-actions">
        <button onClick={addGroup}>Add question group</button>
        <button className="admin-danger" onClick={() => onChange(groups.slice(0, -1))} disabled={groups.length === 0}>Remove last group</button>
      </div>
    </>
  )
}

function MediaUrlField(props: {
  value: string
  onChange: (url: string) => void
  id: string
  label: string
  placeholder?: string
  hint?: string
  mediaUploadsEnabled: boolean
}) {
  if (props.mediaUploadsEnabled) return <MediaUploadField {...props} />
  return (
    <div className="admin-field">
      <label htmlFor={props.id}>{props.label}</label>
      <input
        id={props.id}
        value={props.value}
        onChange={(event) => props.onChange(event.target.value)}
        placeholder={props.placeholder}
      />
      {props.hint && <p className="admin-hint">{props.hint}</p>}
    </div>
  )
}

/** Optional figure fields. Alt text is mandatory once a URL is entered, matching the publisher. */
function ImageFields({ image, onChange, idPrefix, hint, mediaUploadsEnabled }: {
  image?: SourceImage
  onChange: (next: SourceImage | undefined) => void
  idPrefix: string
  hint: string
  mediaUploadsEnabled: boolean
}) {
  if (!image) {
    return (
      <div className="admin-row-actions">
        <button onClick={() => onChange({ url: '', alt: '' })}>Add image</button>
        <span className="admin-hint">{hint}</span>
      </div>
    )
  }

  return (
    <div className="admin-field-row">
      <MediaUrlField
        id={`${idPrefix}-img-url`}
        label="Image"
        value={image.url}
        onChange={(url) => onChange({ ...image, url })}
        placeholder="/media/chart-task1.png"
        mediaUploadsEnabled={mediaUploadsEnabled}
      />
      <div className="admin-field">
        <label htmlFor={`${idPrefix}-img-alt`}>Image description (alt text)</label>
        <input id={`${idPrefix}-img-alt`} value={image.alt} onChange={(event) => onChange({ ...image, alt: event.target.value })} placeholder="Bar chart of household internet use, 2010-2020" />
      </div>
      <div className="admin-row-actions">
        <button className="admin-danger" onClick={() => onChange(undefined)}>Remove image</button>
      </div>
    </div>
  )
}

/** Parses `A. Label` lines into stable option ids; a line without a prefix falls back to its index. */
function parseOptions(value: string) {
  return value.split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line, index) => {
      const match = /^([A-Za-z0-9]+)[.)]\s*(.+)$/.exec(line)
      return match ? { id: match[1], text: match[2] } : { id: `option-${index + 1}`, text: line }
    })
}

function nextQuestionOrder(groups: SourceGroup[]) {
  const used = groups.flatMap((group) => group.questions.map((question) => question.question_order))
  return used.length === 0 ? 1 : Math.max(...used) + 1
}
