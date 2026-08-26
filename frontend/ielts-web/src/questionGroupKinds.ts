import type { Group } from './examTypes'
import { parseJson } from './examTypes'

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
