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
- Status: **not cleared for public distribution.** Cambridge IELTS books are copyrighted and
  the publisher does not licence redistribution. This content is loaded for local coursework
  and classroom demonstration. Obtain a licence, or replace it with openly licensed material,
  before exposing this deployment to a wider audience.
- Answer keys remain server-only in `AnswerKeyJson` and never reach a candidate response.
