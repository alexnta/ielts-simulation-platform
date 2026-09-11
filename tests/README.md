# Tests that need a running stack

The unit tests live with the code they test - `backend` under Maven, the SPA
under Vitest. What is here needs the product actually running, because what it
checks is the product actually running.

Bring one up first:

```bash
docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build
```

## `smoke/` - is this deployment working?

One file, standard library only, no install. It sits a paper on the seeded
practice exam, has it marked, checks the mark, and then checks the things that
must not work: another candidate's paper, the console without a token, a
published version's source, guessing a staff password.

It also runs a class end to end — a Teacher account is created, opens a class, a
student joins with the code, a paper is set, the student sits it, and the
register carries the band — and then checks that a second teacher is told the
class does not exist, cannot read that student's report, and is not an editor.

```bash
python3 tests/smoke/smoke.py

IELTS_WEB=https://ielts.example.org IELTS_API=https://ielts.example.org \
  IELTS_ADMIN_EMAIL=... IELTS_ADMIN_PASSWORD=... python3 tests/smoke/smoke.py
```

It is safe to run against a real deployment: it creates attempts and two
candidate accounts, and changes nothing that already exists. It ends by spending
the staff sign-in allowance on purpose, so a run started inside the same minute
waits rather than reporting a failure that is really the rate limiter working.

## `e2e/` - can a person do it?

Playwright, against the same stack, in Chromium. The paper is sat by clicking:
answers, autosave, the submit confirmation, the result page, and coming back to
a paper after a refresh with the answers and the clock intact. One spec covers
the class loop across both halves of the product, because the code read off the
console screen being the code typed into the candidate one is the part only a
browser can show; who may see whose results is pinned in the backend suite,
where the negative cases are cheap.

```bash
cd tests/e2e
npm install
npx playwright install --with-deps chromium
npm test                       # or: E2E_BASE_URL=http://localhost:8090 npm test
```

One worker on purpose: sign-in is rate limited per caller per minute, and every
worker is the same caller.

`accessibility.spec.ts` runs an axe scan over the library, the exam workspace,
the submit dialog, the result page and the console, at WCAG 2.1 AA. It is a
floor rather than a proof: a scan cannot tell whether a label makes sense or
whether the focus order is sane, both of which were checked by hand. What it
catches is the regression - a colour darkened for a redesign, a control that
loses its name, a heading level that skips.

## Mocked UI regressions (no backend writes)

`e2e/specs/ui-improvements.spec.ts` intercepts every `/api/**` call with fixtures. Against a
production frontend build served locally, it checks dialog focus across timer ticks, reduced
motion, sound check before attempt creation, retryable results, desktop/mobile library search
and revealing/focusing the Writing editor from submit review on mobile.
Axe checks cover the library and submission dialog; screenshots are written to Playwright's
ignored `test-results/` directory. These are browser/UI checks, not proof of real submission,
grading or database recovery.

```bash
cd tests/e2e
npm run typecheck
E2E_BASE_URL=http://127.0.0.1:19090 npx playwright test specs/ui-improvements.spec.ts
```

Use a disposable frontend server at that URL. The existing full-stack browser tests still need
an isolated API/database and are separate from this mocked spec.

## `smoke/static-cache.sh` - are SPA cache headers safe?

A disposable nginx-only check for the frontend web-tier config. It mounts a tiny
fake Vite build into `nginx:alpine`, runs `nginx -t`, and checks headers from
inside a `--network none` container. It does not start the API and does not touch
any database or deployment.

```bash
tests/smoke/static-cache.sh
NGINX_IMAGE=nginx:1.27-alpine tests/smoke/static-cache.sh
```

The expected behaviour is narrow: content-hashed `/assets/*-<hash>.js` and
`.css` files get `Cache-Control: public, max-age=31536000, immutable`; missing
hashed assets return 404 instead of the SPA shell; `/index.html` and SPA routes
return `Cache-Control: no-cache`; security headers are still present on every
location that declares its own headers. API and media caching are not changed by
this check.

## `load/` - does autosave hold up a classroom?

k6. The default workload now mirrors the SPA autosave shape: each save is a
cumulative full snapshot of answers and review flags for one attempt, preserving
one `clientInstanceId`, monotonic `sequence`, and the same submit idempotency
pattern the browser uses. The 500 ms p95 autosave threshold remains the
NFR-PERF-001 assertion, and failed k6 checks also fail the run so HTTP 200
responses with rejected business outcomes are counted as failures. The harness
requires the operator to attest that the target is disposable; this guard is not
automatic isolation detection.

```bash
# Recommended only after starting an isolated stack with a throwaway database.
docker compose -f infra/compose/compose.yaml -p ielts-load up -d --build
BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable \
  VUS=30 DURATION=2m k6 run tests/load/autosave.js

# Selectable workload variants.
WORKLOAD=long-writing BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable \
  VUS=10 DURATION=1m k6 run tests/load/autosave.js
WORKLOAD=reconnect-replay BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable \
  VUS=10 DURATION=30s k6 run tests/load/autosave.js
WORKLOAD=submission-burst BASE_URL=http://localhost:8091 IELTS_LOAD_TARGET=disposable \
  VUS=30 k6 run tests/load/autosave.js

docker compose -f infra/compose/compose.yaml -p ielts-load down -v
```

Workloads:

- `autosave` (default): a classroom of candidates typing through the largest
  suitable Reading paper, sending cumulative full answer/flag snapshots every
  few questions.
- `long-writing`: uses a Writing section and progressively longer essay text so
  Redis/PostgreSQL see large answer values rather than short blanks only.
- `reconnect-replay`: sends several queued full snapshots back-to-back with the
  same client id and increasing sequence to approximate IndexedDB replay after a
  reconnect.
- `submission-burst`: each VU creates and saves exactly one attempt, waits for a
  shared wall-clock submit target from setup, then submits together. Set
  `SUBMISSION_BURST_PREP_SECONDS` when the isolated stack needs more or less
  preparation time before the synchronized submit.

This suite **writes real attempts and may submit them**. `BASE_URL` has no
default and `IELTS_LOAD_TARGET=disposable` is mandatory as an operator
attestation that the named target is disposable; it does not prove isolation by
itself. The script also refuses the known live tailnet URL. It is not part of the
pull-request build. The Actions tab (`Load test` workflow) starts its own
`ielts-load` compose project and sets the disposable guard for that isolated job.

The payload-shape helpers are checked without k6 or a running stack:

```bash
node --test tests/load/payload.test.mjs
```
