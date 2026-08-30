import type { WritingAnnotation } from './api'

/** Enough context either side to tell two identical quotes apart. */
export const contextLength = 40

export type Segment = { text: string; annotationId?: string }

/**
 * Splits the essay so every annotated quote can be marked in place.
 *
 * <p>Each annotation is located by prefix + quote + suffix rather than by an
 * offset, so two identical sentences in the same essay resolve to the right one
 * and nothing shifts if the text is rendered differently elsewhere. An
 * annotation whose quote can no longer be found is simply not highlighted; it
 * still shows in the list, because losing the marker's words would be worse than
 * losing the highlight.
 */
export function splitIntoSegments(essay: string, annotations: WritingAnnotation[]): Segment[] {
  const ranges: { start: number; end: number; id: string }[] = []

  for (const annotation of annotations) {
    const anchored = essay.indexOf(annotation.prefix + annotation.quote + annotation.suffix)
    const start = anchored >= 0 ? anchored + annotation.prefix.length : essay.indexOf(annotation.quote)
    if (start < 0) continue
    const end = start + annotation.quote.length
    // Overlapping notes would produce nested marks; the first one wins.
    if (ranges.some((range) => start < range.end && end > range.start)) continue
    ranges.push({ start, end, id: annotation.id })
  }

  ranges.sort((left, right) => left.start - right.start)

  const segments: Segment[] = []
  let cursor = 0
  for (const range of ranges) {
    if (range.start > cursor) segments.push({ text: essay.slice(cursor, range.start) })
    segments.push({ text: essay.slice(range.start, range.end), annotationId: range.id })
    cursor = range.end
  }
  if (cursor < essay.length) segments.push({ text: essay.slice(cursor) })
  return segments
}
