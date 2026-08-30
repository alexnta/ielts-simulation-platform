import { describe, expect, it } from 'vitest'
import { splitIntoSegments } from './essayAnnotations'
import type { WritingAnnotation } from './api'

function note(overrides: Partial<WritingAnnotation>): WritingAnnotation {
  return {
    id: 'a1', quote: '', prefix: '', suffix: '', comment: 'note',
    createdBy: 'marker@ielts.test', createdAt: '2026-08-30T00:00:00Z',
    ...overrides,
  }
}

const marked = (segments: { text: string; annotationId?: string }[]) =>
  segments.filter((segment) => segment.annotationId).map((segment) => segment.text)

describe('splitIntoSegments', () => {
  it('returns the whole essay unmarked when there are no notes', () => {
    const segments = splitIntoSegments('One two three.', [])
    expect(segments).toEqual([{ text: 'One two three.' }])
  })

  it('marks the quoted phrase and leaves the rest alone', () => {
    const segments = splitIntoSegments('The cat sat down.', [note({ quote: 'cat sat' })])

    expect(segments.map((segment) => segment.text).join('')).toBe('The cat sat down.')
    expect(marked(segments)).toEqual(['cat sat'])
  })

  // The reason annotations carry context at all: an offset would be ambiguous
  // and a bare quote would match the wrong sentence.
  it('uses the surrounding context to pick between two identical quotes', () => {
    const essay = 'It was fine. However it failed. It was fine. However it worked.'
    const segments = splitIntoSegments(essay, [
      note({ quote: 'It was fine.', prefix: 'However it failed. ', suffix: ' However it worked.' }),
    ])

    const first = essay.indexOf('It was fine.')
    const second = essay.lastIndexOf('It was fine.')
    const markedStart = segments
      .slice(0, segments.findIndex((segment) => segment.annotationId))
      .reduce((total, segment) => total + segment.text.length, 0)

    expect(markedStart).toBe(second)
    expect(markedStart).not.toBe(first)
  })

  it('falls back to the first match when the context no longer fits', () => {
    const segments = splitIntoSegments('Only once here.', [
      note({ quote: 'once', prefix: 'text that is not in the essay', suffix: 'nor this' }),
    ])

    expect(marked(segments)).toEqual(['once'])
  })

  it('keeps the essay intact when a quote cannot be found at all', () => {
    const segments = splitIntoSegments('Nothing matches.', [note({ quote: 'absent phrase' })])

    expect(segments).toEqual([{ text: 'Nothing matches.' }])
  })

  it('marks several separate notes in the order they appear', () => {
    const segments = splitIntoSegments('alpha beta gamma delta', [
      note({ id: 'b', quote: 'gamma' }),
      note({ id: 'a', quote: 'alpha' }),
    ])

    expect(marked(segments)).toEqual(['alpha', 'gamma'])
    expect(segments.map((segment) => segment.text).join('')).toBe('alpha beta gamma delta')
  })

  // Nested <mark> elements would render as overlapping highlights and make the
  // text unreadable, so the first note claims the range.
  it('drops a note that overlaps one already placed', () => {
    const segments = splitIntoSegments('one two three four', [
      note({ id: 'first', quote: 'two three' }),
      note({ id: 'second', quote: 'three four' }),
    ])

    expect(marked(segments)).toEqual(['two three'])
    expect(segments.map((segment) => segment.text).join('')).toBe('one two three four')
  })

  it('never loses or duplicates a character, whatever the notes', () => {
    const essay = 'The chart shows growth. Growth slowed later. The chart shows growth.'
    const segments = splitIntoSegments(essay, [
      note({ id: '1', quote: 'chart shows growth' }),
      note({ id: '2', quote: 'Growth slowed later' }),
      note({ id: '3', quote: 'missing' }),
    ])

    expect(segments.map((segment) => segment.text).join('')).toBe(essay)
  })
})
