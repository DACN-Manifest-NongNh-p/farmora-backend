package com.agrisupply.platform.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.domain.VerificationTypes;
import com.agrisupply.platform.domain.VerificationTypes.BuyerDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileRequest;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileView;
import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.BuyerRepository;
import com.agrisupply.platform.repository.BuyerRepository.BuyerRow;
import com.agrisupply.platform.repository.ReviewSql.Review;
import com.agrisupply.platform.repository.SupplierRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository.DocumentRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository.Scope;
import com.agrisupply.platform.repository.VerificationHistoryRepository;

/** The buyer's own profile: draft, documents, submit, edits and re-verification (SRD01-F04, F06). */
@Service
public class BuyerVerificationService {

    private final UserService users;
    private final BuyerRepository buyers;
    private final SupplierRepository suppliers;
    private final VerificationDocumentRepository documents;
    private final VerificationHistoryRepository history;
    private final DocumentStorage storage;
    private final PlatformRuleService rules;
    private final VerificationViews views;
    private final boolean requireVerifiedEmail;

    public BuyerVerificationService(UserService users, BuyerRepository buyers, SupplierRepository suppliers,
                                    VerificationDocumentRepository documents, VerificationHistoryRepository history,
                                    DocumentStorage storage, PlatformRuleService rules, VerificationViews views,
                                    @Value("${app.verification.require-verified-email:false}") boolean requireVerifiedEmail) {
        this.users = users;
        this.buyers = buyers;
        this.suppliers = suppliers;
        this.documents = documents;
        this.history = history;
        this.storage = storage;
        this.rules = rules;
        this.views = views;
        this.requireVerifiedEmail = requireVerifiedEmail;
    }

    @Transactional
    public BuyerProfileView profile(Jwt jwt) {
        return views.buyer(users.sync(jwt).id());
    }

    /**
     * Saves the profile. Procurement information is free to change at any time. On a VERIFIED profile a change to a
     * critical field sends it back to the queue (SRD01-FR-37); on a profile waiting for more information, a change to
     * the business details voids a business check already passed in this round.
     */
    @Transactional
    public BuyerProfileView update(Jwt jwt, BuyerProfileRequest input) {
        UserView me = users.sync(jwt);
        BuyerProfileRequest request = VerificationRules.clean(input);
        FieldErrors errors = new FieldErrors();
        VerificationRules.buyerFormat(request, errors);
        List<Long> productIds = request.procurementProductIds().stream().filter(Objects::nonNull).distinct().toList();
        Set<Long> known = new HashSet<>(buyers.activeProducts(productIds));
        if (request.procurementProductIds().stream().anyMatch(id -> id == null || !known.contains(id))) {
            errors.add("procurementProductIds", "Unknown product");
        }
        errors.throwIfAny("Some fields are not valid");

        BuyerRow before = lockOwn(me.id());
        Status status = VerificationWorkflow.status(before.review());
        if (!status.ownerCanEdit()) {
            throw VerificationWorkflow.conflict("The profile is waiting for or under verification and cannot be changed now");
        }
        buyers.updateDetails(me.id(), request);
        BuyerRow after = buyers.find(me.id()).orElseThrow();
        int round = before.review().round();

        if (status == Status.VERIFIED) {
            List<String> changed = VerificationRules.buyerCriticalChanges(before, after);
            if (changed.isEmpty()) {
                history.event(SubjectType.BUYER, me.id(), round, "EDITED", me.id(), "BUYER",
                        "Contact, description or procurement details changed");
            } else {
                requireComplete(me, after);
                Review next = VerificationWorkflow.submitted(before.review(), Instant.now(), null);
                buyers.saveReview(me.id(), next);
                history.event(SubjectType.BUYER, me.id(), next.round(), "REVERIFICATION_ON_EDIT", me.id(), "BUYER",
                        "Changed: " + String.join(", ", changed));
            }
        } else if (status == Status.NEEDS_ADDITIONAL_INFORMATION) {
            List<String> changed = VerificationRules.buyerBusinessChanges(before, after);
            if (!changed.isEmpty()) {
                history.event(SubjectType.BUYER, me.id(), round, "BUSINESS_DETAILS_CHANGED", me.id(), "BUYER",
                        "Changed: " + String.join(", ", changed));
            }
        }
        return views.buyer(me.id());
    }

    @Transactional
    public BuyerProfileView submit(Jwt jwt) {
        UserView me = users.sync(jwt);
        BuyerRow buyer = buyers.findForUpdate(me.id())
                .orElseThrow(() -> VerificationWorkflow.conflict("Fill in the profile before submitting it"));
        Review review = buyer.review();
        Status status = VerificationWorkflow.status(review);
        if (status != Status.NOT_SUBMITTED && status != Status.NEEDS_ADDITIONAL_INFORMATION && status != Status.REJECTED) {
            throw VerificationWorkflow.conflict("The profile is already submitted or verified");
        }
        if (status == Status.REJECTED) {
            Instant at = VerificationWorkflow.resubmitAvailableAt(review, history.lastBuyerRejection(me.id()),
                    rules.value(PlatformRule.VERIFICATION_RESUBMIT_WAIT_HOURS));
            if (at != null) {
                throw VerificationWorkflow.conflict("The profile can be submitted again from " + at);
            }
        }
        requireComplete(me, buyer);
        Review next = VerificationWorkflow.submitted(review, Instant.now(), null);
        buyers.saveReview(me.id(), next);
        history.event(SubjectType.BUYER, me.id(), next.round(),
                status == Status.NEEDS_ADDITIONAL_INFORMATION ? "RESUBMITTED" : "SUBMITTED", me.id(), "BUYER", null);
        return views.buyer(me.id());
    }

