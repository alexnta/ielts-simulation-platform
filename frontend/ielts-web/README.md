# IELTS candidate SPA and staff console

React 19, TypeScript and Vite. `src/main.tsx` mounts `App.tsx`; candidate routes live at `/`,
`/results/:attemptId` and `/reset-password`. `/admin/*` loads the staff console lazily.
The authoritative backend is the Java 25 API host in `../../backend/api`, not a .NET project.

## Local development

From this directory:

```bash
npm ci
VITE_API_PROXY_TARGET=http://localhost:5081 npm run dev
```

Start the API separately using the [root development instructions](../../README.md#development).
The API defaults to port **5081** (`IELTS_PORT` overrides it). Vite's existing fallback proxy is
5080, so set `VITE_API_PROXY_TARGET` explicitly as above. For a local Compose API, use 8091.
`VITE_API_URL` is an optional build-time API base; leave it unset for same-origin `/api` requests.
The development proxy covers `/api`; use the full nginx stack when verifying `/media`, CSP and
production caching. The API needs PostgreSQL and the configured Redis service for write-behind.

## Checks

```bash
npm run lint
npm test -- --maxWorkers=1 --minWorkers=1
npm run build                # TypeScript project check, then Vite production output
```

On a heavily contended host, a command-only `--testTimeout=30000` can distinguish test timeouts
from assertion failures; do not weaken committed assertions to conceal failures.
Browser and HTTP-delivery checks are documented in [`../../tests/README.md`](../../tests/README.md).

## Interaction and performance contracts

- The server owns deadlines, accepted answer sequences and submission. Only the countdown ticks
  each second; the whole question workspace must not rerender for that tick.
- Autosave keeps full answer/review snapshots. Local IndexedDB commit and latest server acceptance
  have separate status messages. Failed sync explicitly asks for Save to retry. The final-window
  scheduling optimization does not extend the deadline or guarantee delivery over a failed network.
- Listening uses a generated sound check before creating a fresh timed attempt. Resume uses the
  existing session/attempt; it never creates extra time. Playback controls preserve exam policy.
- Submit review preserves focus and reports unanswered/flagged counts. Reduced-motion preferences
  keep static timer warnings. Temporary result-load failures offer retry.
- Marking uses server-selected pages of complete sittings, not separate task fragments.
- `nginx.conf` makes hashed JS/CSS immutable, revalidates HTML and keeps missing assets as 404s.
  Building `dist/` does not update an already-running Docker image or live deployment.

See the [implementation and verification record](../../docs/ui-performance-improvements.md) and
[UI rules](../../.agent/ui-ux-rules.md) before changing exam interactions.
