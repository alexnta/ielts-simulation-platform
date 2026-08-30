import { describe, expect, it } from 'vitest'
import {
  createEmptyListeningPart,
  createEmptyPassage,
  createEmptySection,
  createEmptySourceExam,
  createEmptyWritingTask,
  validateSource,
} from './sourceFormat'
import type { SourceExam, SourceGroup } from './sourceFormat'

function readingExam(groups: SourceGroup[]): SourceExam {
  return {
    id: 'EXAM-1',
    title: 'An exam',
    test_type: 'Academic',
    sections: [{
      type: 'Reading',
      duration_seconds: 3600,
      passages: [{
        id: 'p1', passage_number: 1, title: 'A passage', content: 'Some text.',
        question_groups: groups,
      }],
    }],
  }
}

const tfng = (overrides: Partial<SourceGroup> = {}): SourceGroup => ({
  id: 'g1', group_order: 1, question_type: 'true-false-not-given',
  instructions: 'Answer TRUE, FALSE or NOT GIVEN.',
  questions: [{ id: 'q1', question_order: 1, text: 'A claim.', accepted_answers: ['True'] }],
  ...overrides,
})

describe('createEmptySourceExam', () => {
  it('starts on a section the editor can fill in', () => {
    const exam = createEmptySourceExam('Reading')

    expect(exam.sections).toHaveLength(1)
    expect(exam.sections?.[0].type).toBe('Reading')
    expect(exam.test_type).toBe('Academic')
  })

  it('gives Writing two tasks with the right minimum word counts', () => {
    const writing = createEmptySection('Writing')

    expect(writing.type).toBe('Writing')
    if (writing.type !== 'Writing') return
    expect(writing.tasks.map((task) => task.minimum_words)).toEqual([150, 250])
  })

  it('gives a Listening part audio that can be paused, sought and replayed', () => {
    const part = createEmptyListeningPart(1)

    expect(part.audio.allowPause).toBe(true)
    expect(part.audio.allowSeek).toBe(true)
    expect(part.audio.allowReplay).toBe(true)
  })

  it('numbers a new passage and a new task from the index given', () => {
    expect(createEmptyPassage(3).passage_number).toBe(3)
    expect(createEmptyWritingTask(2).task).toBe(2)
  })
})

describe('validateSource', () => {
  it('accepts a complete Reading exam', () => {
    expect(validateSource(readingExam([tfng()]))).toEqual([])
  })

  it('requires an id and a title', () => {
    const problems = validateSource({ ...readingExam([tfng()]), id: '  ', title: '' })

    expect(problems).toContain('Source id is required.')
    expect(problems).toContain('Exam title is required.')
  })

  // Two Reading sections would give a candidate the skill twice and the
  // importer no way to order them.
  it('refuses the same skill twice', () => {
    const exam = readingExam([tfng()])
    const problems = validateSource({ ...exam, sections: [...exam.sections!, ...exam.sections!] })

    expect(problems).toContain('Each skill may appear only once in an exam.')
  })

  it('requires every question to have an answer', () => {
    const problems = validateSource(readingExam([
      tfng({ questions: [{ id: 'q1', question_order: 1, text: 'A claim.', accepted_answers: [] }] }),
    ]))

    expect(problems.some((problem) => problem.includes('an answer is required'))).toBe(true)
  })

  // The importer looks for the template in the group's questions; without it a
  // summary group imports as a set of blanks with nothing to put them in.
  it('requires a summary group to carry its template', () => {
    const problems = validateSource(readingExam([
      tfng({
        question_type: 'summary-completion',
        word_bank: ['growth'],
        questions: [{ id: 'q1', question_order: 1, text: 'No markers here.', answer: 'growth' }],
      }),
    ]))

    expect(problems.some((problem) => problem.includes('{{gap1}}'))).toBe(true)
  })

  it('accepts a summary group that does carry it', () => {
    expect(validateSource(readingExam([
      tfng({
        question_type: 'summary-completion',
        word_bank: ['growth'],
        questions: [{ id: 'q1', question_order: 1, text: 'The report shows {{gap1}}.', answer: 'growth' }],
      }),
    ]))).toEqual([])
  })

  // Alt text is not optional once a figure exists: the publisher rejects a
  // figure without one, and finding that out at publish time is too late.
  it('requires alt text once an image has a url', () => {
    const exam = readingExam([tfng()])
    const section = exam.sections![0]
    if (section.type === 'Reading') {
      section.passages[0].image = { url: '/media/chart.png', alt: '' }
    }

    expect(validateSource(exam).some((problem) => problem.includes('alt text'))).toBe(true)
  })

  it('requires a Listening part to have audio', () => {
    const problems = validateSource({
      id: 'E', title: 'T', test_type: 'Academic',
      sections: [{
        type: 'Listening', duration_seconds: 1800,
        parts: [{
          id: 'l1', part_number: 1, title: 'Part 1',
          audio: { url: '' },
          question_groups: [tfng()],
        }],
      }],
    })

    expect(problems.some((problem) => problem.includes('audio URL is required'))).toBe(true)
  })

  it('requires a Writing task to have a prompt and a positive minimum', () => {
    const problems = validateSource({
      id: 'E', title: 'T', test_type: 'Academic',
      sections: [{
        type: 'Writing', duration_seconds: 3600,
        tasks: [{ id: 't1', task: 1, prompt: '   ', minimum_words: 0 }],
      }],
    })

    expect(problems.some((problem) => problem.includes('the prompt is required'))).toBe(true)
    expect(problems.some((problem) => problem.includes('minimum word count'))).toBe(true)
  })
})
