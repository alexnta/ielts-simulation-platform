/**
 * The seeded practice exam, and the answers CatalogSeedData gives it. Kept in
 * one place because a change to the seed has to be reflected here, and a test
 * that quietly answers the wrong question is worse than one that fails.
 */
export const SEED_EXAM_NAME = 'Academic Practice Test 001'

/** Question 2 is left unanswered on purpose, so the report has to say so. */
export const READING = {
  q1: { number: 1, radio: 'FALSE' },
  q3: { number: 3, text: 'food' },
  q4: { number: 4, radio: 'Social and practical benefits' },
} as const
