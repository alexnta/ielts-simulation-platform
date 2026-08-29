import { StickyNote, Trash2, X } from 'lucide-react'
import { useState } from 'react'
import type { AttemptNote } from './annotationsDb'

type Props = {
  notes: AttemptNote[]
  disabled: boolean
  anchorId: string
  anchorLabel: string
  onAdd: (text: string) => void
  onRemove: (id: string) => void
  onClose: () => void
}

export function NotesPanel({ notes, disabled, anchorId, anchorLabel, onAdd, onRemove, onClose }: Props) {
  const [text, setText] = useState('')

  function submit() {
    const trimmed = text.trim()
    if (!trimmed) return
    onAdd(trimmed)
    setText('')
  }

  const anchorNotes = notes.filter((note) => note.anchorId === anchorId)
  const otherNotes = notes.filter((note) => note.anchorId !== anchorId)

  return (
    <aside className="notes-panel" aria-label="Reading notes">
      <div className="notes-panel-header">
        <h2><StickyNote size={16} aria-hidden="true" /> Notes</h2>
        <button type="button" onClick={onClose} title="Close notes"><X size={18} aria-hidden="true" /><span className="sr-only">Close notes</span></button>
      </div>
      <form className="notes-form" onSubmit={(event) => { event.preventDefault(); submit() }}>
        <label htmlFor="new-note">Add a note for {anchorLabel}</label>
        <textarea
          id="new-note"
          value={text}
          onChange={(event) => setText(event.target.value)}
          disabled={disabled}
          rows={3}
          aria-describedby="notes-hint"
        />
        <p id="notes-hint" className="notes-hint">Notes are stored on this device and restored after a refresh.</p>
        <button type="submit" disabled={disabled || !text.trim()}>Add note</button>
      </form>
      {anchorNotes.length === 0 && otherNotes.length === 0 && <p className="notes-empty">No notes yet.</p>}
      {anchorNotes.length > 0 && (
        <>
          <p className="notes-group-label">{anchorLabel}</p>
          <ul className="notes-list">
            {anchorNotes.map((note) => (
              <li key={note.id} className="note-item">
                <p>{note.text}</p>
                <button type="button" onClick={() => onRemove(note.id)} disabled={disabled} aria-label={`Delete note added at ${new Date(note.createdAt).toLocaleTimeString()}`}>
                  <Trash2 size={14} aria-hidden="true" />
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
      {otherNotes.length > 0 && (
        <>
          <p className="notes-group-label">Other passages</p>
          <ul className="notes-list">
            {otherNotes.map((note) => (
              <li key={note.id} className="note-item">
                <p>{note.text}</p>
                <span className="note-anchor">{note.anchorLabel}</span>
                <button type="button" onClick={() => onRemove(note.id)} disabled={disabled} aria-label={`Delete note for ${note.anchorLabel}`}>
                  <Trash2 size={14} aria-hidden="true" />
                </button>
              </li>
            ))}
          </ul>
        </>
      )}
    </aside>
  )
}
