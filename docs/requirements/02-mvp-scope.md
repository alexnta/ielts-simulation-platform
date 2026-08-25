# MVP Scope

## Goal

Deliver a demonstrable end-to-end Academic IELTS practice simulation that can be started, completed, resumed, submitted, scored, and reviewed in approximately two weeks of focused development.

## In Scope

### Candidate Experience

- Landing page with product disclaimer and start action.
- Optional candidate display name; no account is required.
- Exam selection from published seeded exam versions.
- Start and resume an attempt.
- Navigate questions and mark questions for review.
- See autosave and connection status.
- Submit manually or be submitted automatically at expiry.
- View a basic practice result after grading.

### Exam Content

- Academic IELTS format.
- Listening with four parts when approved content is available; a single part is an acceptable first vertical slice.
- Reading with a passage and question area.
- Writing Task 1 and Task 2.
- Initial question types: multiple choice, true/false/not given, matching, and gap fill.
- Audio and passage content is seeded or supplied as local/static assets.

### Timing and Persistence

- Independent server-authoritative timers for Listening, Reading, and Writing.
- Refresh and reconnect resume from server state while the attempt is active.
- Debounced, batched answer persistence.
- Idempotent answer mutation and submit commands.
- Immutable submission snapshot.

### Scoring and Reporting

- Objective scoring for Listening and Reading.
- Versioned practice raw-score-to-band conversion may be displayed as an estimate.
- Writing content and word counts are stored and displayed as `Pending evaluation`.
- JSON result view; PDF is not required.

## MVP Quality Bar

The MVP must preserve exam-state integrity even if the UI is visually simple. A client clock, stale browser state, duplicate request, refresh, or late answer must not produce an invalid accepted submission.

## Scope Priorities

1. Attempt lifecycle, timer, answer ordering, submit, and recovery.
2. A complete candidate flow for Listening, Reading, and Writing.
3. Objective scoring and a basic report.
4. Accessible responsive UI and exam-workspace interaction.
5. Visual polish and optional resilience features.
