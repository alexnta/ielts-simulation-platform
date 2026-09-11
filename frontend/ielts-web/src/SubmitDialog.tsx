import { useCallback, useEffect, useRef, type MouseEvent } from 'react'
import './SubmitDialog.css'

export type SubmitDialogProps = {
  sectionType: string
  unansweredCount: number
  flaggedCount: number
  busy: boolean
  onClose: () => void
  onSubmit: () => void
  onReview: () => void
}

const focusableSelector = [
  'button:not([disabled])',
  '[href]',
  'input:not([disabled])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(',')

export function SubmitDialog({
  sectionType,
  unansweredCount,
  flaggedCount,
  busy,
  onClose,
  onSubmit,
  onReview,
}: SubmitDialogProps) {
  const backdropRef = useRef<HTMLDivElement>(null)
  const dialogRef = useRef<HTMLDivElement>(null)
  const reviewRef = useRef<HTMLButtonElement>(null)
  const previouslyFocused = useRef<HTMLElement | null>(null)

  const requestClose = useCallback(() => {
    previouslyFocused.current?.focus()
    onClose()
  }, [onClose])


  useEffect(() => {
    const backdrop = backdropRef.current
    const parent = backdrop?.parentElement
    if (!backdrop || !parent) return undefined

    const siblings = Array.from(parent.children)
      .filter((element): element is HTMLElement => element instanceof HTMLElement && element !== backdrop)
      .map((element) => ({
        element,
        inert: element.inert,
        ariaHidden: element.getAttribute('aria-hidden'),
      }))

    siblings.forEach(({ element }) => {
      element.inert = true
      element.setAttribute('aria-hidden', 'true')
    })

    return () => {
      siblings.forEach(({ element, inert, ariaHidden }) => {
        element.inert = inert
        if (ariaHidden === null) element.removeAttribute('aria-hidden')
        else element.setAttribute('aria-hidden', ariaHidden)
      })
    }
  }, [])

  useEffect(() => {
    previouslyFocused.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    reviewRef.current?.focus()
    return () => previouslyFocused.current?.focus()
  }, [])

  useEffect(() => {
    if (busy) dialogRef.current?.focus()
  }, [busy])

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        if (!busy) requestClose()
        return
      }

      if (event.key !== 'Tab') return
      const focusable = Array.from(dialogRef.current?.querySelectorAll<HTMLElement>(focusableSelector) ?? [])
        .filter((element) => !element.hasAttribute('disabled'))
      if (!focusable.length) {
        event.preventDefault()
        dialogRef.current?.focus()
        return
      }

      const first = focusable[0]
      const last = focusable[focusable.length - 1]
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }

    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [busy, requestClose])

  function closeFromBackdrop(event: MouseEvent<HTMLDivElement>) {
    if (!busy && event.target === event.currentTarget) requestClose()
  }

  function review() {
    onReview()
    requestClose()
  }

  return (
    <div
      ref={backdropRef}
      className="submit-dialog-backdrop"
      data-testid="submit-dialog-backdrop"
      onMouseDown={closeFromBackdrop}
    >
      <div
        ref={dialogRef}
        className="submit-dialog"
        tabIndex={busy ? 0 : -1}
        role="dialog"
        aria-modal="true"
        aria-labelledby="submit-dialog-title"
        aria-describedby="submit-dialog-description"
      >
        <h2 id="submit-dialog-title">Submit {sectionType} test?</h2>
        <p id="submit-dialog-description">
          You will not be able to change your answers after submission. Check any blanks before you continue.
        </p>
        <dl className="submit-dialog-counts">
          <div>
            <dt>Unanswered</dt>
            <dd>{countLabel(unansweredCount, 'unanswered question', 'unanswered questions')}</dd>
          </div>
          <div>
            <dt>Marked for review</dt>
            <dd>{countLabel(flaggedCount, 'question marked for review', 'questions marked for review')}</dd>
          </div>
        </dl>
        <div className="submit-dialog-actions">
          <button ref={reviewRef} type="button" onClick={review} disabled={busy}>Review answers</button>
          <button className="submit-dialog-submit" type="button" onClick={onSubmit} disabled={busy}>
            {busy ? 'Submitting...' : 'Submit test'}
          </button>
          <button type="button" onClick={requestClose} disabled={busy}>Keep working</button>
        </div>
      </div>
    </div>
  )
}

function countLabel(count: number, singular: string, plural: string) {
  return `${count} ${count === 1 ? singular : plural}`
}
