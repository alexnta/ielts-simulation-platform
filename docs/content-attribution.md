# Content Attribution

## Draft Academic Reading Imports

The three unpublished Academic Reading drafts configured through `Catalog:DraftImportRoot` are adapted from the [IELTS AI-Generated Dataset](https://github.com/LuchoBazz/ielts-ai-dataset), made available under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

- Source author/repository: LuchoBazz, `ielts-ai-dataset`.
- Source files: `ielts_reading_academic_001.json`, `ielts_reading_academic_band_9.0_test_001.json`, and `ielts_reading_academic_band_8.0_test_001.json`.
- Modification: the importer restructures source JSON into the platform Catalog schema and separates answer keys into server-only `AnswerKeyJson`.
- Status: AI-generated practice content. It is not an official IELTS examination and is not endorsed by IELTS, Cambridge, British Council, IDP, or the source author.

The imported material remains unpublished until editorial review confirms content quality, answer accuracy, attribution presentation, and candidate renderer coverage. Several source table-completion gaps have no supplied answer key; those records are intentionally retained only for review and block publication validation.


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
