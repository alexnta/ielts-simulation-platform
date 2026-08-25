# Negative Prompts and Constraints

These rules are hard constraints unless an explicit architectural decision supersedes them.

## Forbidden Architecture and Persistence Patterns

- Do not use Razor Pages, Razor components, Blazor, MVC views, or server-rendered UI. The frontend is a separate React SPA.
- Do not place domain logic, database access, or scoring logic in the API host.
- Do not let one service read another service's PostgreSQL database.
- Do not use Redis as the permanent source of truth for attempts or scores.
- Do not write every keystroke directly to PostgreSQL.
- Do not use a client-side timer as the authority for expiry or submission.
- Do not accept client-provided `remainingSeconds`, `TargetEndAt`, or client time as a security decision.
- Do not mutate a published exam version used by an active or historical attempt.
- Do not send answer keys, grading rules, or hidden scoring metadata to the SPA.
- Do not publish an event without an outbox or equivalent reliability guarantee.
- Do not write event consumers that fail on duplicate delivery.
- Do not retry non-idempotent commands such as submit without an idempotency key.
- Do not mix RabbitMQ and Kafka as competing transports for the same workflow without a documented ordering/replay design.

## Frontend and Interaction Constraints

- Do not enable native browser spellcheck or autocorrect in Writing.
- Do not rely on browser extensions being fully blockable by JavaScript.
- Do not use raw unsanitized HTML or unsafe `dangerouslySetInnerHTML` for passage content.
- Do not persist highlight positions only as pixel coordinates.
- Do not use `contentEditable` for inline gap-fill unless a documented requirement makes it unavoidable.
- Do not destroy passage/question scroll positions during re-render.
- Do not implement drag-and-drop without unassign behavior and a keyboard-accessible alternative.
- Do not make a visual-only timer without a server synchronization path.

## Data and Security Constraints

- Validate JSONB question schemas at authoring/publish time and at service boundaries.
- Version Protobuf contracts, event schemas, grading rules, and band conversion tables.
- Sanitize HTML using an allowlist and apply CSP where applicable.
- Preserve correlation IDs across REST, gRPC, broker, and background-worker boundaries.
- Never log JWTs, answer keys, writing content, or sensitive candidate data unnecessarily.
- Store secrets outside source control.
- Do not claim official IELTS equivalence or official scoring without product/legal/domain approval.

## Required Review Triggers

Pause and record a decision before changing:

- A service boundary or database ownership.
- An event name, Protobuf field, or persistence schema.
- Timer, submit, expiry, or recovery semantics.
- Answer normalization or band conversion behavior.
- The accessibility/theme contract.
- The browser-control or anti-extension strategy.
