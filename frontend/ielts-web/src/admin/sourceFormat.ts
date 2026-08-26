export type SourceOption = { id: string; text: string }

export type SourceQuestion = {
  id: string
  question_order: number
  text?: string
  answer?: string
  accepted_answers?: string[]
  options?: SourceOption[]
  matching_pairs?: { id: string; left: string; right: string }[]
  completion_gaps?: { id: string; gap_text?: string; answer?: string }[]
}

export type SourceGroup = {
  id: string
  group_order: number
  question_type: string
  instructions: string
  questions: SourceQuestion[]
}

export type SourcePassage = {
  id: string
  passage_number: number
  title: string
  content: string
  question_groups: SourceGroup[]
}

export type SourceExam = {
  id: string
  title: string
  test_type: 'Academic'
  passages: SourcePassage[]
}

export function createEmptySourceExam(): SourceExam {
  return {
    id: '',
    title: '',
    test_type: 'Academic',
    passages: [{ id: 'passage-1', passage_number: 1, title: '', content: '', question_groups: [] }],
  }
}
