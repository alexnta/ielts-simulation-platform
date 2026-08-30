import { describe, expect, it } from 'vitest'
import { countWords } from './wordCount'

/**
 * The number a candidate is judged against: Writing tasks carry a minimum, and
 * the count in front of them has to mean the same thing a marker would count.
 */
describe('countWords', () => {
  it('counts words separated by any amount of whitespace', () => {
    expect(countWords('the chart shows')).toBe(3)
    expect(countWords('  the   chart \n shows  ')).toBe(3)
  })

  it('is zero for nothing written', () => {
    expect(countWords('')).toBe(0)
    expect(countWords('   \n\t ')).toBe(0)
  })

  it('does not count punctuation as a word', () => {
    expect(countWords('In conclusion, the trend is clear.')).toBe(6)
    expect(countWords('...')).toBe(0)
    expect(countWords('- - -')).toBe(0)
  })

  it('keeps a hyphenated or contracted word whole, as a marker would', () => {
    expect(countWords("it's")).toBe(1)
    expect(countWords('well-known')).toBe(1)
    expect(countWords('twenty-first-century')).toBe(1)
    // The typographic apostrophe a word processor produces counts the same.
    expect(countWords('it’s')).toBe(1)
  })

  it('counts numbers and percentages, which Task 1 answers are full of', () => {
    expect(countWords('rose to 45% in 2019')).toBe(5)
  })

  it('counts words in scripts without spaces between letters', () => {
    expect(countWords('Tiếng Việt có dấu')).toBe(4)
  })
})
