# Domain and Business Rules

| ID | Rule |
| --- | --- |
| BR-CAT-001 | Only a published exam version can be selected for a new attempt. |
| BR-CAT-002 | A published exam version is immutable. Corrections create a new version. |
| BR-CAT-003 | An attempt is bound to one exam-version snapshot or content hash for its entire lifecycle. |
| BR-ATT-001 | The server is authoritative for attempt status, accepted answers, and deadlines. |
| BR-ATT-002 | An attempt cannot accept answers or submit after it is submitted or expired. |
| BR-ATT-003 | A client-provided remaining time or clock value is never used as an expiry decision. |
| BR-ANS-001 | A newer accepted sequence cannot be overwritten by an older sequence. |
| BR-ANS-002 | Repeating the same idempotency key produces the original command result. |
| BR-SUB-001 | Submission captures exactly one immutable snapshot of accepted answers. |
| BR-SUB-002 | The command that commits before the server deadline determines whether the answer or submit wins a race. |
| BR-SCORE-001 | Objective scoring uses the answer-key and normalization rules associated with the submitted exam version. |
| BR-SCORE-002 | Band estimates are versioned practice conversions, not official IELTS scores. |
| BR-PRIV-001 | Answer keys and hidden grading metadata are catalog/scoring data and are never included in candidate content responses. |
| BR-STORE-001 | Redis may buffer or cache state but is not the permanent source of truth. |
| BR-STORE-002 | Answer changes are persisted in batches; individual keystrokes are not written directly to PostgreSQL. |
