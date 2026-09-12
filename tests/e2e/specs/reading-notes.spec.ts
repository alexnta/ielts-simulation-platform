import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

test('Reading notes stay inline, save and recover answers, and work on a narrow screen', async ({ page }, testInfo) => {
  const questions = Array.from({ length: 6 }, (_, i) => ({
    id: `notes-q${i + 1}`, number: i + 1, type: 'GapFill',
    definitionJson: JSON.stringify({ prompt: `Duplicate prompt ${i + 1}`, blankId: `b${i}`, blanks: [{ id: `b${i}`, label: 'Answer' }] }),
  }))
  const group = {
    id: 'notes-group', title: 'short answer',
    instructions: 'Complete the notes below. Choose ONE WORD ONLY from the passage for each answer.\n\nTHE CITY RAILWAY\n\nThe problem\n• The (1) ......... grew rapidly.\n• Streets were busy.\n\nThe solution\n• Houses were built in the (2) .........\n• (3) ......... supported the railway.\n• The company needed (4) .........\n• Articles appeared in the (5) .........\n\nConstruction\n• The tunnel was covered with (6) .........',
    contentJson: JSON.stringify({ title: 'A city railway', blocks: [{ id: 'passage', type: 'paragraph', text: 'An original passage fixture for testing the layout of railway notes. These questions exercise typing, review flags, navigation and recovery without writing to a live database.' }] }),
    questions,
  }
  const section = { id: 'notes-section', type: 'Reading', durationSeconds: 3600, parts: [{ id: 'notes-part', number: 1, title: 'Passage 1', questionGroups: [group] }] }
  let answers: Record<string, string> = {}
  let reviewFlags: Record<string, boolean> = {}
  let sequence = 0
  const deadline = new Date(Date.now() + 3_600_000).toISOString()
  await page.route('**/api/**', async (route) => {
    const path = new URL(route.request().url()).pathname
    if (path.endsWith('/catalog/exams')) return route.fulfill({ json: [{ examId: 'notes-exam', examVersionId: 'notes-version', code: 'NOTES-TEST', name: 'Reading notes practice', versionNumber: 1, sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 1, questionCount: 6 }] }] })
    if (path.endsWith('/time')) return route.fulfill({ json: { serverNowUtc: new Date().toISOString() } })
    if (path.endsWith('/answers/batch')) {
      const batch = route.request().postDataJSON()
      answers = Object.fromEntries(batch.answerMutations.map((item: { questionId: string; value: string }) => [item.questionId, item.value]))
      reviewFlags = Object.fromEntries(batch.reviewMutations.map((item: { questionId: string; isFlagged: boolean }) => [item.questionId, item.isFlagged]))
      sequence = batch.sequence
      return route.fulfill({ json: { accepted: true, outcome: 'Accepted', status: 'InProgress', acceptedSequence: sequence } })
    }
    if (path.includes('/api/attempts')) return route.fulfill({ json: { attemptId: 'notes-attempt', status: 'InProgress', sectionType: 'Reading', serverNowUtc: new Date().toISOString(), targetEndAtUtc: deadline, answers, reviewFlags, lastAcceptedSequence: sequence, snapshot: { examName: 'Reading notes practice', sections: [section] } } })
    return route.fulfill({ json: {} })
  })

  await page.goto('/')
  await page.getByRole('button', { name: 'Start Reading', exact: true }).click()
  const notes = page.getByRole('region', { name: 'Reading questions' })
  await expect(notes.getByRole('heading', { name: 'Questions 1–6' })).toBeVisible()
  await expect(notes.getByRole('textbox')).toHaveCount(6)
  await expect(notes).not.toContainText('Duplicate prompt')
  await page.getByRole('button', { name: 'Question 2, not answered', exact: true }).click()
  const input = page.getByRole('textbox', { name: 'Question 2 answer', exact: true })
  await expect(input).toBeFocused()
  await input.fill('suburbs')
  await page.getByRole('button', { name: 'Mark question 2 for review', exact: true }).click()
  await expect.poll(() => answers['notes-q2']).toBe('suburbs')
  await expect.poll(() => reviewFlags['notes-q2']).toBe(true)
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('notes-desktop.png'), fullPage: true })

  await page.reload()
  await expect(input).toHaveValue('suburbs')
  await expect(page.getByRole('button', { name: 'Remove review flag for question 2' })).toHaveAttribute('aria-pressed', 'true')
  await page.setViewportSize({ width: 390, height: 844 })
  await page.getByRole('button', { name: /^Question 6, not answered/ }).click()
  await expect(page.getByRole('textbox', { name: 'Question 6 answer', exact: true })).toBeFocused()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('notes-mobile.png'), fullPage: true })
  await page.getByRole('button', { name: 'Settings', exact: true }).click()
  await page.locator('#setting-font').selectOption('extraLarge')
  for (const theme of ['standard', 'yellowBlack', 'blackYellow', 'blueLight']) {
    await page.getByLabel('Colours', { exact: true }).selectOption(theme)
    await expect(page.locator('.exam-shell')).toHaveAttribute('data-theme', theme)
    await expect(page.getByRole('textbox', { name: 'Question 6 answer', exact: true })).toBeEnabled()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  }
})
