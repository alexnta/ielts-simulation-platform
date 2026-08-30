package com.ielts.contracts;

import java.util.UUID;

/**
 * Who is allowed to see or change one attempt.
 *
 * <p>Sitting a test without an account stays supported, so an attempt nobody
 * signed in for belongs to nobody and anyone holding its id may work on it —
 * that id is the only thing the candidate has. But once someone signed in, the
 * attempt is theirs: their paper, their answers, their result, and their submit
 * button. Another caller holding the id must not be able to read it or, worse,
 * end it early.
 *
 * <p>Owned by Attempt, which is the only module that knows whose an attempt is.
 * Report consumes it rather than keeping its own copy of the answer, so there is
 * one rule and not two that can drift apart.
 */
public interface AttemptAccessPolicy {

    /**
     * Whether a caller may act on an attempt. {@code callerCandidateId} is null
     * for a caller who is not signed in.
     *
     * <p>An unknown attempt returns true: whether it exists is the caller's own
     * lookup to fail, and answering differently here would turn this into a way
     * to ask which attempt ids are real.
     */
    boolean mayAccess(UUID attemptId, UUID callerCandidateId);
}
