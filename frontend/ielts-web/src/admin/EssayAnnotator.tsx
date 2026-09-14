import { useRef, useState } from 'react'
import { MessageSquarePlus, Trash2 } from 'lucide-react'
import { AdminUnauthorizedError, adminFetch, type WritingAnnotation } from './api'
import type { MarkingRequest } from './MarkingPage'
import { contextLength, splitIntoSegments } from './essayAnnotations'

type PendingNote = { quote: string; prefix: string; suffix: string }

/**
 * The essay, with the marker able to select a phrase and say something about it.
 *
 * Notes are stored on the server, unlike the candidate's own highlights, which
 * live in their browser: a mark is written by one person and read by another.
 */
export function EssayAnnotator({ submissionId, essayText, annotations, onChange, onUnauthorized, request = adminFetch }: {
  submissionId: string
  essayText: string
  annotations: WritingAnnotation[]
  onChange: (next: WritingAnnotation[]) => void
  onUnauthorized: () => void
  request?: MarkingRequest
}) {
  const article = useRef<HTMLElement | null>(null)
  const [pending, setPending] = useState<PendingNote | null>(null)
  const [comment, setComment] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  function captureSelection() {
    const selection = window.getSelection()
    const quote = selection?.toString() ?? ''
    if (!quote.trim() || !selection || selection.isCollapsed) return
    if (!article.current?.contains(selection.anchorNode)) return

    const at = essayText.indexOf(quote)
    if (at < 0) return
    setPending({
      quote,
      prefix: essayText.slice(Math.max(0, at - contextLength), at),
      suffix: essayText.slice(at + quote.length, at + quote.length + contextLength),
    })
    setComment('')
    setError('')
  }

  async function save() {
    if (!pending || !comment.trim()) return
    setBusy(true)
    setError('')
    try {
      const response = await request(`/api/admin/marking/writing/${submissionId}/annotations`, {
        method: 'POST',
        body: JSON.stringify({ ...pending, comment }),
      })
      if (!response.ok) { setError('The note could not be saved.'); return }
      const body = await response.json() as { annotation: WritingAnnotation }
      onChange([...annotations, body.annotation])
      setPending(null)
      setComment('')
      window.getSelection()?.removeAllRanges()
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { onUnauthorized(); return }
      setError('Cannot reach the server.')
    } finally {
      setBusy(false)
    }
  }

  async function remove(annotationId: string) {
    try {
      const response = await request(
        `/api/admin/marking/writing/${submissionId}/annotations/${annotationId}`, { method: 'DELETE' })
      if (!response.ok && response.status !== 404) { setError('The note could not be removed.'); return }
      onChange(annotations.filter((item) => item.id !== annotationId))
    } catch (exception) {
      if (exception instanceof AdminUnauthorizedError) { onUnauthorized(); return }
      setError('Cannot reach the server.')
    }
  }

  const segments = splitIntoSegments(essayText, annotations)

  return (
    <>
      <article
        ref={article}
        className="marking-text"
        onMouseUp={captureSelection}
        onKeyUp={(event) => { if (event.key === 'Shift' || event.key.startsWith('Arrow')) captureSelection() }}
      >
        {segments.map((segment, index) => segment.annotationId
          ? <mark key={index} className="marking-annotated">{segment.text}</mark>
          : <span key={index}>{segment.text}</span>)}
      </article>
      <p className="admin-hint">Select any part of the essay to attach a note to it.</p>

      {pending && (
        <div className="marking-note-form">
          <p className="marking-note-quote">&ldquo;{pending.quote}&rdquo;</p>
          <label htmlFor="annotation-comment">Your note</label>
          <textarea
            id="annotation-comment" rows={3} value={comment} autoFocus
            onChange={(event) => setComment(event.target.value)}
            placeholder="e.g. Tense shifts mid-paragraph."
          />
          <div className="admin-row-actions">
            <button className="admin-primary" onClick={() => void save()} disabled={busy || !comment.trim()}>
              <MessageSquarePlus size={15} aria-hidden="true" />{busy ? 'Saving...' : 'Add note'}
            </button>
            <button onClick={() => { setPending(null); setComment('') }} disabled={busy}>Cancel</button>
          </div>
        </div>
      )}

      {error && <p className="admin-error" role="alert">{error}</p>}

      {annotations.length > 0 && (
        <section className="marking-notes" aria-label="Notes on this essay">
          <h3>Notes ({annotations.length})</h3>
          <ul>
            {annotations.map((annotation) => (
              <li key={annotation.id}>
                <blockquote>{annotation.quote}</blockquote>
                <p>{annotation.comment}</p>
                <div className="marking-note-meta">
                  <span>{annotation.createdBy}</span>
                  <button className="admin-danger" onClick={() => void remove(annotation.id)} title="Remove this note">
                    <Trash2 size={14} aria-hidden="true" />Remove
                  </button>
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}
    </>
  )
}
