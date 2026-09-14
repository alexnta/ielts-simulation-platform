import { expect, test, type Page, type Route } from '@playwright/test'

const longClassName = 'IELTS Academic Writing and Speaking Intensive Friday Evening Class With A Very Long Name For Mobile Layout Checks'
const profile = {
  candidateId: 'owner-portal-style',
  email: 'owner.portal@example.test',
  displayName: 'Portal Owner',
  createdAt: '2026-09-14T09:00:00Z',
  lastLoginAt: null,
}

const papers = [
  {
    examId: 'portal-reading',
    examVersionId: 'portal-reading-v1',
    code: 'READING-PORTAL-1',
    name: 'Urban transport',
    versionNumber: 1,
    sections: [{ type: 'Reading', durationSeconds: 3600, partCount: 3, questionCount: 40 }],
  },
]

const classroom = {
  classId: 'class-portal-style',
  name: longClassName,
  role: 'Owner',
  archived: false,
  studentCount: 2,
  assignmentCount: 1,
  createdAt: '2026-09-14T09:00:00Z',
}

const classDetails = {
  ...classroom,
  assignments: [
    { examId: 'portal-reading', examVersionId: 'portal-reading-v1', examCode: 'READING-PORTAL-1', examName: 'Urban transport' },
  ],
  members: [
    { actorKind: 'Candidate', actorId: profile.candidateId, candidateId: profile.candidateId, displayName: profile.displayName, email: profile.email, role: 'Owner' },
    { actorKind: 'Candidate', actorId: 'student-long', candidateId: 'student-long', displayName: 'Student With An Extremely Long Display Name That Must Still Wrap Inside The Member Card', email: 'student.with.a.really.long.address.for.mobile.layout@example.test', role: 'Student' },
    { actorKind: 'Candidate', actorId: 'teacher-long', candidateId: 'teacher-long', displayName: 'Teacher Collaborator', email: 'teacher.portal@example.test', role: 'Teacher' },
  ],
}

async function signInCandidate(page: Page) {
  await page.addInitScript(savedProfile => {
    localStorage.setItem('ielts-candidate-token', 'portal-style-token')
    localStorage.setItem('ielts-candidate-profile', JSON.stringify(savedProfile))
  }, profile)
}

async function mockApi(page: Page) {
  await page.route('**/api/**', async (route: Route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname

    if (path === '/api/candidates/auth/providers') return route.fulfill({ json: { googleEnabled: false, passwordResetEnabled: false } })
    if (path === '/api/attempts/mine') return route.fulfill({ json: { attempts: [] } })
    if (path === '/api/classes/mine') return route.fulfill({ json: [] })
    if (path === '/api/catalog/exams') return route.fulfill({ json: papers })
    if (path === '/api/workspace/classes') return route.fulfill({ json: [classroom] })
    if (path === `/api/workspace/classes/${classroom.classId}`) return route.fulfill({ json: classDetails })
    if (path === `/api/workspace/classes/${classroom.classId}/papers`) return route.fulfill({ json: { papers } })
    if (path === `/api/workspace/classes/${classroom.classId}/results`) return route.fulfill({ json: { roster: classDetails.members, assignments: classDetails.assignments, cells: [] } })
    if (path === `/api/workspace/classes/${classroom.classId}/invitations` && request.method() === 'POST') {
      return route.fulfill({
        json: {
          invitationId: 'invite-long-token',
          token: 'invite-token-'.repeat(12),
          role: 'Student',
          expiresAt: '2026-09-21T09:00:00Z',
        },
      })
    }
    if (path === `/api/workspace/classes/${classroom.classId}/invitations`) return route.fulfill({ json: [] })
    return route.fulfill({ json: {} })
  })
}

async function portalStyleSnapshot(page: Page) {
  return page.evaluate(() => {
    const read = (selector: string, props: Array<keyof CSSStyleDeclaration>) => {
      const element = document.querySelector(selector)
      if (!element) throw new Error(`Missing ${selector}`)
      const style = getComputedStyle(element)
      return Object.fromEntries(props.map(prop => [prop, style[prop] as string]))
    }
    return {
      shell: read('.library-shell', ['backgroundColor', 'color', 'fontFamily']),
      header: read('.library-header', ['backgroundColor', 'borderBottomColor', 'minHeight']),
      brand: read('.library-brand strong', ['fontFamily', 'fontSize', 'fontWeight', 'color']),
      introH1: read('.library-intro h1', ['fontFamily', 'fontSize', 'fontWeight', 'lineHeight', 'color', 'letterSpacing']),
      accountName: read('.library-account-area .candidate-account-name', ['color']),
      accountLink: read('.library-account-area .candidate-account-link', ['color', 'minHeight']),
    }
  })
}

async function expectNoHorizontalOverflow(page: Page) {
  await expect.poll(async () => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), {
    message: 'document must not overflow horizontally',
  }).toBe(true)
}

