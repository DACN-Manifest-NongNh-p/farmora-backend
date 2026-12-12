package com.agrisupply.platform.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.domain.VerificationTypes;
import com.agrisupply.platform.domain.VerificationTypes.AreaDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.BuyerDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.Decision;
import com.agrisupply.platform.domain.VerificationTypes.DocumentStatus;
import com.agrisupply.platform.domain.VerificationTypes.ReviewStage;
import com.agrisupply.platform.domain.VerificationTypes.StageResult;
import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.domain.VerificationTypes.SupplierDocumentType;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.AccountView;
import com.agrisupply.platform.dto.VerificationDtos.AreaView;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileView;
import com.agrisupply.platform.dto.VerificationDtos.BuyerStageRequest;
import com.agrisupply.platform.dto.VerificationDtos.DecisionRequest;
import com.agrisupply.platform.dto.VerificationDtos.DocumentReviewRequest;
import com.agrisupply.platform.dto.VerificationDtos.InspectionResultRequest;
import com.agrisupply.platform.dto.VerificationDtos.QueueItem;
import com.agrisupply.platform.dto.VerificationDtos.ReasonRequest;
import com.agrisupply.platform.dto.VerificationDtos.SubjectDetail;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileView;
import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.AppUserRepository;
import com.agrisupply.platform.repository.BuyerRepository;
import com.agrisupply.platform.repository.BuyerRepository.BuyerRow;
import com.agrisupply.platform.repository.ProductionAreaRepository;
import com.agrisupply.platform.repository.ProductionAreaRepository.AreaRow;
import com.agrisupply.platform.repository.ReviewSql.Review;
import com.agrisupply.platform.repository.SupplierRepository;
import com.agrisupply.platform.repository.SupplierRepository.SupplierRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository.DocumentRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository.Scope;
import com.agrisupply.platform.repository.VerificationHistoryRepository;
import com.agrisupply.platform.repository.VerificationQueueRepository;

/**
 * The coordinator's side of verification (SRD01-F05, FR-38): the queue, taking a request, document checks, field
 * inspection, decisions and re-verification. Only the coordinator who took a request can decide on it.
 */
@Service
public class CoordinatorVerificationService {

    /** A locked request: its type, key (user id or area UUID), review state and owner. */
    private record Subject(SubjectType type, Object key, String id, Review review, String ownerId) {
        Status status() {
            return VerificationWorkflow.status(review);
        }
    }

    private final UserService users;
    private final AppUserRepository accounts;
    private final SupplierRepository suppliers;
    private final ProductionAreaRepository areas;
    private final BuyerRepository buyers;
    private final VerificationDocumentRepository documents;
    private final VerificationHistoryRepository history;
    private final VerificationQueueRepository queue;
    private final DocumentStorage storage;
    private final PlatformRuleService rules;
    private final VerificationViews views;

    public CoordinatorVerificationService(UserService users, AppUserRepository accounts, SupplierRepository suppliers,
                                          ProductionAreaRepository areas, BuyerRepository buyers,
                                          VerificationDocumentRepository documents, VerificationHistoryRepository history,
                                          VerificationQueueRepository queue, DocumentStorage storage,
                                          PlatformRuleService rules, VerificationViews views) {
        this.users = users;
        this.accounts = accounts;
        this.suppliers = suppliers;
        this.areas = areas;
        this.buyers = buyers;
        this.documents = documents;
        this.history = history;
        this.queue = queue;
        this.storage = storage;
        this.rules = rules;
        this.views = views;
    }

    // ── Queue and detail ───────────────────────────────────────────────────

