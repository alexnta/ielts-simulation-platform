import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

const papers = ['Urban transport', 'Scientific discoveries'].map((name, index) => ({
  examId: `polish-${index}`, examVersionId: `polish-v${index}`, code: `READING-${index + 1}`,
  name, versionNumber: 1, sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 3, questionCount: 40 }],
}))

test('library cards, filter reset, optional account and keyboard focus work on desktop and mobile', async ({ page }, testInfo) => {
  await page.route('**/api/**', route => route.fulfill({ json: route.request().url().endsWith('/catalog/exams') ? papers : {} }))
  await page.goto('/')
  await expect(page.getByText('Showing 2 of 2 papers')).toBeVisible()
  await expect(page.getByText('READING-1', { exact: true })).toBeVisible()
  const cards = page.locator('.exam-list-item')
  expect((await cards.nth(0).boundingBox())!.y).toBeCloseTo((await cards.nth(1).boundingBox())!.y, 1)
  await page.getByRole('searchbox', { name: 'Search papers' }).fill('no matches')
  await page.getByRole('button', { name: 'Clear filters' }).click()
  await expect(cards).toHaveCount(2)
  await page.getByRole('searchbox', { name: 'Search papers' }).focus()
  await page.keyboard.press('Tab')
  expect(await page.locator(':focus').evaluate(el => getComputedStyle(el).outlineStyle)).not.toBe('none')
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('library-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.getByRole('button', { name: 'Sign in or create an account' }).click()
  await expect(page.getByRole('form', { name: 'Sign in', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.getByRole('button', { name: 'Cancel', exact: true }).click()
  await expect(cards).toHaveCount(2)
  await page.screenshot({ path: testInfo.outputPath('library-mobile.png'), fullPage: true })
})

test('staff sign-in is readable, exposes password visibility and preserves invalid-login feedback', async ({ page }, testInfo) => {
  let submitted: { email: string; password: string } | undefined
  await page.route('**/api/**', route => {
    if (route.request().url().endsWith('/admin/auth/login')) {
      submitted = route.request().postDataJSON()
      return route.fulfill({ status: 401, json: { error: 'Invalid email or password.' } })
    }
    return route.fulfill({ json: {} })
  })
  await page.goto('/admin/login')
  await expect(page.getByRole('button', { name: 'Sign out', exact: true })).toHaveCount(0)
  await page.getByLabel('Email', { exact: true }).fill('teacher@example.test')
  const password = page.getByLabel('Password', { exact: true })
  await password.fill(' exact password ')
  await page.getByRole('button', { name: 'Show password' }).click()
  await expect(password).toHaveAttribute('type', 'text')
  await page.getByRole('button', { name: 'Hide password' }).click()
  await expect(password).toHaveAttribute('type', 'password')
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('Incorrect email or password.')
  expect(submitted).toEqual({ email: 'teacher@example.test', password: ' exact password ' })
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await password.clear()
  await page.screenshot({ path: testInfo.outputPath('admin-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  const submitButton = page.getByRole('button', { name: 'Sign in', exact: true })
  await expect(submitButton).toBeVisible()
  const submitBounds = (await submitButton.boundingBox())!
  expect(submitBounds.y + submitBounds.height).toBeLessThanOrEqual(844)
  await page.screenshot({ path: testInfo.outputPath('admin-mobile.png'), fullPage: true })
})
