"""End-to-end regression checks against a running stack.

Not part of `mvn verify`: it needs a deployed stack with real content, and it
checks things the unit tests cannot — that ordering survives the wire, that a
score comes out right for a known set of answers, and that no response ever
carries an answer key.

    docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d
    python3 backend-java/tests/regression-e2e.py

Override IELTS_BASE_URL, IELTS_ADMIN_EMAIL and IELTS_ADMIN_PASSWORD if the stack
is not the local one with its seeded administrator.
"""

import json, os, urllib.request, urllib.error, pathlib, time, uuid, sys

BASE = os.environ.get("IELTS_BASE_URL", "http://localhost:8090")
ADMIN_EMAIL = os.environ.get("IELTS_ADMIN_EMAIL", "admin@ielts.local")
ADMIN_PASSWORD = os.environ.get("IELTS_ADMIN_PASSWORD", "local-admin-password")
results = []
TOK = None

def call(m, p, b=None, tok=False):
    d = json.dumps(b).encode() if b is not None else None
    r = urllib.request.Request(BASE + p, data=d, method=m); r.add_header("Content-Type", "application/json")
    if tok: r.add_header("Authorization", "Bearer " + sign_in())
    try:
        with urllib.request.urlopen(r, timeout=60) as x:
            raw = x.read().decode(); return x.status, (json.loads(raw) if raw.strip() else {})
    except urllib.error.HTTPError as e:
        raw = e.read().decode()
        try: return e.code, json.loads(raw)
        except Exception: return e.code, {"raw": raw[:200]}

def sign_in():
    """Signs in once for the admin checks, rather than expecting a token to be lying around."""
    global TOK
    if TOK is None:
        status, body = call("POST", "/api/admin/auth/login", {"email": ADMIN_EMAIL, "password": ADMIN_PASSWORD})
        if status != 200:
            sys.exit(f"admin login failed ({status}): {body}")
        TOK = body["token"]
    return TOK


def check(name, ok, detail=""):
    results.append((name, ok, detail))
    print(f"  {'PASS' if ok else 'FAIL'}  {name}{('  — ' + detail) if detail else ''}")

def grade(exam_code, section, right_n, answers_by_number):
    st, exams = call("GET", "/api/catalog/exams")
    ex = next(e for e in exams if e["code"] == exam_code)
    st, d = call("GET", f"/api/catalog/exams/{ex['examId']}/versions/{ex['examVersionId']}")
    qid = {q["number"]: q["id"] for s in d["sections"] if s["type"] == section
           for p in s["parts"] for g in p["questionGroups"] for q in g["questions"]}
    st, c = call("POST", "/api/attempts", {"examId": ex["examId"], "examVersionId": ex["examVersionId"], "sectionType": section})
    aid = c["attemptId"]; call("POST", f"/api/attempts/{aid}/start")
    muts = [{"questionId": qid[n], "value": (answers_by_number[n] if n <= right_n
             else (["A"] if isinstance(answers_by_number[n], list) else "zzz"))} for n in sorted(qid)]
    call("POST", f"/api/attempts/{aid}/answers/batch", {"clientInstanceId": "reg", "sequence": 1, "answerMutations": muts, "reviewMutations": []})
    call("POST", f"/api/attempts/{aid}/submit", {"idempotencyKey": str(uuid.uuid4())})
    for _ in range(30):
        st, r = call("GET", f"/api/reports/attempts/{aid}")
        if st == 200 and r.get("questions"): return r, d
        time.sleep(1)
    return None, d

def answers_from(path, section=None):
    src = json.loads(pathlib.Path(path).read_text(encoding="utf-8"))
    out = {}
    groups = []
    if "passages" in src:
        groups = [(g) for p in src["passages"] for g in p["question_groups"]]
    for s in src.get("sections", []):
        for p in s.get("passages", []): groups += p["question_groups"]
        for p in s.get("parts", []): groups += p["question_groups"]
    for g in groups:
        multi = g["question_type"] == "multiple-select"
        for q in g["questions"]:
            aa = q.get("accepted_answers") or [q.get("answer")]
            out[q["question_order"]] = aa if multi else aa[0]
    return out

print("\n=== 1. NOI DUNG DA XUAT BAN ===")
st, exams = call("GET", "/api/catalog/exams")
codes = sorted(e["code"] for e in exams)
check("catalog tra ve de da publish", st == 200 and len(exams) >= 5, f"{len(exams)} de: {', '.join(codes)}")
blob = json.dumps(exams)
check("danh sach de khong ro ri dap an", "acceptedAnswers" not in blob)

print("\n=== 2. THU TU NHOM CAU (bug da sua) ===")
bad = []
for e in exams:
    st, d = call("GET", f"/api/catalog/exams/{e['examId']}/versions/{e['examVersionId']}")
    for s in d["sections"]:
        for p in s["parts"]:
            nums = [(min(q["number"] for q in g["questions"]), max(q["number"] for q in g["questions"])) for g in p["questionGroups"]]
            if nums != sorted(nums): bad.append(f"{e['code']}/{p['title'][:20]}")
check("moi part hien nhom cau dung thu tu", not bad, "sai: " + ", ".join(bad) if bad else "tat ca dung")