    /** statuses empty: every submitted request. mine: only the requests the caller has taken. */
    @Transactional
    public List<QueueItem> queue(Jwt jwt, String type, List<String> statuses, boolean mine) {
        UserView me = users.sync(jwt);
        SubjectType subjectType = type == null || type.isBlank() ? null : subjectType(type);
        FieldErrors errors = new FieldErrors();
        for (String status : statuses) {
            errors.oneOf("status", status, Status.class);
        }
        errors.throwIfAny("Unknown status");
        long targetHours = rules.value(PlatformRule.VERIFICATION_TARGET_HOURS).longValue();
        Instant now = Instant.now();
        return queue.find(subjectType == null ? null : subjectType.name(), statuses, mine ? me.id() : null).stream()
                .map(row -> {
                    long waiting = row.submittedAt() == null ? 0 : Duration.between(row.submittedAt(), now).toHours();
                    boolean open = Status.PENDING_VERIFICATION.name().equals(row.status())
                            || Status.UNDER_REVIEW.name().equals(row.status());
                    String stage = SubjectType.BUYER.name().equals(row.subjectType()) && Status.UNDER_REVIEW.name().equals(row.status())
                            ? (history.businessCheckPassed(row.subjectId(), row.reviewRound()) ? "REPRESENTATIVE" : "BUSINESS")
                            : null;
                    return new QueueItem(row.subjectType(), row.subjectId(), row.title(), row.kind(), row.ownerId(),
                            row.ownerName(), row.status(), row.reviewRound(), row.submittedAt(), row.assigneeId(),
                            row.assigneeName(), waiting, open && waiting >= targetHours, stage);
                }).toList();
    }

    /** Everything about one request, with the automatic checks repeated on the data as it is now. */
    @Transactional
    public SubjectDetail detail(Jwt jwt, String type, String id) {
        users.sync(jwt);
        SubjectType subjectType = subjectType(type);
        FieldErrors problems = new FieldErrors();
        return switch (subjectType) {
            case SUPPLIER_IDENTITY -> {
                SupplierRow s = suppliers.find(id).orElseThrow(() -> VerificationWorkflow.notFound("Supplier not found"));
                VerificationRules.supplierComplete(s, documents.active(Scope.SUPPLIER, id), problems);
                SupplierProfileView view = views.supplier(id);
                yield new SubjectDetail(subjectType.name(), id, account(id), view, null, null, problems.asMap());
            }
            case PRODUCTION_AREA -> {
                AreaRow a = areas.find(uuid(id)).orElseThrow(() -> VerificationWorkflow.notFound("Production area not found"));
                VerificationRules.areaComplete(a, areas.crops(a.id()), documents.active(Scope.AREA, a.id()), problems);
                AreaView view = views.area(a);
                yield new SubjectDetail(subjectType.name(), id, account(a.supplierId()), views.supplier(a.supplierId()),
                        view, null, problems.asMap());
            }
            case BUYER -> {
                BuyerRow b = buyers.find(id).orElseThrow(() -> VerificationWorkflow.notFound("Buyer not found"));
                VerificationRules.buyerComplete(b, documents.active(Scope.BUYER, id), problems);
                BuyerProfileView view = views.buyer(id);
                yield new SubjectDetail(subjectType.name(), id, account(id), null, null, view, problems.asMap());
            }
        };
    }

    // ── Taking a request ───────────────────────────────────────────────────

    /** PENDING_VERIFICATION → UNDER_REVIEW, with the caller as assignee (SRD01-FR-28). */
    @Transactional
    public SubjectDetail claim(Jwt jwt, String type, String id) {
        UserView me = users.sync(jwt);
        Subject subject = lock(subjectType(type), id);
        if (subject.status() != Status.PENDING_VERIFICATION) {
            throw VerificationWorkflow.conflict(subject.status() == Status.UNDER_REVIEW
                    ? "Another coordinator has already taken this request" : "This request is not waiting in the queue");
        }
        history.ensureCoordinator(me.id());
        save(subject, VerificationWorkflow.claimed(subject.review(), me.id(), Instant.now()));
        history.event(subject.type(), subject.id(), subject.review().round(), "CLAIMED", me.id(), "COORDINATOR", null);
        return detail(jwt, type, id);
    }

