# Content Attribution

## Draft Academic Reading Imports

The three unpublished Academic Reading drafts configured through `Catalog:DraftImportRoot` are adapted from the [IELTS AI-Generated Dataset](https://github.com/LuchoBazz/ielts-ai-dataset), made available under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

- Source author/repository: LuchoBazz, `ielts-ai-dataset`.
- Source files: `ielts_reading_academic_001.json`, `ielts_reading_academic_band_9.0_test_001.json`, and `ielts_reading_academic_band_8.0_test_001.json`.
- Modification: the importer restructures source JSON into the platform Catalog schema and separates answer keys into server-only `AnswerKeyJson`.
- Status: AI-generated practice content. It is not an official IELTS examination and is not endorsed by IELTS, Cambridge, British Council, IDP, or the source author.

The imported material remains unpublished until editorial review confirms content quality, answer accuracy, attribution presentation, and candidate renderer coverage. Several source table-completion gaps have no supplied answer key; those records are intentionally retained only for review and block publication validation.


## Listening from the IELTS AI Dataset

`AI-LISTENING-B8-001` ("Academic Listening Practice Test 2") is built from the Listening set in
the same [IELTS AI-Generated Dataset](https://github.com/LuchoBazz/ielts-ai-dataset), CC BY 4.0,
that the Reading drafts came from.

- Source: `datasets/practice_drills/listening/ielts_listening_band_8.0_test_001` — a manifest of
  four sections with transcripts, question groups and answer keys, plus four MP3 recordings.
- Modification: `~/ielts-content/exams/build_listening_dataset.py` restructures the manifest into
  the platform's source format. Two translations are involved and both are renames rather than
  changes of meaning: the dataset's `sentence-completion` is what this platform calls
  `short-answer`, and multiple-choice options arrive as "A. Some text" strings and become
  `{id, text}` pairs. The audio was uploaded through `POST /api/admin/media`.
- Status: **cleared for use.** CC BY 4.0 permits use, sharing and adaptation with attribution,
  which this section is. AI-generated practice content, not an official IELTS examination, and
  not endorsed by IELTS, Cambridge, British Council, IDP or the source author.
- The dataset's other Listening set, `synthetic_official_mocks/.../ielts_listening_test_001`, has
  a full question paper but only one of its four recordings, so it is not built.

## Cambridge IELTS Practice Material (local deployment only)

The Reading tests `CAM-READING-TEST-01..03` and the Listening test `CAM16-LISTENING-TEST-01`
are transcribed from published Cambridge IELTS practice books supplied by the operator.

- Source: Cambridge IELTS practice test books (Cambridge University Press) and their
  accompanying audio, provided by the operator as PDF and MP3.
- Preparation: page images were OCR'd, then the passages, questions and answer keys were
  reviewed by hand against the printed answer keys. The Listening map for questions 15-20 was
  cropped from the source page.
- Status: **personal, non-commercial use on a private deployment** — the operator's stated
  position, recorded 2026-08-30. The material is not redistributed: the repository holding it is
  private, the deployment is the operator's own, and there is no commercial intent. Cambridge
  IELTS books remain copyrighted and the publisher does not licence redistribution, so this
  stands on personal use rather than on a licence. Opening the deployment beyond that — a public
  site, other institutions, anything paid — is a different question and would need one.
- Answer keys remain server-only in `AnswerKeyJson` and never reach a candidate response.


## A Full Sitting

`CAM-FULL-TEST-01` ("Academic Full Test 1") is not new material. It is the Cambridge 16 Listening
paper, the first Cambridge Reading paper and a Writing Task 2 prompt — all three already published
here as separate exams — assembled into one exam code so that a candidate can sit them back to back
the way the Full test tab has always claimed to offer.

- Source: the same operator-supplied Cambridge books as the sections it is built from, on the same
  footing recorded above.
- Preparation: `~/ielts-content/exams/build_full_test.py` reads the three existing source files and
  emits one with three sections. Every id inside is prefixed, because ids are hashed into the stored
  UUIDs and the same passage appearing in two exams must not collide.
- Question numbers repeat across the sections — Listening 1-40 and Reading 1-40 — which is what the
  printed papers say and what publication allows: uniqueness is validated within a question group,
  and each section is sat as its own attempt with its own clock.
- **Writing is Task 2 only**, so this is not the full 165 minutes of a real sitting. Task 1 needs a
  chart or diagram for the candidate to describe, and no Task 1 figure has been OCR'd or supplied;
  a Task 1 prompt without its figure would ask a candidate to describe something they cannot see.
  Adding one is a matter of supplying the image, not of code.


## Speaking Practice Sets

`CAM20-SPEAKING-02` and `CAM20-SPEAKING-03` are transcribed from the Speaking sections of
published IELTS practice material supplied by the operator, via `ocr-cam20`.

- Preparation: `~/ielts-content/exams/build_speaking_cam20.py` pulls the three parts out of the
  OCR text. Part 2 becomes a cue card with its bullets and the standard 60/120-second timings.
- Status: same footing as the Cambridge material above — personal, non-commercial use on a
  private deployment, not redistributed.
- Quality: the OCR is readable but imperfect, and a few prompts carry artefacts ("amuseum" for
  "a museum"). They are left as transcribed rather than silently rewritten; correct them in the
  console's **Edit content** screen, which is what it is for.
- Set 1 is not built: its OCR does not carry all three parts.
