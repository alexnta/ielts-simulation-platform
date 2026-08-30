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

## `load/` - does autosave hold up a classroom?

k6. Thirty candidates typing into the same Reading paper at once, asserting
NFR-PERF-001 - a batch back inside 500 ms at the 95th percentile - rather than
hoping for it.

```bash
k6 run tests/load/autosave.js
VUS=30 DURATION=2m k6 run tests/load/autosave.js
```

This one **writes a lot of attempts**, so point it at a stack whose database you
are happy to fill. It is not part of the pull-request build; CI runs it from the
Actions tab (`Load test` workflow) when someone asks for it.
