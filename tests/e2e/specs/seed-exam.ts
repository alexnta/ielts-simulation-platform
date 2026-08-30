import type { APIRequestContext } from '@playwright/test'

/**
 * The seeded practice exam, and the answers CatalogSeedData gives it. Kept in
 * one place because a change to the seed has to be reflected here, and a test
 * that quietly answers the wrong question is worse than one that fails.
 */

/**
 * The id, not the code or the name. Those are labels an administrator may
 * change - the candidate library is ordered by code, so moving a four-question
 * demo out from above the real papers is a reasonable thing to do - and these
 * specs used to break when one did.
 */
export const SEED_EXAM_ID = '10000000-0000-0000-0000-000000000001'

/** Question 2 is left unanswered on purpose, so the report has to say so. */
export const READING = {
  q1: { number: 1, radio: 'FALSE' },
  q3: { number: 3, text: 'food' },
  q4: { number: 4, radio: 'Social and practical benefits' },
} as const

type PublishedExam = { examId: string; code: string; name: string }

/** What the seeded exam is currently called, asked of the API rather than assumed. */
export async function seedExamName(request: APIRequestContext): Promise<string> {
  const response = await request.get('/api/catalog/exams')
  const exams = await response.json() as PublishedExam[]
  const seeded = exams.find((exam) => exam.examId === SEED_EXAM_ID)
  if (!seeded) {
    throw new Error('The seeded practice exam is not published; the specs have nothing to sit.')
  }
  return seeded.name
}
