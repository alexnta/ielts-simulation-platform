# Scope and Glossary

## Product Definition

The IELTS Simulation Platform is a browser-based practice application for the computer-delivered IELTS workflow. It provides a timed Academic IELTS simulation for Listening, Reading, and Writing, with automatic objective scoring for Listening and Reading.

The product is a practice simulator. It is not an official IELTS examination, an official test delivery system, or an official scoring service.

## MVP Scope Summary

- Academic IELTS only.
- Anonymous candidates with an optional display name.
- One or more pre-seeded exam versions; no administration UI is required.
- Listening, Reading, Writing Task 1, and Writing Task 2.
- Server-authoritative section timers.
- Batched autosave to PostgreSQL.
- Automatic Listening and Reading scoring.
- Writing submission storage without automatic grading.
- A basic result report.

## Glossary

| Term | Definition |
| --- | --- |
| Exam | A logical test definition, such as an Academic IELTS practice test. |
| Exam version | An immutable, publishable version of an exam's content and rules. |
| Section | Listening, Reading, or Writing. |
| Part | A subdivision of a section, such as Listening Part 1. |
| Question group | A set of questions sharing a passage, audio, or instruction. |
| Question | A single answerable item with a stable identifier. |
| Answer key | Catalog-owned grading data that must never be exposed to the SPA. |
| Candidate | An anonymous person taking a simulation attempt. |
| Attempt | A candidate's execution of one published exam version. |
| Answer mutation | A candidate change to an answer, identified by a client sequence. |
| Submission snapshot | The immutable accepted answer state captured at submission or expiry. |
| Raw score | The number of objectively correct answers in a section. |
| Band estimate | A versioned practice conversion from raw score to an indicative band. |
| Autosave | A batched persistence operation for accepted answer changes. |