    @Transactional
    public BuyerProfileView upload(Jwt jwt, String documentType, String description, MultipartFile file) {
        UserView me = users.sync(jwt);
        if (VerificationTypes.parse(BuyerDocumentType.class, documentType) == null) {
            throw new FieldErrors().add("documentType", "Unknown document type: " + documentType).asException();
        }
        String note = VerificationRules.clean(description);
        if (note != null && note.length() > 1000) {
            throw new FieldErrors().add("description", "At most 1000 characters").asException();
        }
        BuyerRow buyer = lockOwn(me.id());
        if (!VerificationWorkflow.status(buyer.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the profile waits for or is under verification");
        }
        DocumentStorage.StoredFile stored = storage.store(file);
        documents.insert(Scope.BUYER, me.id(), documentType, stored.fileName(), stored.key(), stored.contentType(),
                stored.sizeBytes(), note);
        history.event(SubjectType.BUYER, me.id(), buyer.review().round(), "DOCUMENT_ADDED", me.id(), "BUYER",
                documentType + ": " + stored.fileName());
        return views.buyer(me.id());
    }

    /** Types in a document instead of uploading it; a newer declaration of the same type replaces the older one. */
    @Transactional
    public BuyerProfileView declare(Jwt jwt, String documentType, java.util.Map<String, String> fields) {
        UserView me = users.sync(jwt);
        java.util.Map<String, String> details = DocumentFields.validate(Scope.BUYER, documentType, fields);
        BuyerRow buyer = lockOwn(me.id());
        if (!VerificationWorkflow.status(buyer.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the profile waits for or is under verification");
        }
        if (!"OTHER".equals(documentType)) {
            documents.active(Scope.BUYER, me.id()).stream().filter(d -> documentType.equals(d.documentType()))
                    .forEach(d -> documents.markRemoved(Scope.BUYER, d.id()));
        }
        documents.insertDeclared(Scope.BUYER, me.id(), documentType, details);
        history.event(SubjectType.BUYER, me.id(), buyer.review().round(), "DOCUMENT_ADDED", me.id(), "BUYER", documentType);
        return views.buyer(me.id());
    }

    @Transactional
    public BuyerProfileView removeDocument(Jwt jwt, UUID documentId) {
        UserView me = users.sync(jwt);
        BuyerRow buyer = lockOwn(me.id());
        DocumentRow document = ownDocument(me.id(), documentId);
        Status status = VerificationWorkflow.status(buyer.review());
        if (!status.ownerCanEdit() || status == Status.VERIFIED) {
            throw VerificationWorkflow.conflict("Documents of a submitted or verified profile cannot be removed");
        }
        documents.markRemoved(Scope.BUYER, documentId);
        history.event(SubjectType.BUYER, me.id(), buyer.review().round(), "DOCUMENT_REMOVED", me.id(), "BUYER",
                document.label());
        return views.buyer(me.id());
    }

    @Transactional
    public DocumentStorage.Download download(Jwt jwt, UUID documentId) {
        UserView me = users.sync(jwt);
        DocumentRow document = ownDocument(me.id(), documentId);
        if (!document.hasFile()) {
            throw VerificationWorkflow.notFound("This document has no file");
        }
        return new DocumentStorage.Download(storage.load(document.fileUrl()), document.fileName(), document.contentType());
    }

    private void requireComplete(UserView me, BuyerRow buyer) {
        FieldErrors errors = new FieldErrors();
        if (requireVerifiedEmail && !me.emailVerified()) {
            errors.add("email", "Verify your email address first");
        }
        VerificationRules.buyerComplete(buyer, documents.active(Scope.BUYER, buyer.userId()), errors);
        errors.throwIfAny("The profile is not complete");
    }

    /** The caller's buyer row, created on first use. One account holds one role (SRD01-D02). */
    private BuyerRow lockOwn(String userId) {
        if (suppliers.exists(userId)) {
            throw VerificationWorkflow.conflict("This account already has a supplier profile; one account holds one role");
        }
        buyers.insertIfMissing(userId);
        return buyers.findForUpdate(userId).orElseThrow();
    }

    private DocumentRow ownDocument(String userId, UUID documentId) {
        return documents.find(Scope.BUYER, documentId)
                .filter(d -> userId.equals(d.owner()) && d.removedAt() == null)
                .orElseThrow(() -> VerificationWorkflow.notFound("Document not found"));
    }
}