print("\n=== 3. CHAM READING ===")
rep, _ = grade("CAM-READING-TEST-01", "Reading", 28, answers_from("/home/hihi/ielts-content/exams/test-01.json"))
check("Reading cham dung 28/40", rep and rep["correctCount"] == 28, f"duoc {rep['correctCount']}/40, band {rep['band']}" if rep else "khong co bao cao")
check("bao cao Reading khong lo dap an", rep and "acceptedAnswers" not in json.dumps(rep))

print("\n=== 4. CHAM LISTENING (audio + anh + multi-select) ===")
rep2, detail = grade("CAM16-LISTENING-TEST-01", "Listening", 32, answers_from("/home/hihi/ielts-content/exams/listening-cam16-t1.json"))
check("Listening cham dung 32/40", rep2 and rep2["correctCount"] == 32, f"duoc {rep2['correctCount']}/40, band {rep2['band']}" if rep2 else "khong co bao cao")
audio = [json.loads(g["contentJson"]).get("media", {}).get("url") for s in detail["sections"] for p in s["parts"] for g in p["questionGroups"]]
check("moi part co audio rieng", len(set(a for a in audio if a)) == 4, f"{len(set(a for a in audio if a))} file khac nhau")
imgs = [g for s in detail["sections"] for p in s["parts"] for g in p["questionGroups"] if "image" in json.loads(g["contentJson"])]
check("anh ban do gan dung 1 nhom cau", len(imgs) == 1)
ms = [q["type"] for s in detail["sections"] for p in s["parts"] for g in p["questionGroups"] for q in g["questions"] if q["type"] == "MultipleSelect"]
check("co cau MultipleSelect", len(ms) == 4, f"{len(ms)} cau")

print("\n=== 5. THI FULL 3 KY NANG ===")
full = next(e for e in exams if len(e["sections"]) >= 3)
st, s = call("POST", "/api/test-sessions", {"examId": full["examId"], "examVersionId": full["examVersionId"], "candidateName": "Regression"})
sid = s["sessionId"]
st, blocked = call("POST", f"/api/test-sessions/{sid}/advance")
check("chan nhay section khi bai chua nop", blocked["currentSection"] == s["currentSection"])
seen, cur = [], s
for _ in range(4):
    aid = cur.get("currentAttemptId")
    if not aid: break
    st, a = call("GET", f"/api/attempts/{aid}"); seen.append(a["sectionType"])
    call("POST", f"/api/attempts/{aid}/submit", {"idempotencyKey": str(uuid.uuid4())})
    st, cur = call("POST", f"/api/test-sessions/{sid}/advance")
check("chay du 3 section theo dung thu tu", seen == ["Listening", "Reading", "Writing"], " -> ".join(seen))
check("phien ket thuc dung trang thai", cur["status"] == "Completed" and len(cur["attemptIds"]) == 3)

print("\n=== 6. CHAM WRITING (2 kieu) ===")
# The Writing section submitted above is queued asynchronously; give the pipeline a moment.
pending = []
for _ in range(20):
    st, q = call("GET", "/api/admin/marking/writing?status=PendingReview", tok=True)
    pending = q.get("items", [])
    if pending: break
    time.sleep(0.5)
check("bai Writing tu vao hang doi cham", len(pending) >= 1, f"{len(pending)} bai cho")
if pending:
    item = pending[0]
    st, r = call("GET", f"/api/reports/attempts/{item['attemptId']}")
    check("truoc khi cham: hoc sinh thay 'cho cham'", r.get("writing") is None)
    st, m = call("PUT", f"/api/admin/marking/writing/{item['id']}",
                 {"mode": "Criteria", "taskAchievement": 7.0, "coherenceCohesion": 6.5,
                  "lexicalResource": 6.0, "grammaticalRange": 5.5, "feedback": "Regression check."}, tok=True)
    check("cham 4 tieu chi -> band trung binh", st == 200 and m["submission"]["overallBand"] == 6.5,
          f"7.0/6.5/6.0/5.5 -> {m['submission']['overallBand'] if st==200 else '?'} (tb 6.25)")
    st, bad1 = call("PUT", f"/api/admin/marking/writing/{item['id']}", {"mode": "Criteria", "taskAchievement": 6.3}, tok=True)
    check("tu choi band le / thieu tieu chi", st == 400)
st, unauth = call("GET", "/api/admin/marking/writing")
check("hang doi cham can dang nhap", st == 401, f"HTTP {st}")

print("\n=== 7. MEDIA ===")
import urllib.request as u
for f, expect in [("cam16/t1p1.mp3", "audio/mpeg"), ("cam20/t1s1.m4a", "audio/x-m4a"), ("cam16/t1-map-stevenson.png", "image/png")]:
    try:
        with u.urlopen(f"{BASE}/media/{f}", timeout=20) as x:
            check(f"phuc vu {f}", x.status == 200 and x.headers.get_content_type() == expect, x.headers.get_content_type())
    except Exception as ex:
        check(f"phuc vu {f}", False, str(ex)[:40])

print("\n" + "=" * 58)
passed = sum(1 for _, ok, _ in results if ok)
print(f"TONG: {passed}/{len(results)} PASS")
for n, ok, d in results:
    if not ok: print(f"   FAIL: {n} {d}")
sys.exit(0 if passed == len(results) else 1)
