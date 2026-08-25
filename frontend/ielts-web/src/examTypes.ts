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
  answers: Record<string, string>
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