    /** Puts a request the caller took back in the queue, for another coordinator. */
    @Transactional
    public SubjectDetail release(Jwt jwt, String type, String id) {
        UserView me = users.sync(jwt);
        Subject subject = assigned(me, subjectType(type), id);
        save(subject, VerificationWorkflow.released(subject.review()));
        history.event(subject.type(), subject.id(), subject.review().round(), "RELEASED", me.id(), "COORDINATOR", null);
        return detail(jwt, type, id);
    }

    // ── Decisions ──────────────────────────────────────────────────────────

    /**
     * Decision on a supplier identity or a production area (SRD01-FR-30). The record and the new status are written
     * in the same transaction (SRD01-NFR-08).
     */
    @Transactional
    public SubjectDetail decide(Jwt jwt, String type, String id, DecisionRequest request) {
        UserView me = users.sync(jwt);
        SubjectType subjectType = subjectType(type);
        if (subjectType == SubjectType.BUYER) {
            throw VerificationWorkflow.conflict("A buyer profile is decided in two checks: use the stage decision");
        }
        Subject subject = assigned(me, subjectType, id);
        String note = VerificationRules.clean(request.note());
        Decision decision = VerificationTypes.parse(Decision.class, request.decision());
        FieldErrors errors = new FieldErrors();
        errors.required("decision", request.decision());
        errors.oneOf("decision", request.decision(), Decision.class);
        Class<? extends Enum<?>> documentTypes = subjectType == SubjectType.PRODUCTION_AREA
                ? AreaDocumentType.class : SupplierDocumentType.class;
        checkNote(decision == Decision.VERIFIED, decision == Decision.NEEDS_ADDITIONAL_INFORMATION, note,
                request.requestedDocumentTypes(), documentTypes, errors);

        boolean pucConfirmed = Boolean.TRUE.equals(request.pucConfirmed());
        boolean locationConfirmed = Boolean.TRUE.equals(request.locationConfirmed());
        AreaRow area = null;
        if (subjectType == SubjectType.PRODUCTION_AREA) {
            area = areas.find((UUID) subject.key()).orElseThrow();
            if (decision != Decision.NEEDS_ADDITIONAL_INFORMATION && area.inspectionRequested() && area.inspectionResult() == null) {
                throw VerificationWorkflow.conflict("Record the result of the field inspection first");
            }
            if (decision == Decision.VERIFIED) {
                boolean identityVerified = suppliers.find(area.supplierId())
                        .map(s -> VerificationWorkflow.status(s.review()) == Status.VERIFIED).orElse(false);
                if (!identityVerified) {
                    throw VerificationWorkflow.conflict("Verify the supplier's identity before its production areas");
                }
                if (area.puc() != null && !pucConfirmed) {
                    errors.add("pucConfirmed", "Confirm the PUC check before verifying the area");
                }
                if ("MANUAL".equals(area.locationSource()) && !locationConfirmed) {
                    errors.add("locationConfirmed", "The address was typed by hand: confirm the location before verifying");
                }
            }
        }
        errors.throwIfAny("The decision is not complete");

        Instant now = Instant.now();
        Status next = Status.valueOf(decision.name());
        if (subjectType == SubjectType.SUPPLIER_IDENTITY) {
            history.insertDecision(subject.id(), null, subject.review().round(), me.id(), decision.name(), note,
                    request.requestedDocumentTypes(), false, null, false, false);
        } else {
            boolean inspected = area.inspectionResult() != null;
            history.insertDecision(null, area.id(), subject.review().round(), me.id(), decision.name(), note,
                    request.requestedDocumentTypes(), inspected, area.inspectionResult(), pucConfirmed, locationConfirmed);
            if (next == Status.VERIFIED) {
                areas.setConfirmations(area.id(), area.puc() != null && pucConfirmed,
                        locationConfirmed || "SUGGESTION".equals(area.locationSource()));
            }
        }
        save(subject, VerificationWorkflow.decided(subject.review(), next, note, now));
        return detail(jwt, type, id);
    }

