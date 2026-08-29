export type SourceOption = { id: string; text: string }

/** Optional candidate-facing figure: a Writing Task 1 chart, a Listening map, a Reading diagram. */
export type SourceImage = { url: string; alt: string }

export type SourceQuestion = {
  id: string
  question_order: number
  text?: string
  answer?: string
  accepted_answers?: string[]
  options?: SourceOption[]
  image?: SourceImage
  matching_pairs?: { id: string; left: string; right: string }[]
  completion_gaps?: { id: string; gap_text?: string; answer?: string }[]
}

export type SourceGroup = {
  id: string
  group_order: number
  question_type: string
  instructions: string
  word_bank?: string[]
  questions: SourceQuestion[]
}

export type SourcePassage = {
  id: string
  passage_number: number
  title: string
  content: string
  image?: SourceImage
  question_groups: SourceGroup[]
}

export type SourceWritingTask = {
  id: string
  task: number
  image?: SourceImage
  title?: string
  minimum_words?: number
  instructions?: string
  prompt: string
}

export type SourceListeningPart = {
  id: string
  part_number: number
  title: string
  image?: SourceImage
  audio: {
    url: string
    mimeType?: string
    title?: string
    allowPause?: boolean
    allowSeek?: boolean
    allowReplay?: boolean
  }
  question_groups: SourceGroup[]
}

export type SourceSection =
  | { type: 'Reading'; duration_seconds?: number; passages: SourcePassage[] }
  | { type: 'Writing'; duration_seconds?: number; title?: string; tasks: SourceWritingTask[] }
  | { type: 'Listening'; duration_seconds?: number; parts: SourceListeningPart[] }

export type SourceSkill = SourceSection['type']

/**
 * A source exam either carries a top-level `passages` array (legacy Reading-only shape, still
 * accepted by the importer) or a `sections` array covering Reading, Writing and Listening.
 */
export type SourceExam = {
  id: string
  title: string
  test_type: 'Academic'
  passages?: SourcePassage[]
  sections?: SourceSection[]
}

export const defaultSectionSeconds: Record<SourceSkill, number> = {
  Reading: 3600,
  Writing: 3600,
  Listening: 1800,
}

export function createEmptyPassage(index: number): SourcePassage {
  return {
    id: `passage-${index}`,
    passage_number: index,
    title: '',
    content: '',
    question_groups: [],
  }
}

export function createEmptyListeningPart(index: number): SourceListeningPart {
  return {
    id: `part-${index}`,
    part_number: index,
    title: '',
    audio: { url: '', mimeType: 'audio/mpeg', allowPause: true, allowSeek: true, allowReplay: true },
    question_groups: [],
  }
}

export function createEmptyWritingTask(task: number): SourceWritingTask {
  return {
    id: `task-${task}`,
    task,
    title: `Writing Task ${task}`,
    minimum_words: task === 1 ? 150 : 250,
    prompt: '',
  }
}

export function createEmptySection(skill: SourceSkill): SourceSection {
  switch (skill) {
    case 'Writing':
      return { type: 'Writing', duration_seconds: defaultSectionSeconds.Writing, title: 'Writing Tasks', tasks: [createEmptyWritingTask(1), createEmptyWritingTask(2)] }
    case 'Listening':
      return { type: 'Listening', duration_seconds: defaultSectionSeconds.Listening, parts: [createEmptyListeningPart(1)] }
    default:
      return { type: 'Reading', duration_seconds: defaultSectionSeconds.Reading, passages: [createEmptyPassage(1)] }
  }
}

export function createEmptySourceExam(skill: SourceSkill = 'Reading'): SourceExam {
  return { id: '', title: '', test_type: 'Academic', sections: [createEmptySection(skill)] }
}

/** Validates a manually entered source exam against the rules the importer and publisher enforce. */
export function validateSource(source: SourceExam): string[] {
  const errors: string[] = []
  if (!source.id.trim()) errors.push('Source id is required.')
  if (!source.title.trim()) errors.push('Exam title is required.')

  const sections = source.sections ?? []
  if (sections.length === 0) errors.push('At least one section is required.')
  if (new Set(sections.map((section) => section.type)).size !== sections.length) {
    errors.push('Each skill may appear only once in an exam.')
  }

  for (const section of sections) {
    if (section.type === 'Reading') validatePassages(section.passages, errors)
    if (section.type === 'Listening') validateListeningParts(section.parts, errors)
    if (section.type === 'Writing') validateWritingTasks(section.tasks, errors)
  }

  return errors
}

function validatePassages(passages: SourcePassage[], errors: string[]) {
  if (passages.length === 0) errors.push('Reading: at least one passage is required.')
  for (const [index, passage] of passages.entries()) {
    const label = `Reading passage ${index + 1}`
    if (!passage.title.trim()) errors.push(`${label}: title is required.`)
    if (!passage.content.trim()) errors.push(`${label}: content is required.`)
    validateImage(passage.image, label, errors)
    validateGroups(passage.question_groups, label, errors)
  }
}

function validateListeningParts(parts: SourceListeningPart[], errors: string[]) {
  if (parts.length === 0) errors.push('Listening: at least one part is required.')
  for (const [index, part] of parts.entries()) {
    const label = `Listening part ${index + 1}`
    if (!part.title.trim()) errors.push(`${label}: title is required.`)
    if (!part.audio.url.trim()) errors.push(`${label}: an audio URL is required.`)
    validateImage(part.image, label, errors)
    validateGroups(part.question_groups, label, errors)
  }
}

function validateWritingTasks(tasks: SourceWritingTask[], errors: string[]) {
  if (tasks.length === 0) errors.push('Writing: at least one task is required.')
  for (const [index, task] of tasks.entries()) {
    const label = `Writing task ${index + 1}`
    if (!task.prompt.trim()) errors.push(`${label}: the prompt is required.`)
    if ((task.minimum_words ?? 0) <= 0) errors.push(`${label}: the minimum word count must be positive.`)
    validateImage(task.image, label, errors)
  }
}

function validateImage(image: SourceImage | undefined, label: string, errors: string[]) {
  if (!image) return
  if (!image.url.trim()) errors.push(`${label}: an image URL is required once an image is added.`)
  if (!image.alt.trim()) errors.push(`${label}: image alt text is required so the figure stays accessible.`)
}

function validateGroups(groups: SourceGroup[], parentLabel: string, errors: string[]) {
  if (groups.length === 0) errors.push(`${parentLabel}: at least one question group is required.`)
  for (const [groupIndex, group] of groups.entries()) {
    const label = `${parentLabel}, group ${groupIndex + 1}`
    if (!group.instructions.trim()) errors.push(`${label}: instructions are required.`)
    if (group.instructions.length > 2000) errors.push(`${label}: instructions must be 2000 characters or fewer.`)
    if (group.questions.length === 0) errors.push(`${label}: at least one question is required.`)

    const summary = group.question_type === 'summary-completion'
    if (summary && !group.questions.some((question) => (question.text ?? '').includes('{{gap'))) {
      errors.push(`${label}: a summary group needs one question whose text holds the template with {{gap1}} markers.`)
    }

    for (const [questionIndex, question] of group.questions.entries()) {
      const questionLabel = `${label}, question ${questionIndex + 1}`
      if (!summary && !question.text?.trim()) errors.push(`${questionLabel}: question text is required.`)
      const hasAnswer = summary ? Boolean(question.answer?.trim()) : (question.accepted_answers ?? []).length > 0
      if (!hasAnswer) errors.push(`${questionLabel}: an answer is required.`)
    }
  }
}
