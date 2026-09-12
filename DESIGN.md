# Design

## Source of truth
- Status: Active. Last refreshed: 2026-09-12.
- Primary surfaces: candidate library, staff sign-in, existing timed exam workspaces.
- Evidence: `.agent/ui-ux-rules.md`, `src/SkillLauncher.tsx`, `src/index.css`,
  `src/libraryEnhancements.css`, `src/admin/{AdminApp,LoginPage}.tsx` under `frontend/ielts-web`.
  Live baseline screenshots: `.omx/ui-polish/before-{library,admin}.png`.
- Observed: contiguous long paper list, detached account strip before branding, redundant
  signed-out logout control, low hierarchy in staff sign-in. No external brand assets supplied.

## Brand
- Calm academic workspace: navy, restrained teal, off-white, clear typographic hierarchy.
- Trust through accurate durations, descriptive actions and honest save status, not fake metrics.
- Avoid gradients, decorative animation, oversized marketing imagery and official IELTS claims.

## Product goals
- Make available papers easy to compare, search and start; make account entry understandable.
- Non-goals: rewrite exam layout/state, change scoring, add content or install dependencies.
- Success: readable desktop/mobile screens, keyboard-visible focus, passing regression and axe checks.

## Personas and jobs
- Candidates choose a skill, find a paper, optionally sign in and practise under a timer.
- Teachers/admins sign in to manage content and classes. Their console remains separate.
- Shared school computers and narrow/mobile screens require explicit labels and forgiving layout.

## Information architecture
- Candidate: brand header, optional account area, intro/name, skill navigation, filters, papers;
  signed-in classes/history remain available after the library, with header jump links,
  not above the site header.
- Staff: separate `/admin/login`, then role-aware existing navigation; no candidate-to-admin promotion.
- Paper hierarchy: skill/category, title, paper code, duration/parts/questions, primary start action.

## Design principles
- Clarity before decoration; one main start action per paper.
- Preserve proven exam interactions and current IDs/contracts.
- Use two-column cards on wide screens to reduce scanning distance; one column on mobile.

## Visual language
- Portal color tokens: navy #15364a, teal #116b65, background #f3f6f7,
  text #183344, secondary #526775, border #d4dfe4, white surface.
- Typography: system sans for controls/body; Georgia for restrained large headings.
- Spacing: 4/8px rhythm, 16–24px card gaps, maximum content width 1120px.
- Shape: 10–16px radii; subtle border/elevation, no decorative shadows on every element.
- Motion: none required; respect reduced motion. Icons use installed lucide-react only.

## Components
- Reuse SkillLauncher, CandidateAccountPanel, existing buttons/inputs and icon library.
- Refine paper cards, skill navigation, filter counts/reset, staff password visibility.
- Portal CSS owns `--portal-*`; `.exam-shell` retains its existing theme tokens unchanged.
- Preserve loading, disabled and error states; do not substitute visual state for server truth.

## Accessibility
- WCAG 2.1 AA checks on changed entry surfaces; visible keyboard focus for links and controls.
- Semantic labels and headings; password toggle announces its action and keeps exact input value.
- No color-only status; result counts announce politely without re-announcing all paper content.
- Desktop and mobile controls remain operable without hover; aim for 44px controls.

## Responsive behavior
- Check 1440px desktop and 390px mobile; wrapping also supports 320px and browser zoom.
- Two-column papers above 900px; single-column below. Skill controls wrap rather than clipping.
- Account forms and headers must expand vertically; no fixed heights that clip text.

## Interaction states
- Loading/busy: retain existing Preparing/sign-in progress and disable duplicate submissions.
- Empty/search: distinguish no published content from no matches; provide Clear filters.
- Error: preserve actionable server/network messages and retry by existing controls.
- Success: existing account navigation/save behavior; do not invent progress or scores.
- Offline: existing messages retained; no claim that offline data is already saved to server.

## Content voice
- Plain English in the product, concise task-specific copy. Explain optional accounts without gating.
- Keep Reading/Listening/Writing/Full test/Speaking and existing test names consistent.

## Implementation constraints
- React 19/TypeScript/Vite, existing CSS/Tailwind; no new packages, fonts or remote assets.
- Backend host remains `backend/api`; no API/config/database changes for this pass.
- Regression tests precede changed behavior. Verify unit tests, lint/build, browser/a11y and screenshots.
- Preserve existing uncommitted Reading repair and production data. Rollout only after verification,
  carrying forward this thread's explicit request to deploy completed UI work.

## Open questions
- Brand identity is assumed from academic product context; no external brand guide supplied.
- Exam-chrome redesign and remaining admin workflow polish are deferred, not implied complete.
