import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

const sections = ['Reading', 'Listening', 'Writing'].map((type) => ({ type, durationSeconds: 3600, partCount: 1, questionCount: 1 }))
const paper = { examId: 'ui-exam', examVersionId: 'ui-version', code: 'UI-TEST', name: 'UI practice', versionNumber: 1, sections }

async function mockPlatform(page: Page, sectionType: 'Reading' | 'Writing' = 'Reading') {
  let creates = 0
  let answer = ''
  let accepted = 0
  const started = Date.now()
  const attempt = () => ({
    attemptId: 'ui-attempt', status: 'InProgress', sectionType, answers: answer ? { q1: answer } : {}, reviewFlags: {}, lastAcceptedSequence: accepted,
    serverNowUtc: new Date().toISOString(), targetEndAtUtc: new Date(started + 119_000).toISOString(),
    snapshot: { examName: 'UI practice', sections: [{ id: 'section', type: sectionType, durationSeconds: 3600, parts: [{ id: 'p1', number: 1, title: 'Passage 1', questionGroups: [{
      id: 'g1', title: 'Complete the sentence', instructions: 'Write one word.',
      contentJson: JSON.stringify({ kind: 'passage', blocks: [{ id: 'b1', type: 'paragraph', text: 'A short original passage for the browser regression test.' }] }),
      questions: [{ id: 'q1', number: 1, type: sectionType === 'Writing' ? 'Essay' : 'GapFill', definitionJson: JSON.stringify({ prompt: 'The answer is', blankId: 'blank1', task: 1, minimumWords: 150 }) }],
    }] }] }] },
  })
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/catalog/exams')) return route.fulfill({ json: [paper] })
    if (path.endsWith('/time')) return route.fulfill({ json: { serverNowUtc: new Date().toISOString() } })
    if (path.endsWith('/answers/batch')) {
      const batch = route.request().postDataJSON()
      answer = batch.answerMutations.find((item: { questionId: string }) => item.questionId === 'q1')?.value ?? answer
      accepted = Math.max(accepted, batch.sequence)
      return route.fulfill({ json: { accepted: true, outcome: 'Accepted', status: 'InProgress', acceptedSequence: accepted } })
    }
    if (path === '/api/attempts' && route.request().method() === 'POST') creates++
    if (path.includes('/api/attempts')) return route.fulfill({ json: attempt() })
    return route.fulfill({ json: {} })
  })
  return { creates: () => creates }
}

test('submission review keeps keyboard focus across timer ticks and honors reduced motion', async ({ page }) => {
  await mockPlatform(page)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/')
  await page.getByRole('button', { name: 'Start Reading', exact: true }).click()
  const timer = page.getByRole('timer')
  await expect(timer).toContainText('Time left')
  expect(await timer.evaluate((element) => getComputedStyle(element).animationName)).toBe('none')
  await page.getByRole('button', { name: 'Submit', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toContainText('1 unanswered question')
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  const submit = dialog.getByRole('button', { name: 'Submit test', exact: true })
  await submit.focus()
  await page.waitForTimeout(2200)
  await expect(submit).toBeFocused()
  const last = dialog.getByRole('button', { name: 'Keep working', exact: true })
  await last.focus()
  await page.keyboard.press('Tab')
  await expect(dialog.getByRole('button', { name: 'Review answers' })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(dialog).not.toBeVisible()
  await expect(page.getByRole('button', { name: 'Submit', exact: true })).toBeFocused()
})

test('Listening sound check happens before any timed attempt is created', async ({ page }) => {
  const platform = await mockPlatform(page)
  await page.goto('/')
  await page.getByRole('button', { name: 'Listening', exact: true }).click()
  await page.getByRole('button', { name: 'Start Listening', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toContainText('Before you start')
  expect(platform.creates()).toBe(0)
  await expect(dialog.getByRole('button', { name: 'Continue to Listening' })).toBeDisabled()
  await dialog.getByRole('button', { name: 'Play test sound', exact: true }).click()
  await dialog.getByRole('checkbox').check()
  await dialog.getByRole('button', { name: 'Continue to Listening' }).click()
  await expect(dialog).not.toBeVisible()
  expect(platform.creates()).toBe(1)
})

test('a temporary result failure offers retry instead of claiming the result is missing', async ({ page }) => {
  await mockPlatform(page)
  await page.route('**/api/attempts/retry-attempt', (route) => route.fulfill({ status: 503, json: {} }))
  await page.goto('/results/retry-attempt')
  await expect(page.getByRole('button', { name: /try again|retry/i })).toBeVisible()
  await expect(page.getByText('That result is not available')).not.toBeVisible()
})


test('library search stays usable on desktop and mobile', async ({ page }, testInfo) => {
  await mockPlatform(page)
  await page.goto('/')
  await expect(page.getByRole('button', { name: 'Start Reading' })).toBeVisible()
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('library-desktop.png'), fullPage: true })
  const search = page.getByRole('searchbox', { name: 'Search papers' })
  await search.fill('does-not-exist')
  await expect(page.getByRole('button', { name: 'Start Reading' })).toHaveCount(0)
  await search.fill('UI-TEST')
  await expect(page.getByRole('button', { name: 'Start Reading' })).toBeVisible()
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(search).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('library-mobile.png'), fullPage: true })
})


test('review answers opens and focuses the Writing editor on mobile', async ({ page }) => {
  await mockPlatform(page, 'Writing')
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/')
  await page.getByRole('button', { name: 'Writing', exact: true }).click()
  await page.getByRole('button', { name: 'Start Writing', exact: true }).click()
  const answer = page.getByRole('textbox', { name: 'Writing Task 1 answer' })
  await expect(answer).not.toBeVisible()
  await page.getByRole('button', { name: 'Submit', exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Review answers' }).click()
  await expect(answer).toBeVisible()
  await expect(answer).toBeFocused()
})
