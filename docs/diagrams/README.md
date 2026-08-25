# Project Diagrams

These diagrams describe the approved MVP baseline for the IELTS Simulation Platform. The source files use the Draw.io `.drawio` XML format and can be opened with [diagrams.net](https://app.diagrams.net/), Draw.io Desktop, or a compatible editor.

## Diagram Index

- [`system-architecture.drawio`](./system-architecture.drawio): runtime shape, module boundaries, and infrastructure.
- [`mvp-user-flow.drawio`](./mvp-user-flow.drawio): candidate's end-to-end MVP journey.
- [`attempt-lifecycle.drawio`](./attempt-lifecycle.drawio): attempt states, timer authority, answer acceptance, and submission.
- [`data-model.drawio`](./data-model.drawio): core aggregates and module-owned persistence.

## Source of Truth

- Product scope and acceptance criteria: [`../requirements/`](../requirements/README.md).
- Architecture and module boundaries: [`../../.agent/architecture.md`](../../.agent/architecture.md).
- The diagrams are explanatory views. If a diagram conflicts with a versioned requirement or architecture rule, the written requirement is authoritative.

## Editing Rules

- Keep diagrams aligned with the MVP requirements before adding post-MVP infrastructure.
- Mark deferred capabilities as `Future` or `Optional`; do not imply that they are required for the first vertical slice.
- Update the related requirements or architecture document when changing a boundary, state transition, or persistence ownership rule.
