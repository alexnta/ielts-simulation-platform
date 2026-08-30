# Out of Scope for MVP

> **Superseded in places (2026-08-30).** Several entries below were built after
> this list was written, at the operator's request: candidate accounts and social
> login (Google), the admin authoring UI, PDF report generation, the IndexedDB
> replay queue, and Redis write-behind buffering. They are left in place as a
> record of what the MVP deliberately excluded, not as a description of what
> exists. Speaking, AI-assisted grading, General Training, payments, official
> score claims and kiosk lockdown remain genuinely out of scope.

The following items are intentionally deferred and must not expand the MVP acceptance target without an explicit scope decision:

- Speaking recording, playback, transcription, or assessment.
- Automatic or AI-assisted Writing grading.
- Automatic or AI-assisted Speaking grading.
- General Training IELTS.
- Candidate accounts, social login, and persistent user profiles.
- Admin web UI for authoring, editing, uploading, or publishing exam content.
- Payment, subscriptions, certificates, and institutional tenancy.
- Official IELTS score claims, official equivalence, or official certification.
- PDF report generation.
- Advanced analytics, history dashboards, and cohort reporting.
- Full offline operation and IndexedDB replay queue.
- Redis write-behind buffering and a background PostgreSQL flush worker, unless required by load testing.
- RabbitMQ or gRPC module extraction.
- Kiosk lockdown, browser-extension prevention, webcam monitoring, and comprehensive anti-cheating controls.
- Production-grade multi-region availability and autoscaling.
- Pixel-perfect copying of official IELTS interfaces, assets, or protected content.

These items may be planned as post-MVP increments after the core attempt, timing, persistence, scoring, and reporting flow has been verified.