test('classes portal shares the library shell styles and practice navigation state on desktop', async ({ page }, testInfo) => {
  const pageErrors: string[] = []
  page.on('pageerror', error => pageErrors.push(error.message))
  await signInCandidate(page)
  await mockApi(page)
  await page.setViewportSize({ width: 1440, height: 1000 })

  await page.goto('/')
  await expect(page.locator('.library-header')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Choose a skill to practise', level: 1 })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Practice library', exact: true })).toHaveAttribute('aria-current', 'page')
  await expect(page.getByRole('link', { name: 'My classes', exact: true })).not.toHaveAttribute('aria-current', 'page')
  const libraryStyles = await portalStyleSnapshot(page)
  await page.screenshot({ path: testInfo.outputPath('portal-library-desktop.png'), fullPage: true })

  await page.goto('/classes')
  await expect(page.locator('.library-header')).toBeVisible()
  await expect(page.locator('.workspace-content')).toBeVisible()
  await expect(page.locator('.workspace-panel')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Your learning workspace', level: 1 })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Practice library', exact: true })).not.toHaveAttribute('aria-current', 'page')
  await expect(page.getByRole('link', { name: 'My classes', exact: true })).toHaveAttribute('aria-current', 'page')
  expect(await portalStyleSnapshot(page)).toEqual(libraryStyles)
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-desktop.png'), fullPage: true })
  expect(pageErrors).toEqual([])
})

test('classes landing keeps the shared account area readable and overflow-free on mobile', async ({ page }, testInfo) => {
  await mockApi(page)
  await page.setViewportSize({ width: 390, height: 844 })

  await page.goto('/classes')
  await expect(page.locator('.library-header')).toBeVisible()
  await expect(page.locator('.library-account-area')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Your learning workspace', level: 1 })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Sign in or create an account' })).toBeVisible()
  await expectNoHorizontalOverflow(page)

  await page.getByRole('button', { name: 'Sign in or create an account' }).click()
  await expect(page.getByRole('form', { name: 'Sign in', exact: true })).toBeVisible()
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-sign-in-mobile-390.png'), fullPage: true })

  await page.setViewportSize({ width: 320, height: 844 })
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-sign-in-mobile-320.png'), fullPage: true })
})

test('class detail tabs, member invite link and long content stay inside the portal layout on mobile', async ({ page }, testInfo) => {
  await signInCandidate(page)
  await mockApi(page)
  await page.setViewportSize({ width: 390, height: 844 })

  await page.goto(`/classes/${classroom.classId}`)
  await expect(page.locator('.workspace-content')).toBeVisible()
  await expect(page.locator('.workspace-panel')).toBeVisible()
  await expect(page.getByRole('heading', { name: longClassName })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Assignments', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Papers', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Members', exact: true })).toBeVisible()
  await expectNoHorizontalOverflow(page)

  await page.getByRole('button', { name: 'Members', exact: true }).click()
  await expect(page.getByText('Student With An Extremely Long Display Name', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: 'Create invite', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Copy invite' })).toBeVisible()
  await expect(page.getByText('invite-token-', { exact: false })).toBeVisible()
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-members-mobile-390.png'), fullPage: true })

  await page.setViewportSize({ width: 320, height: 844 })
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-members-mobile-320.png'), fullPage: true })
})

test('class paper authoring surface inherits portal colors on narrow mobile', async ({ page }, testInfo) => {
  await signInCandidate(page)
  await mockApi(page)
  await page.setViewportSize({ width: 390, height: 844 })

  await page.goto(`/classes/${classroom.classId}/papers/new`)
  await expect(page.locator('.library-header')).toBeVisible()
  await expect(page.getByRole('tab', { name: 'Upload JSON file' })).toBeVisible()
  const buildByHand = page.getByRole('tab', { name: 'Build by hand' })
  await expect(buildByHand).toBeVisible()
  await buildByHand.click()
  await expect(buildByHand).toHaveAttribute('aria-selected', 'true')

  const colors390 = await page.evaluate(() => {
    const activeTab = document.querySelector('.admin-tabs button.active')
    const primaryButton = document.querySelector('.admin-primary')
    const styleOf = (element: Element | null, selector: string) => {
      if (!element) throw new Error(`Missing ${selector}`)
      return getComputedStyle(element)
    }
    return {
      activeTabBackground: styleOf(activeTab, '.admin-tabs button.active').backgroundColor,
      primaryBackground: styleOf(primaryButton, '.admin-primary').backgroundColor,
    }
  })
  expect(colors390).toEqual({
    activeTabBackground: 'rgb(21, 54, 74)',
    primaryBackground: 'rgb(17, 107, 101)',
  })
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-authoring-mobile-390.png'), fullPage: true })

  await page.setViewportSize({ width: 320, height: 844 })
  await expectNoHorizontalOverflow(page)
  await page.screenshot({ path: testInfo.outputPath('portal-classes-authoring-mobile-320.png'), fullPage: true })
})
