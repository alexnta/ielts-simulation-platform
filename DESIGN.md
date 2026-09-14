# Design

## Source of truth
- Status: Active. Last refreshed: 2026-09-14.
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

## Class workspace update (2026-09-13)
This section supersedes the earlier separate-teacher-console/non-API-change constraints for this
approved feature (including database migrations and new API contracts), not the exam workspace's interaction or visual rules.
- Primary navigation: Practice library, My classes, My results. `/classes` is the shared learner/
  teacher workspace; `/admin` remains platform administration and legacy staff compatibility.
- New learner accounts gain no global role. In a class show Owner / Teacher / Student from the
  server. A Teacher is that class's editor. Do not make users switch account modes.
- Classes: assignments are the default tab; teachers additionally see Papers, Members, Results.
  Owner alone can invite Teacher; teachers can invite Student. One primary action per surface.
- Public library remains public-only. Label Class only / Public separately from Draft / Published
  and Awaiting public approval. Class authoring defaults private; public requests require Admin.
- Invitations show class and role before explicit acceptance. Keep sign-in return intent without
  auto-accepting or exposing invitation tokens to third-party URLs. Offer readable copyable links.
- Authoring keeps the existing source-format tools, explicit validation/preview and truthful draft
  save states. Never claim autosaved data before a successful server response.
- Confirm removal/publication/permission-changing actions, not ordinary navigation or save.
- Reuse portal tokens and existing components; English product copy, accessible labels, responsive
  cards and wrapping tabs, empty/error/retry states. Do not change timed-exam chrome.


## Class portal visual alignment (2026-09-14)
- User reference is the current main practice library, not a new visual identity. Reuse its
  white brand/navigation header, account strip below the header, Georgia intro heading,
  `--portal-*` navy/teal/off-white palette and 1120px content container on all `/classes/**` pages.
- Share header markup between SkillLauncher and WorkspaceApp; keep main-library links and
  candidate history behavior, with the current destination indicated by `aria-current`.
- Remove the workspace-only gradient hero, bright cyan palette, pill buttons and heavy shadows.
  Match the library's restrained borders, 8px controls, 12–14px cards and 16–24px spacing.
- Keep class roles, explicit staff session, invitation acceptance, teacher tools, draft Save,
  report access and all API calls unchanged. No backend, persistence, proxy or exam-theme changes.
- Existing behavioral regressions are the baseline before edits. Add shared-header unit coverage
  and computed-style/browser checks comparing `/` with `/classes`; verify desktop1440, mobile390
  and narrow320, expanded sign-in, long names/invite links, keyboard focus and axe.
- This visual pass does not broaden role permissions or silently repair unrelated member-management
  behavior. No new fonts, assets or packages. Record local validation separately from production.