    /**
     * One of the two checks of a buyer profile (SRD01-FR-31): the representative check opens once the business check
     * of the round has passed, and the profile is VERIFIED when both have.
     */
    @Transactional
    public SubjectDetail decideBuyerStage(Jwt jwt, String id, BuyerStageRequest request) {
        UserView me = users.sync(jwt);
        Subject subject = assigned(me, SubjectType.BUYER, id);
        BuyerRow buyer = buyers.find(id).orElseThrow();
        String note = VerificationRules.clean(request.note());
        ReviewStage stage = VerificationTypes.parse(ReviewStage.class, request.stage());
        StageResult result = VerificationTypes.parse(StageResult.class, request.result());
        FieldErrors errors = new FieldErrors();
        errors.required("stage", request.stage());
        errors.oneOf("stage", request.stage(), ReviewStage.class);
        errors.required("result", request.result());
        errors.oneOf("result", request.result(), StageResult.class);
        checkNote(result == StageResult.PASSED, result == StageResult.NEEDS_ADDITIONAL_INFORMATION, note,
                request.requestedDocumentTypes(), BuyerDocumentType.class, errors);
        if (request.authorizationExpiryDate() != null && stage != ReviewStage.REPRESENTATIVE) {
            errors.add("authorizationExpiryDate", "Recorded with the representative check");
        }
        errors.throwIfAny("The decision is not complete");

        int round = subject.review().round();
        boolean businessPassed = history.businessCheckPassed(id, round);
        if (stage == ReviewStage.BUSINESS && businessPassed) {
            throw VerificationWorkflow.conflict("The business check has already passed in this round");
        }
        if (stage == ReviewStage.REPRESENTATIVE && !businessPassed) {
            throw VerificationWorkflow.conflict("Pass the business check before the representative check");
        }
        history.insertBuyerCheck(id, round, me.id(), stage.name(), result.name(), note, request.requestedDocumentTypes());
        if (stage == ReviewStage.REPRESENTATIVE && request.authorizationExpiryDate() != null) {
            buyers.setAuthorizationExpiry(id, request.authorizationExpiryDate());
        } else if (stage == ReviewStage.REPRESENTATIVE && result == StageResult.PASSED
                && !"AUTHORIZED_REPRESENTATIVE".equals(buyer.repType())) {
            buyers.setAuthorizationExpiry(id, null);
        }

        Status next = switch (result) {
            case PASSED -> stage == ReviewStage.REPRESENTATIVE ? Status.VERIFIED : null;
            case NEEDS_ADDITIONAL_INFORMATION -> Status.NEEDS_ADDITIONAL_INFORMATION;
            case REJECTED -> Status.REJECTED;
        };
        if (next != null) {
            save(subject, VerificationWorkflow.decided(subject.review(), next, note, Instant.now()));
        }
        return detail(jwt, SubjectType.BUYER.path(), id);
    }

    /** Check of one document: accepted, needs replacement or rejected, with a note for the last two (SRD01-FR-32). */
    @Transactional
    public SubjectDetail reviewDocument(Jwt jwt, String type, String id, UUID documentId, DocumentReviewRequest request) {
        UserView me = users.sync(jwt);
        Subject subject = assigned(me, subjectType(type), id);
        Scope scope = scope(subject.type());
        DocumentRow document = documents.find(scope, documentId)
                .filter(d -> subject.id().equals(d.owner()) && d.removedAt() == null)
                .orElseThrow(() -> VerificationWorkflow.notFound("Document not found"));
        String note = VerificationRules.clean(request.note());
        FieldErrors errors = new FieldErrors();
        errors.required("status", request.status());
        errors.oneOf("status", request.status(), DocumentStatus.class);
        if (DocumentStatus.PENDING.name().equals(request.status())) {
            errors.add("status", "Choose ACCEPTED, NEEDS_REPLACEMENT or REJECTED");
        }
        if (!DocumentStatus.ACCEPTED.name().equals(request.status())) {
            errors.required("note", note);
        }
        errors.throwIfAny("The document check is not complete");
        documents.review(scope, documentId, request.status(), me.id(), note);
        history.event(subject.type(), subject.id(), subject.review().round(), "DOCUMENT_REVIEWED", me.id(), "COORDINATOR",
                document.documentType() + " " + request.status() + (note == null ? "" : ": " + note));
        return detail(jwt, type, id);
    }

