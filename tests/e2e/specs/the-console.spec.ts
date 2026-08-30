import { expect, test } from '@playwright/test'

const EMAIL = process.env.IELTS_ADMIN_EMAIL ?? 'admin@ielts.local'
const PASSWORD = process.env.IELTS_ADMIN_PASSWORD ?? 'local-admin-password'

/**
 * The console has no link from the candidate site and its own sign-in, so the
 * thing worth checking in a browser is that a member of staff can get in and
 * that a stranger cannot.
 */
test('staff sign in and reach the exam list', async ({ page }) => {
  await page.goto('/admin')
  await expect(page).toHaveURL(/\/admin\/login$/)

  await page.getByRole('textbox', { name: 'Email' }).fill(EMAIL)
  await page.getByRole('textbox', { name: 'Password' }).fill(PASSWORD)
  await page.getByRole('button', { name: 'Sign in' }).click()

  await expect(page).not.toHaveURL(/\/admin\/login$/)
  await expect(page.getByRole('navigation', { name: 'Admin' })).toBeVisible()
})

test('the console refuses a wrong password without saying what was wrong', async ({ page }) => {
  await page.goto('/admin')
  await page.getByRole('textbox', { name: 'Email' }).fill(EMAIL)
  await page.getByRole('textbox', { name: 'Password' }).fill('not-the-password')
  await page.getByRole('button', { name: 'Sign in' }).click()

  await expect(page).toHaveURL(/\/admin\/login$/)
  await expect(page.getByText(/invalid|incorrect|could not/i)).toBeVisible()
})
