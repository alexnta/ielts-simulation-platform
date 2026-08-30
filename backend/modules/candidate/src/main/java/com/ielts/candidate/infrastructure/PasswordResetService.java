package com.ielts.candidate.infrastructure;

import com.ielts.candidate.domain.Candidate;
import com.ielts.candidate.domain.PasswordReset;
import com.ielts.security.PasswordHasher;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sending a reset link, and honouring it.
 *
 * <p>Requesting one says the same thing whatever happens — that if the address
 * belongs to an account, a link is on its way. Confirming that an address is
 * registered would turn this endpoint into a way to enumerate the roll, which is
 * the usual mistake in a forgotten-password flow.
 */
@Service
public class PasswordResetService {

    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetService.class);

    private final CandidateRepository candidates;
    private final PasswordResetRepository resets;
    private final CandidateResetProperties properties;
    private final Optional<JavaMailSender> mail;

    public PasswordResetService(
            CandidateRepository candidates,
            PasswordResetRepository resets,
            CandidateResetProperties properties,
            Optional<JavaMailSender> mail) {
        this.candidates = candidates;
        this.resets = resets;
        this.properties = properties;
        this.mail = mail;
    }

    public boolean isUsable() {
        return properties.isUsable() && mail.isPresent();
    }

    /**
     * Always succeeds from the caller's point of view. Nothing is sent when the
     * address belongs to no account, or to a deactivated one, or when the
     * feature is off — and the response is the same in every case.
     */
    @Transactional
    public void request(String email) {
        if (!isUsable()) {
            return;
        }

        Optional<Candidate> found = candidates.findByEmail(Candidate.normalizeEmail(email))
                .filter(Candidate::isActive);
        if (found.isEmpty()) {
            return;
        }

        Candidate candidate = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // Asking again retires the earlier links. Otherwise a message sent to an
        // address the candidate has since lost stays usable for its whole hour.
        for (PasswordReset outstanding : resets.findByCandidateIdAndUsedAtIsNull(candidate.getId())) {
            outstanding.markUsed(now);
            resets.save(outstanding);
        }

        PasswordReset.Issued issued =
                PasswordReset.issue(candidate.getId(), now, properties.getLifetimeMinutes());
        resets.save(issued.reset());
        send(candidate, issued.token());
    }

    /** Empty when the token is unknown, already used, or past its expiry. */
    @Transactional
    public Optional<String> reset(String token, String newPassword) {
        if (!isUsable() || token == null || token.isBlank()) {
            return Optional.of("That reset link is no longer valid.");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Optional<PasswordReset> found = resets.findByTokenHash(PasswordReset.hash(token))
                .filter(reset -> reset.isUsable(now));
        if (found.isEmpty()) {
            // One message for unknown, used and expired: which of the three it
            // was is not the caller's business.
            return Optional.of("That reset link is no longer valid.");
        }

        PasswordReset reset = found.get();
        Optional<Candidate> candidate = candidates.findById(reset.getCandidateId()).filter(Candidate::isActive);
        if (candidate.isEmpty()) {
            return Optional.of("That reset link is no longer valid.");
        }

        // changePassword bumps the token version, so every session opened with
        // the old password stops working the moment the new one is set. That is
        // the point of a reset: whoever knew the old password is locked out.
        candidate.get().changePassword(PasswordHasher.hash(newPassword));
        candidates.save(candidate.get());
        reset.markUsed(now);
        resets.save(reset);
        return Optional.empty();
    }

    private void send(Candidate candidate, String token) {
        String link = properties.getSiteUrl().replaceAll("/+$", "") + "/reset-password?token=" + token;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getFromAddress());
        message.setTo(candidate.getEmail());
        message.setSubject("Reset your IELTS practice password");
        message.setText("Someone asked to reset the password for this account.\n\n"
                + link + "\n\n"
                + "The link works once and expires in " + properties.getLifetimeMinutes() + " minutes.\n"
                + "If this was not you, nothing has changed and you can ignore this message.\n");

        try {
            mail.orElseThrow().send(message);
        } catch (RuntimeException exception) {
            // Logged without the token or the link, either of which would put a
            // working key to the account in the log file.
            LOG.warn("Could not send a password reset email to candidate {}.", candidate.getId(), exception);
        }
    }
}
