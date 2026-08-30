#!/usr/bin/env python3
"""Smoke test for a running IELTS platform.

Exercises the paths a candidate and a member of staff actually take, against a
stack that is already up: sit a paper, have it marked, read the result, and be
refused everything that belongs to somebody else. It is deliberately dependency
free - one file, standard library only - so it can be pointed at a container
stack in CI, at a laptop, or at a deployment, without installing anything.

    python3 tests/smoke/smoke.py

    IELTS_WEB=https://ielts.example.org IELTS_API=https://ielts.example.org \\
        IELTS_ADMIN_EMAIL=... IELTS_ADMIN_PASSWORD=... python3 tests/smoke/smoke.py

The graded run uses the seeded practice exam, whose answer keys are in
CatalogSeedData - so nothing here needs a content file that only exists on one
machine. Exits non-zero if any check fails.
"""

import datetime
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

WEB = os.environ.get("IELTS_WEB", "http://localhost:8090")
API = os.environ.get("IELTS_API", "http://localhost:8091")
ADMIN_EMAIL = os.environ.get("IELTS_ADMIN_EMAIL", "admin@ielts.local")
ADMIN_PASSWORD = os.environ.get("IELTS_ADMIN_PASSWORD", "local-admin-password")

# The seeded practice exam, and the answers CatalogSeedData gives its Reading
# section. Question 4 is left wrong on purpose: a marker that says everything is
# correct is not a marker.
# By id, not by code. The id is the seeded exam's identity and never moves; the
# code is a label an administrator may change, and the library is ordered by it -
# so moving a four-question demo out from above the real papers is a reasonable
# thing for them to have done.
SEED_EXAM_ID = "10000000-0000-0000-0000-000000000001"
SEED_EXAM_CODE = "ACADEMIC-PRACTICE-001"
SEED_READING_ANSWERS = {1: "False", 2: "resources", 3: "food", 4: "social"}
ANSWER_CORRECTLY_UP_TO = 3

results = []


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(f"  [{'PASS' if ok else 'FAIL'}] {name}" + (f" - {detail}" if detail else ""))
    return ok


