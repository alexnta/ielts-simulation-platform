export type Skill = 'Listening' | 'Reading' | 'Writing' | 'Speaking'

export type ExamSectionSummary = {
  type: string
  durationSeconds: number
  partCount: number
  questionCount: number
}

export type ExamSummary = {
  examId: string
  code: string
  name: string
  examVersionId: string
  versionNumber: number
  sections: ExamSectionSummary[]
}

/**
 * A candidate answer is a single value for most question types, or a list for
 * MultipleSelect ("Choose TWO letters"). The server accepts either shape.
 */
export type AnswerValue = string | string[]

/** Single-value view of an answer; a list collapses to empty so text inputs stay controlled. */
export function answerText(value: AnswerValue | undefined): string {
  return typeof value === 'string' ? value : ''
}

/** List view of an answer; a single non-empty string counts as a one-item selection. */
export function answerList(value: AnswerValue | undefined): string[] {
  if (Array.isArray(value)) return value
  return typeof value === 'string' && value.trim() ? [value] : []
}

/** Whether the candidate has actually supplied something, used by the question palette. */
export function isAnswered(value: AnswerValue | undefined): boolean {
  return Array.isArray(value) ? value.length > 0 : Boolean(value?.trim())
}

export type Question = {
  id: string
  number: number
  type: string
  definitionJson: string
}

export type Group = {
  id: string
  title: string
  instructions: string
  contentJson: string
  questions: Question[]
}

export type Part = {
  id: string
  number: number
  title: string
  questionGroups: Group[]
}

export type Section = {
  id: string
  type: string
  durationSeconds: number
  parts: Part[]
}

export type Attempt = {
  attemptId: string
  candidateName?: string
  status: string
  sectionType: string
  serverNowUtc: string
  targetEndAtUtc?: string
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  lastAcceptedSequence: number
  snapshot: { examName: string; sections: Section[] }
}

export type Theme = 'standard' | 'yellowBlack' | 'blackYellow' | 'blueLight'
export type FontScale = 'standard' | 'large' | 'extraLarge'

export function parseJson<T>(json: string, fallback: T): T {
  try {
    return JSON.parse(json) as T
  } catch {
    return fallback
  }
}

export type ExamImageMeta = { url?: string; alt?: string }

/** Reads the optional `image` object out of a group contentJson or question definitionJson. */
export function readImage(json: string | undefined): ExamImageMeta | undefined {
  if (!json) return undefined
  return parseJson<{ image?: ExamImageMeta }>(json, {}).image
}
