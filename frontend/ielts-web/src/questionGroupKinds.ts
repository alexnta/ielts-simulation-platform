import type { Group, Question } from './examTypes'
import { parseJson, readImage } from './examTypes'

type SummaryDefinition = { summaryTemplate?: string }

export function isMatchingGroup(group: Group) {
  const type = group.questions[0]?.type
  return type === 'Matching' || type === 'MatchingHeadings'
}

export function isTableCompletionGroup(group: Group) {
  return group.questions[0]?.type === 'TableCompletion'
}

export function isSummaryCompletionGroup(group: Group) {
  const first = group.questions[0]
  if (first?.type !== 'GapFill') return false
  return Boolean(parseJson<SummaryDefinition>(first.definitionJson, {}).summaryTemplate)
}

type NoteToken = string | Question
export type NoteBlocks = NoteToken[][]
type GapDefinition = { blanks?: unknown[]; summaryTemplate?: string }

/** Published notes already use `(number) .........` in instructions. Only
 * replace them when every single-blank question has exactly one explicit marker.
 * Ambiguous content keeps its existing cards; no persisted snapshot is changed.
 */
export function parseNoteCompletion(group: Group): NoteBlocks | null {
  if (!/^\s*Complete the (?:notes|summary)\b/i.test(group.instructions) || !group.questions.length) return null
  if (group.questions.some((question) => {
    const definition = parseJson<GapDefinition | null>(question.definitionJson, null)
    return question.type !== 'GapFill' || !definition || definition.summaryTemplate
      || definition.blanks?.length !== 1 || readImage(question.definitionJson)?.url
  })) return null

  const byNumber = new Map(group.questions.map((question) => [question.number, question]))
  if (byNumber.size !== group.questions.length || new Set(group.questions.map((q) => q.id)).size !== group.questions.length) return null
  const markers = /\((\d+)\)[ \t]*(?:\.{3,}|_{3,}|…+)/g
  const seen = new Set<number>()
  const blocks: NoteBlocks = []
  for (const paragraph of group.instructions.split(/\r?\n[ \t]*\r?\n/)) {
    const tokens: NoteToken[] = []
    let cursor = 0
    for (const match of paragraph.matchAll(markers)) {
      const number = Number(match[1])
      const question = byNumber.get(number)
      if (!question || seen.has(number)) return null
      seen.add(number)
      tokens.push(paragraph.slice(cursor, match.index), question)
      cursor = match.index + match[0].length
    }
    tokens.push(paragraph.slice(cursor))
    blocks.push(tokens)
  }
  return seen.size === group.questions.length ? blocks : null
}
