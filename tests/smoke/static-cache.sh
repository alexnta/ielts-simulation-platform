#!/usr/bin/env bash
set -euo pipefail

IMAGE="${NGINX_IMAGE:-nginx:alpine}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
TMP_DIR="$(mktemp -d)"
CID=""
cleanup() {
  if [[ -n "${CID}" ]]; then docker rm -f "${CID}" >/dev/null 2>&1 || true; fi
  rm -rf "${TMP_DIR}"
}
trap cleanup EXIT

mkdir -p "${TMP_DIR}/html/assets" "${TMP_DIR}/html/media"
cat > "${TMP_DIR}/html/index.html" <<'HTML'
<!doctype html><html><head><script type="module" src="/assets/app-deadbeef.js"></script><link rel="stylesheet" href="/assets/app-deadbeef.css"></head><body>IELTS</body></html>
HTML
printf 'console.log("ielts");\n' > "${TMP_DIR}/html/assets/app-deadbeef.js"
printf 'body{color:#111}\n' > "${TMP_DIR}/html/assets/app-deadbeef.css"
printf '<svg xmlns="http://www.w3.org/2000/svg"/>\n' > "${TMP_DIR}/html/assets/logo.svg"
printf 'media\n' > "${TMP_DIR}/html/media/sample.txt"

docker run --rm --network none --add-host api:127.0.0.1 \
  -v "${ROOT_DIR}/frontend/ielts-web/nginx.conf:/etc/nginx/conf.d/default.conf:ro" \
  -v "${TMP_DIR}/html:/usr/share/nginx/html:ro" \
  "${IMAGE}" nginx -t >/dev/null

CID="$(docker run -d --network none --add-host api:127.0.0.1 \
  -v "${ROOT_DIR}/frontend/ielts-web/nginx.conf:/etc/nginx/conf.d/default.conf:ro" \
  -v "${TMP_DIR}/html:/usr/share/nginx/html:ro" \
  "${IMAGE}")"

fetch() {
  local path="$1"
  docker exec "${CID}" wget -S -O - "http://127.0.0.1${path}" 2>&1 || true
}

assert_contains() {
  local haystack="$1" needle="$2" label="$3"
  if [[ "${haystack}" != *"${needle}"* ]]; then
    printf 'missing %s: %s\n--- response ---\n%s\n' "${label}" "${needle}" "${haystack}" >&2
    exit 1
  fi
}

assert_not_contains() {
  local haystack="$1" needle="$2" label="$3"
  if [[ "${haystack}" == *"${needle}"* ]]; then
    printf 'unexpected %s: %s\n--- response ---\n%s\n' "${label}" "${needle}" "${haystack}" >&2
    exit 1
  fi
}

hashed_js="$(fetch /assets/app-deadbeef.js)"
assert_contains "${hashed_js}" 'HTTP/1.1 200 OK' 'hashed JS status'
assert_contains "${hashed_js}" 'Cache-Control: public, max-age=31536000, immutable' 'hashed JS immutable cache'
assert_contains "${hashed_js}" 'X-Frame-Options: DENY' 'hashed JS inherited security header'
assert_contains "${hashed_js}" 'Content-Security-Policy:' 'hashed JS CSP'

hashed_css="$(fetch /assets/app-deadbeef.css)"
assert_contains "${hashed_css}" 'HTTP/1.1 200 OK' 'hashed CSS status'
assert_contains "${hashed_css}" 'Cache-Control: public, max-age=31536000, immutable' 'hashed CSS immutable cache'

missing_hashed="$(fetch /assets/missing-deadbeef.js)"
assert_contains "${missing_hashed}" 'HTTP/1.1 404 Not Found' 'missing hashed asset 404'
assert_not_contains "${missing_hashed}" '<body>IELTS</body>' 'missing hashed asset must not serve SPA'
assert_not_contains "${missing_hashed}" 'max-age=31536000, immutable' 'missing hashed asset immutable cache'

spa_route="$(fetch /practice/results/123)"
assert_contains "${spa_route}" 'HTTP/1.1 200 OK' 'SPA route status'
assert_contains "${spa_route}" 'Cache-Control: no-cache' 'SPA revalidation cache'
assert_contains "${spa_route}" '<body>IELTS</body>' 'SPA route fallback body'
assert_contains "${spa_route}" 'X-Frame-Options: DENY' 'SPA security header'

index_html="$(fetch /index.html)"
assert_contains "${index_html}" 'Cache-Control: no-cache' 'index HTML revalidation cache'

plain_asset="$(fetch /assets/logo.svg)"
assert_contains "${plain_asset}" 'HTTP/1.1 200 OK' 'plain asset status'
assert_not_contains "${plain_asset}" 'max-age=31536000, immutable' 'plain asset must not be immutable'

printf 'static-cache smoke passed with %s\n' "${IMAGE}"
