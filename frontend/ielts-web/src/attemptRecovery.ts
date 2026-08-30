import type { AnswerValue } from './examTypes'
import type { PendingMutationBatch } from './indexedDbAttemptQueue'

/**
 * What to do with each batch still sitting in local recovery storage when an
 * attempt is reopened.
 *
 * <p>Three outcomes, and the difference between them decides whether a
 * candidate's answers survive:
 *
 * <ul>
 * <li>{@code replay} — ours, and ahead of what the server has accepted. These
 *     are the answers that would be lost otherwise.
 * <li>{@code discard} — ours, but the server already has them. Kept any longer
 *     they would be re-sent for ever, since the server answers Duplicate and the
 *     batch never clears.
 * <li>{@code foreign} — written by another tab or another device. Left exactly
 *     where they are: that client is still responsible for them, and replaying
 *     them here would resurrect answers the candidate may have since changed.
 * </ul>
 */
export type ReplayPlan = {
  replay: PendingMutationBatch[]
  discard: PendingMutationBatch[]
  foreign: PendingMutationBatch[]
}

export function planReplay(
  pending: PendingMutationBatch[],
  clientInstanceId: string,
  lastAcceptedSequence: number,
): ReplayPlan {
  const plan: ReplayPlan = { replay: [], discard: [], foreign: [] }

  for (const batch of pending) {
    if (batch.clientInstanceId !== clientInstanceId) {
      plan.foreign.push(batch)
    } else if (batch.sequence <= lastAcceptedSequence) {
      plan.discard.push(batch)
    } else {
      plan.replay.push(batch)
    }
  }

  // Oldest first: a later batch is meant to overwrite an earlier one, and
  // sending them out of order would leave the earlier answer standing.
  plan.replay.sort((left, right) => left.sequence - right.sequence)
  return plan
}

/**
 * The answers, flags and sequence to put back on screen from batches that have
 * not reached the server.
 *
 * <p>Applied oldest first so the newest value for a question wins, which is the
 * same order they will be transmitted in.
 */
export function restoredStateFrom(batches: PendingMutationBatch[]): {
  answers: Record<string, AnswerValue>
  reviewFlags: Record<string, boolean>
  sequence: number
} {
  const answers: Record<string, AnswerValue> = {}
  const reviewFlags: Record<string, boolean> = {}
  let sequence = 0

  for (const batch of [...batches].sort((left, right) => left.sequence - right.sequence)) {
    for (const mutation of batch.answerMutations) {
      answers[mutation.questionId] = mutation.value
    }
    for (const mutation of batch.reviewMutations) {
      reviewFlags[mutation.questionId] = mutation.isFlagged
    }
    sequence = Math.max(sequence, batch.sequence)
  }

  return { answers, reviewFlags, sequence }
}
