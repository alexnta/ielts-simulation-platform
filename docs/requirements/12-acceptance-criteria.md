# Acceptance Criteria

## Candidate Start

### AC-001: Create an attempt

- Given a published Academic exam version exists
- When an anonymous candidate starts a simulation
- Then the system creates one attempt in `Created` state
- And the attempt references the selected exam version
- And no answer key is returned

### AC-002: Start a section

- Given an attempt is in `Created` or resumable `InProgress` state
- When the candidate starts the current section
- Then the server records the UTC start time and target end time
- And the response contains the server time and deadline

## Answers and Recovery

### AC-003: Batch autosave

- Given an active attempt
- When the candidate changes one or more answers
- Then the client sends a debounced batch
- And the server validates the attempt and mutation sequence
- And the UI displays the accepted or rejected save state

### AC-004: Stale mutation

- Given sequence 10 has already been accepted
- When the server receives sequence 9 for the same answer
- Then sequence 9 does not overwrite sequence 10
- And the response identifies the conflict or stale sequence

### AC-005: Refresh

- Given an active attempt with accepted answers
- When the candidate refreshes the browser
- Then the server state and deadline are restored
- And accepted answers remain available

## Timer and Submission

### AC-006: Expired attempt

- Given the server time is at or after the target deadline
- When the candidate sends an answer or submit command
- Then the server rejects new answer changes
- And the attempt becomes or remains `Expired`
- And the accepted submission snapshot is finalized once

### AC-007: Idempotent submit

- Given an active attempt and idempotency key `K`
- When submit with `K` is processed twice
- Then only one submission snapshot is created
- And both calls return the same submission result

### AC-008: Submit race

- Given an answer batch and submit are received near the deadline
- When one transaction commits before the deadline
- Then that committed operation determines the accepted state
- And a later operation cannot mutate the finalized snapshot

## Scoring and Reporting

### AC-009: Objective scoring

- Given a submitted attempt with Listening and Reading answers
- When scoring completes
- Then the system stores raw scores using the exam-version rules
- And the result endpoint returns those raw scores
- And any band value is labeled as a practice estimate

### AC-010: Writing status

- Given a submitted Writing response
- When the candidate views the result
- Then Task 1 and Task 2 word counts are shown
- And the status is `Pending evaluation`
- And no unapproved automatic Writing score is shown

## Candidate Workspace

### AC-011: Navigation and review

- Given a section with multiple questions
- When the candidate navigates between questions
- Then answer state is preserved
- And the candidate can mark and unmark a question for review
- And palette states are available without relying only on color

### AC-012: Writing editor behavior

- Given the candidate opens a Writing task
- When they type or paste text
- Then the editor displays a tested word count
- And browser spellcheck, autocorrect, and autocapitalize are disabled
