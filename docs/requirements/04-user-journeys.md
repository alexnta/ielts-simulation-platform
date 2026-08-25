# User Journeys

## Start an Attempt

1. The candidate opens the landing page.
2. The system explains that the product is a practice simulator.
3. The candidate optionally enters a display name.
4. The candidate selects a published Academic exam version.
5. The system creates an attempt in `Created` state.
6. The candidate starts the attempt.
7. The server assigns the section start time and deadline.

## Complete a Section

1. The candidate opens the current section.
2. The server returns the section content without answer keys.
3. The candidate answers questions and may mark them for review.
4. The client batches changes after a short debounce.
5. The server validates the attempt state and answer sequence.
6. The UI displays the latest accepted autosave status.
7. The candidate submits the section or moves to the next allowed section.

## Refresh or Reconnect

1. The candidate refreshes the page or loses network connectivity.
2. The client requests the server attempt status on load or reconnect.
3. The server deadline and accepted answer state take precedence over local state.
4. Pending local changes are replayed only if the attempt is still accepting commands.
5. Late or conflicting changes are shown to the candidate and are not silently accepted.

## Submit or Expire

1. The candidate requests submission with an idempotency key, or the server detects expiry.
2. The server serializes pending answer acceptance and submission for the attempt.
3. The server captures one immutable submission snapshot.
4. Repeated submission requests return the existing submission result.
5. The scoring workflow grades objective sections.

## Review Results

1. The candidate opens the result page for the submitted attempt.
2. The system displays Listening and Reading raw scores and optional practice band estimates.
3. The system displays Writing word counts and `Pending evaluation`.
4. The system does not reveal answer keys before the product explicitly supports post-submit review.
