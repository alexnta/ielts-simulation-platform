import { GripVertical } from 'lucide-react'
import { useCallback, useRef, useState, type CSSProperties, type ReactNode } from 'react'

type Props = {
  storageKey: string
  ariaLabel: string
  left: ReactNode
  right: ReactNode
}

const minRatio = 0.25
const maxRatio = 0.75
const defaultRatio = 0.52
const keyboardStep = 0.02

function loadRatio(storageKey: string) {
  const stored = Number(localStorage.getItem(storageKey))
  return Number.isFinite(stored) && stored >= minRatio && stored <= maxRatio ? stored : defaultRatio
}

export function ResizableSplit({ storageKey, ariaLabel, left, right }: Props) {
  const [ratio, setRatio] = useState(() => loadRatio(storageKey))
  const [dragging, setDragging] = useState(false)
  const containerRef = useRef<HTMLDivElement | null>(null)

  const applyRatio = useCallback((next: number) => {
    const clamped = Math.min(maxRatio, Math.max(minRatio, next))
    setRatio(clamped)
    localStorage.setItem(storageKey, String(clamped))
  }, [storageKey])

  const handlePointerDown = useCallback((event: React.PointerEvent<HTMLDivElement>) => {
    event.preventDefault()
    setDragging(true)
    event.currentTarget.setPointerCapture(event.pointerId)
  }, [])

  const handlePointerMove = useCallback((event: React.PointerEvent<HTMLDivElement>) => {
    if (!dragging || !containerRef.current) return
    const rect = containerRef.current.getBoundingClientRect()
    if (rect.width === 0) return
    applyRatio((event.clientX - rect.left) / rect.width)
  }, [applyRatio, dragging])

  const endDrag = useCallback((event: React.PointerEvent<HTMLDivElement>) => {
    setDragging(false)
    if (event.currentTarget.hasPointerCapture(event.pointerId)) event.currentTarget.releasePointerCapture(event.pointerId)
  }, [])

  const handleKeyDown = useCallback((event: React.KeyboardEvent<HTMLDivElement>) => {
    if (event.key === 'ArrowLeft') {
      event.preventDefault()
      applyRatio(ratio - keyboardStep)
    } else if (event.key === 'ArrowRight') {
      event.preventDefault()
      applyRatio(ratio + keyboardStep)
    } else if (event.key === 'Home') {
      event.preventDefault()
      applyRatio(minRatio)
    } else if (event.key === 'End') {
      event.preventDefault()
      applyRatio(maxRatio)
    }
  }, [applyRatio, ratio])

  // A focusable separator is a window splitter, and a splitter must say where it
  // is: without aria-valuenow a screen reader announces a control with no value
  // and no range, and the arrow keys move something the listener cannot hear
  // move. The axe scan reports the omission as critical.
  const percent = Math.round(ratio * 100)

  const style = {
    '--split-left': `${ratio * 100}fr`,
    '--split-right': `${(1 - ratio) * 100}fr`,
  } as CSSProperties

  return (
    <div className={`split-pane${dragging ? ' dragging' : ''}`} ref={containerRef} style={style} role="group" aria-label={ariaLabel}>
      {left}
      <div
        className="pane-resizer"
        role="separator"
        aria-orientation="vertical"
        aria-label="Resize panes. Use arrow keys to adjust."
        aria-valuenow={percent}
        aria-valuemin={Math.round(minRatio * 100)}
        aria-valuemax={Math.round(maxRatio * 100)}
        aria-valuetext={`Passage pane ${percent}% of the width`}
        title="Drag or use arrow keys to resize"
        tabIndex={0}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        onKeyDown={handleKeyDown}
        onDoubleClick={() => applyRatio(defaultRatio)}
      >
        <GripVertical size={14} aria-hidden="true" />
      </div>
      {right}
    </div>
  )
}
