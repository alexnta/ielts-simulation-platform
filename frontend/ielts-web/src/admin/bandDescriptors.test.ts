import { describe, expect, it } from 'vitest'
import { bandDescriptors, describeBand } from './bandDescriptors'

describe('describeBand', () => {
  it('describes a whole band directly', () => {
    expect(describeBand('lexicalResource', 7)).toBe(bandDescriptors.lexicalResource[7])
  })

  // A marker choosing 6.5 still needs to know what they are between, so the
  // lower band is shown and labelled rather than nothing being shown at all.
  it('falls back to the band below for a half band, and says so', () => {
    const text = describeBand('taskAchievement', 6.5)

    expect(text).toContain('Between bands')
    expect(text).toContain('Band 6')
    expect(text).toContain(bandDescriptors.taskAchievement[6])
  })

  it('says nothing below the range it describes', () => {
    expect(describeBand('grammaticalRange', 3)).toBeNull()
    expect(describeBand('grammaticalRange', 0)).toBeNull()
  })

  it('covers every criterion across the described range', () => {
    const criteria = ['taskAchievement', 'coherenceCohesion', 'lexicalResource', 'grammaticalRange'] as const
    for (const criterion of criteria) {
      for (let band = 4; band <= 9; band++) {
        expect(describeBand(criterion, band), `${criterion} band ${band}`).toBeTruthy()
      }
    }
  })

  it('never presents itself as the official wording', () => {
    const everything = JSON.stringify(bandDescriptors).toLowerCase()
    expect(everything).not.toContain('official')
    expect(everything).not.toContain('cambridge')
  })
})
