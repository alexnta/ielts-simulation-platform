export function countWords(value: string): number {
  const normalized = value.trim()
  if (!normalized) return 0

  const matches = normalized.match(/[\p{L}\p{N}]+(?:['’-][\p{L}\p{N}]+)*/gu)
  return matches?.length ?? 0
}
