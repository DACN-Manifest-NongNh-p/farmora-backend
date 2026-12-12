package com.agrisupply.platform.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.dto.VerificationDtos.ReviewView;
import com.agrisupply.platform.repository.ReviewSql.Review;

/**
 * Status changes of the shared life cycle (SRD01 §5.3). A review round runs from a submission to a final decision:
 * submitting again after NEEDS_ADDITIONAL_INFORMATION continues the round, any other submission starts a new one.
 */
final class VerificationWorkflow {

    private VerificationWorkflow() {
    }

    static Status status(Review review) {
        return Status.valueOf(review.status());
    }

    /** To PENDING_VERIFICATION, for the queue. note is shown to the owner (a re-verification reason), or null. */
    static Review submitted(Review review, Instant now, String note) {
        boolean sameRound = status(review) == Status.NEEDS_ADDITIONAL_INFORMATION && review.round() > 0;
        return new Review(Status.PENDING_VERIFICATION.name(), sameRound ? review.round() : review.round() + 1, now,
                null, null, null, null, note);
    }

    static boolean startsNewRound(Review review) {
        return status(review) != Status.NEEDS_ADDITIONAL_INFORMATION || review.round() == 0;
    }

    static Review claimed(Review review, String coordinatorId, Instant now) {
        return new Review(Status.UNDER_REVIEW.name(), review.round(), review.submittedAt(), coordinatorId, null, now,
                null, review.note());
    }

    static Review released(Review review) {
        return new Review(Status.PENDING_VERIFICATION.name(), review.round(), review.submittedAt(), null, null, null,
                null, review.note());
    }

    /** The final or interim decision; the assignee is cleared, the decision record keeps who decided. */
    static Review decided(Review review, Status status, String note, Instant now) {
        return new Review(status.name(), review.round(), review.submittedAt(), null, null, null,
                status == Status.VERIFIED ? now : null, status == Status.VERIFIED ? null : note);
    }

    /** When a REJECTED request may be submitted again; null when it may now (or is not rejected). */
    static Instant resubmitAvailableAt(Review review, Instant lastRejection, BigDecimal waitHours) {
        if (status(review) != Status.REJECTED || lastRejection == null || waitHours.signum() <= 0) {
            return null;
        }
        Instant at = lastRejection.plus(Duration.ofMinutes(waitHours.multiply(BigDecimal.valueOf(60)).longValue()));
        return at.isAfter(Instant.now()) ? at : null;
    }

    static ReviewView view(Review review, Instant resubmitAvailableAt) {
        return new ReviewView(review.status(), review.round(), review.submittedAt(), review.assigneeId(),
                review.assigneeName(), review.assignedAt(), review.verifiedAt(), review.note(), resubmitAvailableAt);
    }

    static Review empty() {
        return new Review(Status.NOT_SUBMITTED.name(), 0, null, null, null, null, null, null);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
