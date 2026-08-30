import { expect, test } from '@playwright/test'
import { READING, SEED_EXAM_NAME } from './seed-exam'

/**
 * A candidate whose browser reloads mid-paper - a stray shortcut, a crash, a
 * flaky connection - must come back to the paper they were sitting, with the
 * answers they had given and the time they had left. Losing either is losing
 * the test, so this is pinned in the browser rather than only in a unit test.
 */
test('a refresh mid-paper keeps the answers and the clock', async ({ page }) => {
  await page.goto('/')
  await page.locator('article.exam-list-item', { hasText: SEED_EXAM_NAME })
    .getByRole('button', { name: 'Start Reading' }).click()

  const timer = page.getByText(/Time left \d+:\d+/)
  await expect(timer).toBeVisible()
  const started = await remainingSeconds(timer)

  await page.getByRole('radio', { name: READING.q1.radio }).check()
  await page.getByRole('textbox', { name: 'Answer' }).fill(READING.q3.text)
  await expect(page.getByText('Autosave: All changes saved')).toBeVisible()

  await page.reload()

  // Back in the paper, not back at the library.
  await expect(page.getByRole('radio', { name: READING.q1.radio })).toBeChecked()
  await expect(page.getByRole('textbox', { name: 'Answer' })).toHaveValue(READING.q3.text)

  // The countdown carried on across the reload rather than starting again.
  const afterReload = await remainingSeconds(page.getByText(/Time left \d+:\d+/))
  expect(afterReload).toBeLessThanOrEqual(started)
  expect(afterReload).toBeGreaterThan(started - 120)
})

async function remainingSeconds(timer: ReturnType<typeof Object>): Promise<number> {
  const text = await (timer as { textContent(): Promise<string | null> }).textContent()
  const [, minutes, seconds] = /(\d+):(\d+)/.exec(text ?? '') ?? []
  return Number(minutes) * 60 + Number(seconds)
}
