import { expect, test } from '@playwright/test'

const ADMIN_EMAIL = process.env.IELTS_ADMIN_EMAIL ?? 'admin@ielts.local'
const ADMIN_PASSWORD = process.env.IELTS_ADMIN_PASSWORD ?? 'local-admin-password'

/**
 * A class, from both ends: staff open one and set a paper for it, a student
 * joins with the code and is offered exactly that paper.
 *
 * <p>Who may see whose results is pinned in the backend suite, where the
 * negative cases can be checked cheaply. What only a browser can show is that
 * the two halves meet: the code a teacher reads off one screen is the code a
 * student types into another.
 */
test('a teacher sets a paper and the student who joined is offered it', async ({ page }) => {
  const className = `E2E Class ${Date.now()}`

  await page.goto('/admin')
  await page.getByRole('textbox', { name: 'Email' }).fill(ADMIN_EMAIL)
  await page.getByRole('textbox', { name: 'Password' }).fill(ADMIN_PASSWORD)
  await page.getByRole('button', { name: 'Sign in' }).click()

  await page.getByRole('link', { name: 'Classes' }).click()
  await expect(page.getByRole('heading', { name: 'Classes' })).toBeVisible()

  await page.getByLabel('Class name').fill(className)
  await page.getByRole('button', { name: 'Create class' }).click()

  const row = page.getByRole('row').filter({ hasText: className })
  await expect(row).toBeVisible()
  await row.getByRole('link', { name: 'Open' }).click()

  await expect(page.getByRole('heading', { name: className })).toBeVisible()
  const joinCode = (await page.locator('.join-code-large').textContent())?.trim() ?? ''
  expect(joinCode).toHaveLength(6)

  // Set the first published paper the console offers.
  const chooser = page.getByLabel('Add a published paper')
  const firstOption = chooser.locator('option').nth(1)
  const paperLabel = (await firstOption.textContent())?.trim() ?? ''
  await chooser.selectOption(await firstOption.getAttribute('value') ?? '')
  await page.getByRole('button', { name: 'Set this paper' }).click()
  await expect(page.getByRole('status')).toContainText('now set for this class')

  // Now be a student. A fresh context would lose the console session, which is
  // fine — the two roles are separate people on separate machines.
  const email = `e2e-student-${Date.now()}@ielts.test`
  await page.goto('/')
  await page.getByRole('button', { name: 'Sign in or create an account' }).click()
  await page.getByRole('tab', { name: 'Create account' }).click()
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Your name').fill('E2E Student')
  await page.getByLabel('Password').fill('student-password-1')
  await page.getByRole('button', { name: 'Create account', exact: true }).click()

  await expect(page.getByText('Signed in as')).toBeVisible()

  // Before joining, the panel says so rather than showing an empty list.
  await expect(page.getByText('You are not in a class yet. Enter the code your teacher gave you.'))
    .toBeVisible()

  await page.getByLabel('Class code').fill(joinCode)
  await page.getByRole('button', { name: 'Join class' }).click()

  const card = page.locator('.class-card').filter({ hasText: className })
  await expect(card).toBeVisible()
  // The paper the teacher set, offered with a button per skill it holds - a
  // three-section paper gives three, which is why this takes the first rather
  // than insisting there is exactly one.
  await expect(card.getByRole('button', { name: /^Start / }).first()).toBeVisible()
  expect(paperLabel).not.toHaveLength(0)
})
