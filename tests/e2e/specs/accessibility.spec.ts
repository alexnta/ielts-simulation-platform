import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'
import { READING, seedExamName } from './seed-exam'

const ADMIN_EMAIL = process.env.IELTS_ADMIN_EMAIL ?? 'admin@ielts.local'
const ADMIN_PASSWORD = process.env.IELTS_ADMIN_PASSWORD ?? 'local-admin-password'

/**
 * NFR-A11Y-001 and -002 are Must requirements and were held up by hand: skip
 * links, dialog focus, aria-labels carrying state that colour alone does not.
 * Nothing checked they stayed true.
 *
 * <p>An automated scan does not prove a screen is usable - it cannot tell
 * whether a label makes sense, or whether the focus order is sane - so this is
 * a floor, not a ceiling. What it does catch is the regression: a contrast
 * change, a control that loses its name, a heading level that skips.
 */
async function violations(page: Page) {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze()
  return results.violations.map((violation) => ({
    id: violation.id,
    impact: violation.impact,
    nodes: violation.nodes.length,
    help: violation.help,
    example: violation.nodes[0]?.html?.slice(0, 120),
  }))
}

test('the practice library has no accessibility violations', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'Choose a skill to practise' })).toBeVisible()

  expect(await violations(page)).toEqual([])
})

test('the exam workspace has no accessibility violations', async ({ page, request }) => {
  const seedExam = await seedExamName(request)
  await page.goto('/')
  await page.locator('article.exam-list-item', { hasText: seedExam })
    .getByRole('button', { name: 'Start Reading' }).click()
  await expect(page.getByText(/Time left \d+:\d+/)).toBeVisible()

  expect(await violations(page)).toEqual([])
})

test('the submit dialog has no accessibility violations', async ({ page, request }) => {
  const seedExam = await seedExamName(request)
  await page.goto('/')
  await page.locator('article.exam-list-item', { hasText: seedExam })
    .getByRole('button', { name: 'Start Reading' }).click()
  await page.getByRole('radio', { name: READING.q1.radio }).check()
  await page.getByRole('button', { name: 'Submit', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeVisible()

  expect(await violations(page)).toEqual([])
})

test('the result page has no accessibility violations', async ({ page, request }) => {
  const seedExam = await seedExamName(request)
  await page.goto('/')
  await page.locator('article.exam-list-item', { hasText: seedExam })
    .getByRole('button', { name: 'Start Reading' }).click()
  await page.getByRole('radio', { name: READING.q1.radio }).check()
  await page.getByRole('button', { name: 'Submit', exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Submit test' }).click()
  await expect(page.getByRole('heading', { name: 'Reading result' })).toBeVisible()

  expect(await violations(page)).toEqual([])
})

test('the console has no accessibility violations', async ({ page }) => {
  await page.goto('/admin')
  await expect(page.getByRole('heading', { name: 'Admin sign in' })).toBeVisible()
  expect(await violations(page)).toEqual([])

  await page.getByRole('textbox', { name: 'Email' }).fill(ADMIN_EMAIL)
  await page.getByRole('textbox', { name: 'Password' }).fill(ADMIN_PASSWORD)
  await page.getByRole('button', { name: 'Sign in' }).click()
  await page.getByRole('link', { name: 'Classes' }).click()
  await expect(page.getByRole('heading', { name: 'Classes' })).toBeVisible()

  expect(await violations(page)).toEqual([])
})
