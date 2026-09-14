import AxeBuilder from '@axe-core/playwright'
import { expect, test } from '@playwright/test'

const classroom = { classId: 'class-1', name: 'IELTS Friday', role: 'Owner', archived: false, studentCount: 1, assignmentCount: 0, createdAt: '2026-09-13T10:00:00Z' }
const profile = { candidateId: 'owner-1', email: 'owner@example.test', displayName: 'Class owner', createdAt: classroom.createdAt, lastLoginAt: null }

test('class workspace exposes clear roles and accessible desktop/mobile controls', async ({ page }, testInfo) => {
  await page.addInitScript(profile => {
    localStorage.setItem('ielts-candidate-token', 'workspace-test-token')
    localStorage.setItem('ielts-candidate-profile', JSON.stringify(profile))
  }, profile)
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname
    if (path === '/api/workspace/classes') return route.fulfill({ json: [classroom] })
    if (path === '/api/workspace/classes/class-1') return route.fulfill({ json: { ...classroom, assignments: [], members: [
      { actorKind: 'Candidate', actorId: 'owner-1', candidateId: 'owner-1', displayName: 'Class owner', email: profile.email, role: 'Owner' },
      { actorKind: 'Candidate', actorId: 'student-1', candidateId: 'student-1', displayName: 'Student One', email: 'student@example.test', role: 'Student' },
    ] } })
    if (path.endsWith('/invitations') && route.request().method() === 'POST') return route.fulfill({ json: { invitationId: 'invite-1', token: 'a'.repeat(64), role: 'Teacher', expiresAt: '2026-09-20T10:00:00Z' } })
    if (path.endsWith('/invitations')) return route.fulfill({ json: [] })
    if (path.endsWith('/papers')) return route.fulfill({ json: { papers: [] } })
    return route.fulfill({ json: [] })
  })
  await page.goto('/classes')
  await expect(page.getByRole('link', { name: 'IELTS Friday' })).toBeVisible()
  await expect(page.getByText('Owner', { exact: true })).toBeVisible()
  await page.getByLabel('Class name', { exact: true }).focus()
  await page.keyboard.press('Tab')
  expect(await page.locator(':focus').evaluate(el => getComputedStyle(el).outlineStyle)).not.toBe('none')
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('classes-desktop.png'), fullPage: true })
  await page.getByRole('link', { name: 'IELTS Friday' }).click()
  await page.getByRole('button', { name: 'Members', exact: true }).click()
  await expect(page.getByText('Student One', { exact: true })).toBeVisible()
  await expect(page.getByRole('combobox', { name: 'Role', exact: true })).toBeVisible()
  expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21aa']).analyze()).violations).toEqual([])
  await page.getByRole('button', { name: 'Create invite', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Copy invite' })).toBeVisible()
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('members-mobile.png'), fullPage: true })
})

test('student workspace hides editing and member management', async ({ page }) => {
  await page.addInitScript(profile => {
    localStorage.setItem('ielts-candidate-token', 'student-token')
    localStorage.setItem('ielts-candidate-profile', JSON.stringify(profile))
  }, { ...profile, candidateId: 'student-1' })
  await page.route('**/api/**', route => route.fulfill({ json: { ...classroom, role: 'Student', assignments: [], members: [] } }))
  await page.goto('/classes/class-1')
  await expect(page.getByText('Student', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Members', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Papers', exact: true })).toHaveCount(0)
  await expect(page.getByRole('link', { name: 'Mark Writing' })).toHaveCount(0)
  await expect(page.getByText('No papers have been assigned yet.')).toBeVisible()
})

test('invite uses authenticated POST preview and requires explicit acceptance', async ({ page }) => {
  await page.addInitScript(profile => {
    localStorage.setItem('ielts-candidate-token', 'invitee-token')
    localStorage.setItem('ielts-candidate-profile', JSON.stringify(profile))
  }, profile)
  let accepts = 0
  await page.route('**/api/**', route => {
    const request = route.request()
    if (request.url().endsWith('/invitations/preview')) {
      expect(request.method()).toBe('POST')
      expect(request.postDataJSON()).toEqual({ token: 'opaque-invitation' })
      expect(request.headers().authorization).toBe('Bearer invitee-token')
    }
    if (request.url().endsWith('/invitations/accept')) accepts += 1
    return route.fulfill({ json: { classId: classroom.classId, className: classroom.name, role: 'Teacher', expiresAt: '2026-09-20T10:00:00Z' } })
  })
  await page.goto('/classes/invite#token=opaque-invitation')
  await expect(page.getByRole('button', { name: 'Accept invitation' })).toBeVisible()
  expect(accepts).toBe(0)
  await page.getByRole('button', { name: 'Accept invitation' }).click()
  await expect(page.getByRole('button', { name: 'Open class' })).toBeVisible()
  expect(accepts).toBe(1)
})
