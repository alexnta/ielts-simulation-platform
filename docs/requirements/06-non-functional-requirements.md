# Non-Functional Requirements

| ID | Requirement | Priority |
| --- | --- | --- |
| NFR-SEC-001 | The SPA shall never receive answer keys, hidden grading rules, or private scoring metadata before the allowed review stage. | Must |
| NFR-SEC-002 | The API shall validate all client-provided identifiers, sequences, payloads, and content types. | Must |
| NFR-SEC-003 | Logs shall not unnecessarily contain answer keys, Writing content, tokens, or sensitive candidate data. | Must |
| NFR-DATA-001 | Published exam versions and submission snapshots shall be immutable. | Must |
| NFR-DATA-002 | PostgreSQL shall be the durable source of truth for accepted attempt and score data. | Must |
| NFR-REL-001 | Duplicate answer and submit commands shall be safe and deterministic. | Must |
| NFR-REL-002 | The system shall preserve accepted answer ordering using server validation and sequence numbers. | Must |
| NFR-PERF-001 | A normal answer batch should receive an API response within 500 ms under the local MVP target load. | Should |
| NFR-PERF-002 | The UI shall remain usable on current desktop and mobile Chromium-based browsers. | Must |
| NFR-A11Y-001 | All core flows shall be operable by keyboard with visible focus indicators. | Must |
| NFR-A11Y-002 | Timer warnings, save state, review state, and connection state shall not rely on color alone. | Must |
| NFR-UX-001 | Refresh and reconnect shall restore server state without resetting the current accepted attempt. | Must |
| NFR-UX-002 | The UI shall provide standard, large, and extra-large text scaling and the approved high-contrast themes. | Should |
| NFR-UX-003 | All user-facing UI copy (candidate and admin) shall be in English; dates shall use the en-US format. | Must |
| NFR-OPS-001 | The API shall expose health endpoints and structured correlation-aware logs. | Must |
| NFR-OPS-002 | The application shall be runnable with the repository's documented local dependency setup. | Must |
| NFR-LEGAL-001 | Product copy shall describe scores as practice estimates and shall not claim official IELTS equivalence. | Must |
