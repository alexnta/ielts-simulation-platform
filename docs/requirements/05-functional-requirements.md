# Functional Requirements

## Catalog

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-CAT-001 | The system shall expose published Academic exam versions available for practice. | Must |
| FR-CAT-002 | The system shall organize content as exam, version, section, part, question group, and question. | Must |
| FR-CAT-003 | The system shall validate exam content before publication. | Must |
| FR-CAT-004 | The system shall prevent changes to a published exam version used by an active or historical attempt. | Must |
| FR-CAT-005 | The system shall seed the initial exam content without requiring an admin UI. | Must |

## Candidate and Attempt

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-ATT-001 | The system shall allow an anonymous candidate to create an attempt for a published exam version. | Must |
| FR-ATT-002 | The system shall assign an attempt status from `Created`, `InProgress`, `Submitted`, or `Expired`. | Must |
| FR-ATT-003 | The system shall allow an active candidate to resume an attempt after refresh or reconnect. | Must |
| FR-ATT-004 | The system shall accept commands only while the attempt is eligible for that command. | Must |
| FR-ATT-005 | The system shall serialize answer acceptance, expiry, and submit operations per attempt. | Must |

## Timer

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-TIME-001 | The server shall store section start and target end timestamps in UTC. | Must |
| FR-TIME-002 | The server shall decide whether a command is before or after the deadline. | Must |
| FR-TIME-003 | The client shall synchronize its displayed countdown with server time. | Must |
| FR-TIME-004 | The system shall automatically expire and finalize an attempt when its deadline is reached. | Must |

## Answers and Autosave

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-ANS-001 | The client shall send answer changes in debounced batches rather than one database write per keystroke. | Must |
| FR-ANS-002 | Each answer mutation shall include a client instance identifier and monotonically increasing sequence. | Must |
| FR-ANS-003 | The server shall reject an older mutation from overwriting a newer accepted mutation. | Must |
| FR-ANS-004 | The system shall expose whether changes are pending, accepted, or rejected. | Must |
| FR-ANS-005 | The system shall persist the accepted answer state needed to resume an active attempt. | Must |

## Submission

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-SUB-001 | The candidate shall be able to submit an active attempt. | Must |
| FR-SUB-002 | Submit shall require an idempotency key and repeated requests shall be safe. | Must |
| FR-SUB-003 | Submission shall create one immutable accepted-answer snapshot. | Must |
| FR-SUB-004 | The system shall reject answer changes after the submission transaction wins the deadline race. | Must |

## Scoring and Reporting

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-SCORE-001 | The system shall objectively score submitted Listening answers. | Must |
| FR-SCORE-002 | The system shall objectively score submitted Reading answers. | Must |
| FR-SCORE-003 | The system may convert raw scores using a versioned practice conversion table. | Should |
| FR-SCORE-004 | The system shall not automatically grade Writing in the MVP. | Must |
| FR-REPORT-001 | The system shall expose a result view for a submitted attempt. | Must |
| FR-REPORT-002 | The result view shall show Writing word counts and a pending-evaluation status. | Must |

## User Interface

| ID | Requirement | Priority |
| --- | --- | --- |
| FR-UI-001 | Reading and relevant question areas shall be independently scrollable on desktop. | Must |
| FR-UI-002 | The candidate shall be able to navigate questions and mark them for review. | Must |
| FR-UI-003 | Writing shall provide separate Task 1 and Task 2 editors with word counts. | Must |
| FR-UI-004 | Writing inputs shall disable browser spellcheck, autocorrect, and autocapitalize. | Must |
| FR-UI-005 | The UI shall show timer, save, connection, and expiry states using text or accessible status indicators. | Must |