    // ── Field inspection (production areas) ────────────────────────────────

    @Transactional
    public SubjectDetail requestInspection(Jwt jwt, String id, ReasonRequest request) {
        UserView me = users.sync(jwt);
        Subject subject = assigned(me, SubjectType.PRODUCTION_AREA, id);
        String reason = VerificationRules.clean(request == null ? null : request.reason());
        areas.requestInspection((UUID) subject.key());
        history.event(subject.type(), subject.id(), subject.review().round(), "INSPECTION_REQUESTED", me.id(),
                "COORDINATOR", reason);
        return detail(jwt, SubjectType.PRODUCTION_AREA.path(), id);
    }

    @Transactional
    public SubjectDetail recordInspection(Jwt jwt, String id, InspectionResultRequest request) {
        UserView me = users.sync(jwt);
        Subject subject = assigned(me, SubjectType.PRODUCTION_AREA, id);
        AreaRow area = areas.find((UUID) subject.key()).orElseThrow();
        if (!area.inspectionRequested()) {
            throw VerificationWorkflow.conflict("Assign a field inspection first");
        }
        String result = VerificationRules.clean(request.result());
        if (result == null) {
            throw new FieldErrors().add("result", "Required").asException();
        }
        areas.recordInspection(area.id(), result);
        history.event(subject.type(), subject.id(), subject.review().round(), "INSPECTION_RECORDED", me.id(),
                "COORDINATOR", result);
        return detail(jwt, SubjectType.PRODUCTION_AREA.path(), id);
    }

    // ── Re-verification ────────────────────────────────────────────────────

    /** A VERIFIED request goes back to the queue as a new round, with the reason shown to its owner (SRD01-FR-38). */
    @Transactional
    public SubjectDetail requestReverification(Jwt jwt, String type, String id, ReasonRequest request) {
        UserView me = users.sync(jwt);
        Subject subject = lock(subjectType(type), id);
        if (subject.status() != Status.VERIFIED) {
            throw VerificationWorkflow.conflict("Only a verified profile or area can be sent for re-verification");
        }
        String reason = VerificationRules.clean(request == null ? null : request.reason());
        if (reason == null) {
            throw new FieldErrors().add("reason", "Give the reason for re-verification").asException();
        }
        Review next = VerificationWorkflow.submitted(subject.review(), Instant.now(), reason);
        save(subject, next);
        if (subject.type() == SubjectType.PRODUCTION_AREA) {
            areas.setConfirmations((UUID) subject.key(), false, false);
            areas.clearInspection((UUID) subject.key());
        }
        history.event(subject.type(), subject.id(), next.round(), "REVERIFICATION_REQUESTED", me.id(), "COORDINATOR", reason);
        return detail(jwt, type, id);
    }

