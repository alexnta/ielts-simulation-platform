import { expect, test } from '@playwright/test'
import { READING, seedExamName } from './seed-exam'

/**
 * The whole point of the product, in a browser: pick a paper, answer it, submit
 * it, and be told what it came to. The API-level smoke test covers the same
 * ground more cheaply - what this adds is that a person can actually do it.
 */
test('a Reading paper can be sat, submitted and marked', async ({ page, request }) => {
  const seedExam = await seedExamName(request)
  await page.goto('/')

  const card = page.locator('article.exam-list-item', { hasText: seedExam })
  await expect(card).toBeVisible()
  await card.getByRole('button', { name: 'Start Reading' }).click()

  // The clock is the server's, and it is running.
  await expect(page.getByText(/Time left \d+:\d+/)).toBeVisible()

  await page.getByRole('radio', { name: READING.q1.radio }).check()
  await page.getByRole('textbox', { name: 'Answer' }).fill(READING.q3.text)
  await page.getByRole('radio', { name: READING.q4.radio }).check()

  // Question 2 is left alone, so the report has to distinguish wrong from blank.
  await expect(page.getByText('Autosave: All changes saved')).toBeVisible()

  await page.getByRole('button', { name: 'Submit', exact: true }).click()
  const confirmation = page.getByRole('dialog')
  await expect(confirmation).toContainText('You will not be able to change your answers')
  await confirmation.getByRole('button', { name: 'Submit test' }).click()

  // The score is its own page, not something appended under the paper.
  await expect(page).toHaveURL(/\/results\/[0-9a-f-]{36}$/)
  await expect(page.getByRole('heading', { name: 'Reading result' })).toBeVisible()
  await expect(page.getByText('3 of 4 objective questions answered.')).toBeVisible()

  const outcomes = page.getByRole('listitem')
  await expect(outcomes.filter({ hasText: 'Question 1' })).toContainText('Correct')
  await expect(outcomes.filter({ hasText: 'Question 2' })).toContainText('Not answered')
  await expect(outcomes.filter({ hasText: 'Question 3' })).toContainText('Correct')

  // Nothing on this page may say what the right answer was.
  await expect(page.locator('body')).not.toContainText('acceptedAnswers')

  // Having a URL is the point of it: a refresh keeps the result.
  const resultUrl = page.url()
  await page.reload()
  await expect(page).toHaveURL(resultUrl)
  await expect(page.getByRole('heading', { name: 'Reading result' })).toBeVisible()
})

test('the console is not advertised to candidates', async ({ page, request }) => {
  const seedExam = await seedExamName(request)
  await page.goto('/')
  await expect(page.getByRole('link', { name: /admin/i })).toHaveCount(0)
})
