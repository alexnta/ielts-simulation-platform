# CD IELTS UI/UX Rules

## Core Layout

- Use a standalone React 19 SPA with TypeScript, Vite, and Tailwind CSS.
- Desktop exam workspace uses a split pane: passage and question areas scroll independently.
- Do not use one document-level scroll container for both panes.
- Preserve focus, current question, and pane scroll positions across part navigation and re-render.
- Responsive layouts may stack or tab panes on small screens, but must preserve the same question semantics and answer state.

## Top Bar

The top bar must provide:

- Candidate details appropriate to the product's privacy policy.
- Server-synchronized countdown timer, centered, large and bold.
- Visually distinct red flashing warning at 5 minutes, escalating to a faster pulse plus a triangle-alert icon and screen-reader text at 2 minutes, with a non-color alternative. (Decision 2026-08-27: matches real CD IELTS/Inspera behavior; supersedes the earlier 10/5 thresholds.)
- Connection state and autosave state.
- A manual "Save" action that flushes pending changes and replays local recovery batches.
- High contrast theme control.
- Standard, Large, and Extra Large font scaling control.
- Accessible focus order and keyboard operation.
- While Listening audio is playing, a pulsing "Audio is playing" indicator with the track title under the candidate identity.

The timer is display state only. Attempt expiry is always decided by the server.

## Bottom Navigation Palette

- Render question numbers for the whole section as a fixed bottom bar grouped by Part/Passage (Inspera-style); do not reintroduce the dark right sidebar for desktop.
- Distinguish unanswered, answered (accent underline), current (focus ring), and review-flagged (red flag icon on the tile) states without relying only on color; aria-labels carry the full state.
- Provide a review flag action per question.
- Provide section/part switching through the part tabs above the content area, according to the approved exam rules.
- Do not hide navigation behind a hover-only interaction.
- Keyboard users must be able to focus and activate every palette item.

## Split Panes

- Reading and Writing use a draggable divider between passage/prompt and questions/editor panes; keyboard (arrow keys, Home/End) and double-click reset are required alternatives.
- The ratio persists per browser (localStorage) and panes keep independent vertical scrolling.
- On small screens the panes may collapse to tabs; the resizer is hidden there.

## Annotations (Highlights and Notes)

- Highlights are created from text selection inside a single passage block; a popover offers the highlight action.
- Anchors are `{attemptId, partId, blockKey, quote, prefix, suffix}` text-quote/context anchors. Never pixel coordinates.
- Clicking (or keyboard-activating) a rendered highlight removes it.
- Notes are anchored to the part identity with a label, editable through the right-side notes panel opened from the part tabs row.
- Both are stored in the client's IndexedDB only (`ielts-annotations` database, stores `highlights` and `notes` keyed by attempt). They survive refresh on the same browser and are not synchronized to the server (decision 2026-08-27: practice-tool scope; revisit if cross-device resume is required).
- The product is a practice tool: do not block copy/paste or Ctrl+F (decision 2026-08-27). Revisit only if a proctored mode is introduced.

## Reading and Listening

- Passage and question pane must remain independently scrollable.
- Radio-style answers (MCQ, TFNG, YNNG) must support click-again-to-deselect; the cleared value is an empty string, which the Attempt mutation contract accepts. Keyboard users deselect with Space/Enter on the selected option.
- Matching drag/drop must support assign, replace where allowed, and drag-back-to-bank unassign.
- Every drag/drop action requires a keyboard alternative.
- Inline gap-fill inputs must be rendered as structured tokens inside the passage/summary without breaking line flow.
- Inputs need stable question/blank IDs, accessible labels, and deterministic answer serialization.
- Audio controls must show the approved play/pause/volume/progress behavior and handle CDN failure visibly.

## Writing

Use a textarea or controlled editor with the following browser behavior disabled:

```html
spellcheck="false"
autocorrect="off"
autocapitalize="off"
```

Also provide suitable autocomplete suppression and Grammarly-related data attributes as defense-in-depth. These are not a security guarantee against extensions.

Word count rules must be implemented once, tested independently, and shared by UI display and validation expectations. Handle Unicode whitespace, empty tokens, punctuation policy, hyphen/apostrophe policy, paste, and IME composition events.

## Themes and Scaling

Required themes:

- Standard.
- Yellow on Black.
- Black on Yellow.
- Blue on Light Blue.

Use CSS design tokens/variables rather than component-specific hardcoded colors. Font scaling must not clip content, remove focus indicators, or make navigation unusable. Validate contrast and focus visibility for every theme.

## Accessibility and Fidelity

- Preserve visible focus rings.
- Use semantic buttons, inputs, labels, landmarks, and live regions for timer/save status where appropriate.
- Provide non-color indicators for review, warning, and connection states.
- Test keyboard-only navigation and screen-reader labels.
- Validate against approved reference screenshots and behavior recordings. Visual similarity must not require copying assets or content without authorization.
