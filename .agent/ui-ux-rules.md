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
- Server-synchronized countdown timer.
- Visually distinct red flashing warning at 10 minutes and 5 minutes, with a non-color alternative.
- Connection state and autosave state.
- High contrast theme control.
- Standard, Large, and Extra Large font scaling control.
- Accessible focus order and keyboard operation.

The timer is display state only. Attempt expiry is always decided by the server.

## Bottom Navigation Palette

- Display question numbers 1-40 for the relevant section where applicable.
- Distinguish unanswered, answered, current, and review-flagged states without relying only on color.
- Provide a review flag action.
- Provide section/part switching according to the approved exam rules.
- Do not hide navigation behind a hover-only interaction.
- Keyboard users must be able to focus and activate every palette item.

## Reading and Listening

- Passage and question pane must remain independently scrollable.
- Highlight selection is created from text selection and persisted using text quote/context anchors, not viewport coordinates.
- Notes must be anchored to a stable passage/question identity and recover after refresh.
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