def call(method, path, body=None, token=None, base=None, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request((base or API) + path, data=data, method=method)
    if data:
        request.add_header("Content-Type", "application/json")
    if token:
        request.add_header("Authorization", "Bearer " + token)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            raw = response.read()
            text = raw.decode(errors="replace")
            return response.status, (json.loads(text) if text.strip().startswith(("{", "[")) else {"raw": text})
    except urllib.error.HTTPError as error:
        text = error.read().decode(errors="replace")
        try:
            return error.code, json.loads(text)
        except ValueError:
            return error.code, {"raw": text[:200]}
    except OSError as error:
        return 0, {"raw": str(error)}


def auth_call(method, path, body=None, token=None):
    """As call(), but waits out the sign-in rate limiter rather than failing.

    Sign-in is limited per caller per minute. A second run inside that minute -
    or a retry in CI - would otherwise report a broken product when what it hit
    was the product working.
    """
    status, payload = 0, {}
    for _ in range(19):
        status, payload = call(method, path, body, token)
        if status != 429:
            return status, payload
        time.sleep(5)
    return status, payload


def wait_for(path, base=None, seconds=180):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        status, _ = call("GET", path, base=base)
        if status == 200:
            return True
        time.sleep(2)
    return False


print(f"\nWeb {WEB}\nAPI {API}\n")
if not wait_for("/health/live"):
    print("The API never became reachable. Nothing else can be checked.")
    sys.exit(1)

print("=== Infrastructure ===")
status, payload = call("GET", "/health/live")
check("liveness answers Healthy", status == 200 and payload.get("raw") == "Healthy", f"HTTP {status}")

status, payload = call("GET", "/actuator/health")
check("aggregate health is UP", status == 200 and payload.get("status") == "UP",
      f"HTTP {status} status={payload.get('status')}")

status, payload = call("GET", "/api/time")
skew = None
if status == 200:
    served = datetime.datetime.fromisoformat(payload["serverNowUtc"].replace("Z", "+00:00"))
    skew = abs((datetime.datetime.now(datetime.timezone.utc) - served).total_seconds())
check("server clock is within 5s of this machine", skew is not None and skew < 5,
      f"{skew:.1f}s" if skew is not None else f"HTTP {status}")

status, _ = call("GET", "/", base=WEB)
check("the SPA is served", status == 200, f"HTTP {status}")
status, _ = call("GET", "/results/00000000-0000-0000-0000-000000000000", base=WEB)
check("a deep link falls through to the SPA", status == 200, f"HTTP {status}")

print("\n=== Catalog ===")
status, exams = call("GET", "/api/catalog/exams")
check("published exams are listed", status == 200 and isinstance(exams, list) and exams,
      f"{len(exams) if isinstance(exams, list) else 0} exams")

target = next((exam for exam in exams if exam["examId"] == SEED_EXAM_ID),
              next((exam for exam in exams if exam["code"] == SEED_EXAM_CODE), None))
if not check("the seeded practice exam is published",
             target is not None, target["code"] if target else "not found"):
    print("\nWithout it the graded run cannot be checked. Is ielts.catalog.seed-enabled off?")
    sys.exit(1)

status, detail = call("GET", f"/api/catalog/exams/{target['examId']}/versions/{target['examVersionId']}")
leaked = [field for field in ("acceptedAnswers", "answerKey", "correctAnswer", "isCorrect")
          if field in json.dumps(detail)]
check("the candidate's copy of the paper carries no answer key", status == 200 and not leaked,
      f"leaked: {leaked}" if leaked else "clean")

questions = {}
for section in detail["sections"]:
    if section["type"] != "Reading":
        continue
    for part in section["parts"]:
        for group in part["questionGroups"]:
            for question in group["questions"]:
                options = []
                try:
                    options = [option["id"] for option in json.loads(question["definitionJson"]).get("options", [])]
                except (ValueError, KeyError):
                    pass
                questions[question["number"]] = (question["id"], question["type"], options)
check("the Reading section matches the seed", set(questions) == set(SEED_READING_ANSWERS),
      f"numbers {sorted(questions)}")

print("\n=== Sitting a paper ===")


def wrong_answer(number):
    """A wrong answer of the right shape: the server rejects a whole batch whose
    value does not fit the question type, which would hide the marking check."""
    _, _, options = questions[number]
    right = SEED_READING_ANSWERS[number]
    if options:
        return next((option for option in options if option != right), "none-of-these")
    return "definitely-not-the-answer"


status, created = call("POST", "/api/attempts", {
    "examId": target["examId"], "examVersionId": target["examVersionId"],
    "candidateName": "Smoke test", "sectionType": "Reading"})
attempt_id = created.get("attemptId")
check("an attempt is created", status == 200 and attempt_id, f"HTTP {status}")

status, started = call("POST", f"/api/attempts/{attempt_id}/start")
check("starting it returns a server-set deadline", status == 200 and started.get("targetEndAtUtc"),
      started.get("targetEndAtUtc", f"HTTP {status}"))

mutations = [{"questionId": questions[number][0],
              "value": SEED_READING_ANSWERS[number] if number <= ANSWER_CORRECTLY_UP_TO else wrong_answer(number)}
             for number in sorted(questions)]
status, saved = call("POST", f"/api/attempts/{attempt_id}/answers/batch",
                     {"clientInstanceId": "smoke", "sequence": 1,
                      "answerMutations": mutations, "reviewMutations": []})
check("answers are accepted", status == 200 and saved.get("accepted"),
      f"outcome={saved.get('outcome')} durable={saved.get('durableState')}")

status, replayed = call("POST", f"/api/attempts/{attempt_id}/answers/batch",
                        {"clientInstanceId": "smoke", "sequence": 1,
                         "answerMutations": mutations, "reviewMutations": []})
check("the same batch sent twice is not applied twice", status == 200 and replayed.get("outcome") == "Duplicate",
      f"outcome={replayed.get('outcome')}")

key = str(uuid.uuid4())
status, submitted = call("POST", f"/api/attempts/{attempt_id}/submit", {"idempotencyKey": key})
check("the paper is submitted", status == 200 and submitted.get("outcome") == "Submitted",
      f"outcome={submitted.get('outcome')}")
status, again = call("POST", f"/api/attempts/{attempt_id}/submit", {"idempotencyKey": key})
check("re-sending the same submit is a duplicate, not a second paper",
      status == 200 and again.get("outcome") == "Duplicate", f"outcome={again.get('outcome')}")
status, conflicting = call("POST", f"/api/attempts/{attempt_id}/submit", {"idempotencyKey": str(uuid.uuid4())})
check("a submit under a different key is refused", status == 409,
      f"HTTP {status} outcome={conflicting.get('outcome')}")

report = None
for _ in range(30):
    status, payload = call("GET", f"/api/reports/attempts/{attempt_id}")
    if status == 200 and payload.get("questions"):
        report = payload
        break
    time.sleep(1)
check("the report arrives", report is not None)

if report:
    check(f"it marks {ANSWER_CORRECTLY_UP_TO} of {len(questions)} correct",
          report["correctCount"] == ANSWER_CORRECTLY_UP_TO, f"marked {report['correctCount']}")
    check("every question is accounted for",
          report["objectiveQuestionCount"] == len(questions), f"{report['objectiveQuestionCount']} counted")
    check("a band is reported", report.get("band") is not None,
          f"band={report.get('band')} (table v{report.get('bandConversionVersion')})")
    leaked = [field for field in ("acceptedAnswers", "answerKey", "correctAnswer")
              if field in json.dumps(report)]
    check("the report says right or wrong, never what the answer was", not leaked,
          f"leaked: {leaked}" if leaked else "clean")

print("\n=== Accounts, and whose paper is whose ===")
email_a = f"smoke-{uuid.uuid4().hex[:10]}@ielts.test"
email_b = f"smoke-{uuid.uuid4().hex[:10]}@ielts.test"
status, registered = auth_call("POST", "/api/candidates/register",
                               {"email": email_a, "displayName": "Smoke A", "password": "smoke-password-1"})
check("a candidate can register", status == 201, f"HTTP {status} {registered.get('error', '')}")
check("the address is kept as it was typed",
      registered.get("candidate", {}).get("email") == email_a,
      registered.get("candidate", {}).get("email", ""))

token_a = auth_call("POST", "/api/candidates/auth/login",
                    {"email": email_a, "password": "smoke-password-1"})[1].get("token")
auth_call("POST", "/api/candidates/register",
          {"email": email_b, "displayName": "Smoke B", "password": "smoke-password-1"})
token_b = auth_call("POST", "/api/candidates/auth/login",
                    {"email": email_b, "password": "smoke-password-1"})[1].get("token")
check("signing in returns a token", bool(token_a) and bool(token_b))

status, profile = call("GET", "/api/candidates/me", token=token_a)
check("the token identifies its owner", status == 200 and profile.get("email") == email_a, f"HTTP {status}")
status, _ = auth_call("POST", "/api/candidates/auth/login", {"email": email_a, "password": "wrong-password"})
check("a wrong password is refused", status == 401, f"HTTP {status}")

status, owned = call("POST", "/api/attempts", {
    "examId": target["examId"], "examVersionId": target["examVersionId"], "sectionType": "Reading"}, token=token_a)
owned_id = owned.get("attemptId")
call("POST", f"/api/attempts/{owned_id}/start", token=token_a)
status, mine = call("GET", "/api/attempts/mine", token=token_a)
listed = [item.get("attemptId") for item in (mine.get("attempts") if isinstance(mine, dict) else mine) or []]
check("the attempt shows in the candidate's own history", status == 200 and owned_id in listed,
      f"HTTP {status}, {len(listed)} listed")
status, _ = call("GET", f"/api/attempts/{owned_id}", token=token_b)
check("another candidate is told it does not exist", status == 404, f"HTTP {status}")
status, _ = call("GET", f"/api/attempts/{owned_id}")
check("an anonymous caller is told it does not exist", status == 404, f"HTTP {status}")

print("\n=== Writing goes to a human ===")
writing = next((exam for exam in exams
                if any(section["type"] == "Writing" for section in exam["sections"])), None)
if writing:
    status, essay_attempt = call("POST", "/api/attempts", {
        "examId": writing["examId"], "examVersionId": writing["examVersionId"],
        "sectionType": "Writing"}, token=token_a)
    essay_id = essay_attempt.get("attemptId")
    call("POST", f"/api/attempts/{essay_id}/start", token=token_a)
    status, essay_detail = call("GET", f"/api/catalog/exams/{writing['examId']}/versions/{writing['examVersionId']}")
    essay_questions = [question["id"]
                       for section in essay_detail["sections"] if section["type"] == "Writing"
                       for part in section["parts"]
                       for group in part["questionGroups"]
                       for question in group["questions"]]
    status, _ = call("POST", f"/api/attempts/{essay_id}/answers/batch",
                     {"clientInstanceId": "smoke", "sequence": 1,
                      "answerMutations": [{"questionId": essay_questions[0], "value": "A smoke test essay. " * 40}],
                      "reviewMutations": []}, token=token_a)
    check("an essay is saved", status == 200, f"HTTP {status}")
    status, _ = call("POST", f"/api/attempts/{essay_id}/submit",
                     {"idempotencyKey": str(uuid.uuid4())}, token=token_a)
    check("the essay is submitted", status == 200, f"HTTP {status}")

    essay_report = None
    for _ in range(20):
        status, payload = call("GET", f"/api/reports/attempts/{essay_id}", token=token_a)
        if status == 200:
            essay_report = payload
            break
        time.sleep(1)
    check("Writing has no band until a marker gives one",
          essay_report is not None and essay_report.get("band") is None,
          f"band={essay_report.get('band') if essay_report else 'no report'}")
else:
    essay_id = None
    check("an exam with a Writing section is published", False, "none found; skipped the marking queue")

print("\n=== Staff ===")
status, _ = call("GET", "/api/admin/catalog/exams")
check("the console API refuses an unauthenticated caller", status == 401, f"HTTP {status}")
status, _ = call("GET", "/api/admin/catalog/exams", token=token_a)
check("a candidate's token is not a member of staff", status in (401, 403), f"HTTP {status}")

admin_token = None
for _ in range(19):
    status, signed_in = call("POST", "/api/admin/auth/login",
                             {"email": ADMIN_EMAIL, "password": ADMIN_PASSWORD})
    if status != 429:
        admin_token = signed_in.get("token")
        break
    time.sleep(5)
check("staff can sign in", bool(admin_token), f"HTTP {status}")

status, _ = call("GET", "/api/admin/catalog/exams", token=admin_token)
check("the console lists exams", status == 200, f"HTTP {status}")
status, _ = call("GET", f"/api/admin/catalog/exams/{target['examId']}"
                        f"/versions/{target['examVersionId']}/source", token=admin_token)
check("a published version will not hand back its source", status >= 400, f"HTTP {status}")

status, queue = call("GET", "/api/admin/marking/writing", token=admin_token)
rows = queue if isinstance(queue, list) else (queue.get("items") or queue.get("attempts") or [])
check("the marking queue answers", status == 200, f"HTTP {status}, {len(rows)} waiting")
if essay_id:
    check("the essay just submitted is in it",
          any(essay_id == (row.get("attemptId") or row.get("id")) for row in rows), essay_id[:8])

print("\n=== A full sitting ===")

full = next((exam for exam in exams
             if len([section for section in exam["sections"]
                     if section["type"] in ("Listening", "Reading", "Writing")]) >= 2), None)
if not check("an exam with more than one section is published", full is not None,
             full["code"] if full else "none - the Full test tab has nothing to offer"):
    pass
else:
    ordered = [skill for skill in ("Listening", "Reading", "Writing")
               if any(section["type"] == skill for section in full["sections"])]
    status, session = call("POST", "/api/test-sessions", {
        "examId": full["examId"], "examVersionId": full["examVersionId"],
        "candidateName": "Smoke sitting", "sections": ordered})
    session_id = session.get("sessionId")
    check("a full sitting starts", status == 200 and session_id,
          f"HTTP {status}, {' then '.join(ordered)}")

    # Each section is its own attempt with its own clock; the session is what
    # carries the candidate from one to the next.
    walked = []
    for index, skill in enumerate(ordered):
        status, view = call("GET", f"/api/test-sessions/{session_id}")
        attempt_id = view.get("currentAttemptId")
        if status != 200 or not attempt_id:
            break
        walked.append(view.get("currentSection"))
        call("POST", f"/api/attempts/{attempt_id}/start")
        call("POST", f"/api/attempts/{attempt_id}/submit",
             {"idempotencyKey": f"smoke-full-{session_id}-{index}"})
        call("POST", f"/api/test-sessions/{session_id}/advance")

    check("every section of the sitting is reached in order", walked == ordered,
          " then ".join(walked) if walked else "none")

    status, finished = call("GET", f"/api/test-sessions/{session_id}")
    check("the sitting finishes", status == 200 and finished.get("status") == "Completed",
          f"status={finished.get('status')}")

print("\n=== Classes ===")


def staff_login(email, password):
    """A staff sign-in that waits out the limiter rather than reporting a failure."""
    for _ in range(19):
        status, payload = call("POST", "/api/admin/auth/login", {"email": email, "password": password})
        if status != 429:
            return status, payload
        time.sleep(5)
    return status, payload


def new_teacher(label):
    email = f"teacher-{label}-{uuid.uuid4().hex[:8]}@ielts.test"
    status, _ = call("POST", "/api/admin/users",
                     {"email": email, "password": "teacher-password-1", "role": "Teacher"},
                     token=admin_token)
    if status != 201:
        return None, status
    return staff_login(email, "teacher-password-1")[1].get("token"), status


teacher_token, created_status = new_teacher("own")
check("a Teacher account can be created and sign in", bool(teacher_token), f"HTTP {created_status}")

if teacher_token:
    status, classroom = call("POST", "/api/admin/classes", {"name": "Smoke Class"}, token=teacher_token)
    class_id = classroom.get("classId")
    join_code = classroom.get("joinCode")
    check("a teacher opens a class", status == 200 and class_id, f"HTTP {status}")
    check("the class has a code a student could type", bool(join_code) and len(join_code) == 6, join_code or "")

    # Joining shares the sign-in window - a class code is a way in and is
    # throttled like one - so this waits the limiter out like the others.
    status, joined = auth_call("POST", "/api/classes/join", {"joinCode": join_code}, token=token_a)
    check("a student joins with the code", status == 200, f"HTTP {status}")
    check("the student is not handed the class code back", "joinCode" not in joined, "")

    status, _ = call("POST", f"/api/admin/classes/{class_id}/assignments",
                     {"examId": target["examId"], "examVersionId": target["examVersionId"]}, token=teacher_token)
    check("the teacher sets a paper for the class", status == 204, f"HTTP {status}")

    status, mine_classes = call("GET", "/api/classes/mine", token=token_a)
    assigned = mine_classes[0]["assignments"] if status == 200 and mine_classes else []
    check("the student sees the paper that was set", len(assigned) == 1,
          assigned[0].get("examCode") if assigned else f"HTTP {status}")

    status, register = call("GET", f"/api/admin/classes/{class_id}/results", token=teacher_token)
    check("the register lists the student against the paper",
          status == 200 and len(register.get("cells", [])) == 1, f"HTTP {status}")

    # A report to be refused or allowed. The attempt started earlier was never
    # submitted, so asking about it would pass for the wrong reason: there is no
    # report to refuse.
    status, sat = call("POST", "/api/attempts", {
        "examId": target["examId"], "examVersionId": target["examVersionId"],
        "sectionType": "Reading"}, token=token_a)
    class_attempt = sat.get("attemptId")
    call("POST", f"/api/attempts/{class_attempt}/start", token=token_a)
    call("POST", f"/api/attempts/{class_attempt}/answers/batch",
         {"clientInstanceId": "smoke-class", "sequence": 1,
          "answerMutations": [{"questionId": questions[number][0], "value": SEED_READING_ANSWERS[number]}
                              for number in sorted(questions)],
          "reviewMutations": []}, token=token_a)
    call("POST", f"/api/attempts/{class_attempt}/submit",
         {"idempotencyKey": str(uuid.uuid4())}, token=token_a)

    graded = False
    for _ in range(30):
        status, _ = call("GET", f"/api/reports/attempts/{class_attempt}", token=token_a)
        if status == 200:
            graded = True
            break
        time.sleep(1)
    check("the student's paper is marked", graded)

    # The whole point of the module: a teacher is trusted with their own
    # students and nobody else's.
    stranger_token, _ = new_teacher("stranger")
    if stranger_token:
        status, _ = call("GET", f"/api/admin/classes/{class_id}", token=stranger_token)
        check("another teacher is told the class does not exist", status == 404, f"HTTP {status}")
        status, _ = call("GET", f"/api/reports/attempts/{class_attempt}", token=stranger_token)
        check("another teacher cannot read the student's report", status == 404, f"HTTP {status}")

    status, _ = call("GET", f"/api/reports/attempts/{class_attempt}", token=teacher_token)
    check("the student's own teacher can read their report", status == 200, f"HTTP {status}")

    status, register = call("GET", f"/api/admin/classes/{class_id}/results", token=teacher_token)
    banded = [cell for cell in register.get("cells", []) if cell.get("band") is not None]
    check("the register carries the band", len(banded) == 1,
          f"band={banded[0]['band']}" if banded else "no banded cell")

    status, _ = call("GET", "/api/admin/catalog/exams", token=teacher_token)
    check("a teacher is not an editor", status == 403, f"HTTP {status}")

print("\n=== Media ===")
request = urllib.request.Request(WEB + "/media/", method="GET")
try:
    with urllib.request.urlopen(request, timeout=20) as response:
        media_status = response.status
except urllib.error.HTTPError as error:
    media_status = error.code
except OSError:
    media_status = 0
check("the media directory is served but not listable", media_status in (403, 404), f"HTTP {media_status}")

print("\n=== Rate limiting (last: it spends the allowance) ===")
codes = [call("POST", "/api/admin/auth/login", {"email": ADMIN_EMAIL, "password": "guessing"})[0]
         for _ in range(13)]
check("guessing a staff password is throttled", 429 in codes, f"statuses {codes}")

passed = sum(1 for _, ok, _ in results if ok)
print(f"\n===== {passed}/{len(results)} passed =====")
for name, ok, detail in results:
    if not ok:
        print(f"  FAILED: {name} - {detail}")
sys.exit(0 if passed == len(results) else 1)