    @Transactional
    public DocumentStorage.Download download(Jwt jwt, String type, String id, UUID documentId) {
        users.sync(jwt);
        SubjectType subjectType = subjectType(type);
        String owner = subjectType == SubjectType.PRODUCTION_AREA ? uuid(id).toString() : id;
        DocumentRow document = documents.find(scope(subjectType), documentId)
                .filter(d -> owner.equals(d.owner()))
                .orElseThrow(() -> VerificationWorkflow.notFound("Document not found"));
        if (!document.hasFile()) {
            throw VerificationWorkflow.notFound("This document has no file");
        }
        return new DocumentStorage.Download(storage.load(document.fileUrl()), document.fileName(), document.contentType());
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    /** Note required unless passed; for a request for more information, also the document types to provide. */
    private static void checkNote(boolean passed, boolean needsInformation, String note, List<String> requestedTypes,
                                  Class<? extends Enum<?>> documentTypes, FieldErrors errors) {
        if (!passed) {
            errors.required("note", note);
        }
        if (note != null && note.length() > 4000) {
            errors.add("note", "At most 4000 characters");
        }
        if (needsInformation) {
            errors.required("requestedDocumentTypes", requestedTypes);
        }
        if (requestedTypes != null) {
            for (String requested : requestedTypes) {
                errors.required("requestedDocumentTypes", requested);
                if (requested != null && java.util.Arrays.stream(documentTypes.getEnumConstants())
                        .noneMatch(type -> type.name().equals(requested))) {
                    errors.add("requestedDocumentTypes", "Unknown document type: " + requested);
                }
            }
        }
    }

    private Subject assigned(UserView me, SubjectType type, String id) {
        Subject subject = lock(type, id);
        if (subject.status() != Status.UNDER_REVIEW) {
            throw VerificationWorkflow.conflict("Take the request from the queue first");
        }
        if (!me.id().equals(subject.review().assigneeId())) {
            throw VerificationWorkflow.conflict("This request is with " + subject.review().assigneeName());
        }
        return subject;
    }

    private Subject lock(SubjectType type, String id) {
        return switch (type) {
            case SUPPLIER_IDENTITY -> suppliers.findForUpdate(id)
                    .map(s -> new Subject(type, id, id, s.review(), id))
                    .orElseThrow(() -> VerificationWorkflow.notFound("Supplier not found"));
            case PRODUCTION_AREA -> areas.findForUpdate(uuid(id))
                    .map(a -> new Subject(type, a.id(), a.id().toString(), a.review(), a.supplierId()))
                    .orElseThrow(() -> VerificationWorkflow.notFound("Production area not found"));
            case BUYER -> buyers.findForUpdate(id)
                    .map(b -> new Subject(type, id, id, b.review(), id))
                    .orElseThrow(() -> VerificationWorkflow.notFound("Buyer not found"));
        };
    }

    private void save(Subject subject, Review review) {
        switch (subject.type()) {
            case SUPPLIER_IDENTITY -> suppliers.saveReview(subject.id(), review);
            case PRODUCTION_AREA -> areas.saveReview((UUID) subject.key(), review);
            case BUYER -> buyers.saveReview(subject.id(), review);
        }
    }

    private static Scope scope(SubjectType type) {
        return switch (type) {
            case SUPPLIER_IDENTITY -> Scope.SUPPLIER;
            case PRODUCTION_AREA -> Scope.AREA;
            case BUYER -> Scope.BUYER;
        };
    }

    private AccountView account(String userId) {
        return accounts.findById(userId)
                .map(u -> {
                    String name = String.join(" ", List.of(u.getFirstName() == null ? "" : u.getFirstName(),
                            u.getLastName() == null ? "" : u.getLastName())).trim();
                    return new AccountView(u.getKeycloakId(), u.getUsername(), name.isEmpty() ? u.getUsername() : name,
                            u.getEmail(), u.getPhone(), u.isEmailVerified());
                })
                .orElse(new AccountView(userId, null, null, null, null, false));
    }

    private static SubjectType subjectType(String value) {
        SubjectType type = SubjectType.fromPath(value);
        if (type == null) {
            throw VerificationWorkflow.notFound("Unknown request type: " + value);
        }
        return type;
    }

    private static UUID uuid(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException invalid) {
            throw VerificationWorkflow.notFound("Production area not found");
        }
    }
}
