package com.agrisupply.platform.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.domain.VerificationTypes;
import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.domain.VerificationTypes.SupplierDocumentType;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileRequest;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileView;
import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.BuyerRepository;
import com.agrisupply.platform.repository.ReviewSql.Review;
import com.agrisupply.platform.repository.SupplierRepository;
import com.agrisupply.platform.repository.SupplierRepository.SupplierRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository.DocumentRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository.Scope;
import com.agrisupply.platform.repository.VerificationHistoryRepository;

/** The supplier's own identity profile: draft, documents, submit, edits and re-verification (SRD01-F02, F06). */
@Service
public class SupplierVerificationService {

    private final UserService users;
    private final SupplierRepository suppliers;
    private final BuyerRepository buyers;
    private final VerificationDocumentRepository documents;
    private final VerificationHistoryRepository history;
    private final DocumentStorage storage;
    private final PlatformRuleService rules;
    private final VerificationViews views;
    private final boolean requireVerifiedEmail;

    public SupplierVerificationService(UserService users, SupplierRepository suppliers, BuyerRepository buyers,
                                       VerificationDocumentRepository documents, VerificationHistoryRepository history,
                                       DocumentStorage storage, PlatformRuleService rules, VerificationViews views,
                                       @Value("${app.verification.require-verified-email:false}") boolean requireVerifiedEmail) {
        this.users = users;
        this.suppliers = suppliers;
        this.buyers = buyers;
        this.documents = documents;
        this.history = history;
        this.storage = storage;
        this.rules = rules;
        this.views = views;
        this.requireVerifiedEmail = requireVerifiedEmail;
    }

    @Transactional
    public SupplierProfileView profile(Jwt jwt) {
        return views.supplier(users.sync(jwt).id());
    }

    /** Saves the profile. On a VERIFIED profile a change to a critical field sends it back to the queue (SRD01-FR-37). */
    @Transactional
    public SupplierProfileView update(Jwt jwt, SupplierProfileRequest input) {
        UserView me = users.sync(jwt);
        SupplierProfileRequest request = VerificationRules.clean(input);
        FieldErrors errors = new FieldErrors();
        VerificationRules.supplierFormat(request, errors);
        errors.throwIfAny("Some fields are not valid");

        SupplierRow before = lockOwn(me.id());
        Status status = VerificationWorkflow.status(before.review());
        if (!status.ownerCanEdit()) {
            throw VerificationWorkflow.conflict("The profile is waiting for or under verification and cannot be changed now");
        }
        suppliers.updateDetails(me.id(), request);
        SupplierRow after = suppliers.find(me.id()).orElseThrow();

        if (status == Status.VERIFIED) {
            List<String> changed = VerificationRules.supplierCriticalChanges(before, after);
            if (changed.isEmpty()) {
                history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), before.review().round(), "EDITED", me.id(), "SUPPLIER",
                        "Contact details changed");
            } else {
                requireComplete(me, after);
                Review next = VerificationWorkflow.submitted(before.review(), Instant.now(), null);
                suppliers.saveReview(me.id(), next);
                history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), next.round(), "REVERIFICATION_ON_EDIT", me.id(),
                        "SUPPLIER", "Changed: " + String.join(", ", changed));
            }
        }
        return views.supplier(me.id());
    }

    /** Runs the automatic checks; only a profile that passes them enters the queue (SRD01-FR-10 → FR-12). */
    @Transactional
    public SupplierProfileView submit(Jwt jwt) {
        UserView me = users.sync(jwt);
        SupplierRow supplier = suppliers.findForUpdate(me.id())
                .orElseThrow(() -> VerificationWorkflow.conflict("Fill in the profile before submitting it"));
        Review review = supplier.review();
        Status status = VerificationWorkflow.status(review);
        if (status != Status.NOT_SUBMITTED && status != Status.NEEDS_ADDITIONAL_INFORMATION && status != Status.REJECTED) {
            throw VerificationWorkflow.conflict("The profile is already submitted or verified");
        }
        if (status == Status.REJECTED) {
            Instant at = VerificationWorkflow.resubmitAvailableAt(review, history.lastRejection(me.id(), null),
                    rules.value(PlatformRule.VERIFICATION_RESUBMIT_WAIT_HOURS));
            if (at != null) {
                throw VerificationWorkflow.conflict("The profile can be submitted again from " + at);
            }
        }
        requireComplete(me, supplier);
        Review next = VerificationWorkflow.submitted(review, Instant.now(), null);
        suppliers.saveReview(me.id(), next);
        history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), next.round(),
                status == Status.NEEDS_ADDITIONAL_INFORMATION ? "RESUBMITTED" : "SUBMITTED", me.id(), "SUPPLIER", null);
        return views.supplier(me.id());
    }

    @Transactional
    public SupplierProfileView upload(Jwt jwt, String documentType, MultipartFile file) {
        UserView me = users.sync(jwt);
        if (VerificationTypes.parse(SupplierDocumentType.class, documentType) == null) {
            throw new FieldErrors().add("documentType", "Unknown document type: " + documentType).asException();
        }
        SupplierRow supplier = lockOwn(me.id());
        if (!VerificationWorkflow.status(supplier.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the profile waits for or is under verification");
        }
        DocumentStorage.StoredFile stored = storage.store(file);
        documents.insert(Scope.SUPPLIER, me.id(), documentType, stored.fileName(), stored.key(), stored.contentType(),
                stored.sizeBytes(), null);
        history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), supplier.review().round(), "DOCUMENT_ADDED", me.id(),
                "SUPPLIER", documentType + ": " + stored.fileName());
        return views.supplier(me.id());
    }

    /** Types in a document instead of uploading it; a newer declaration of the same type replaces the older one. */
    @Transactional
    public SupplierProfileView declare(Jwt jwt, String documentType, java.util.Map<String, String> fields) {
        UserView me = users.sync(jwt);
        java.util.Map<String, String> details = DocumentFields.validate(Scope.SUPPLIER, documentType, fields);
        SupplierRow supplier = lockOwn(me.id());
        if (!VerificationWorkflow.status(supplier.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the profile waits for or is under verification");
        }
        if (!"OTHER".equals(documentType)) {
            documents.active(Scope.SUPPLIER, me.id()).stream().filter(d -> documentType.equals(d.documentType()))
                    .forEach(d -> documents.markRemoved(Scope.SUPPLIER, d.id()));
        }
        documents.insertDeclared(Scope.SUPPLIER, me.id(), documentType, details);
        history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), supplier.review().round(), "DOCUMENT_ADDED", me.id(),
                "SUPPLIER", documentType);
        return views.supplier(me.id());
    }

    @Transactional
    public SupplierProfileView removeDocument(Jwt jwt, UUID documentId) {
        UserView me = users.sync(jwt);
        SupplierRow supplier = lockOwn(me.id());
        DocumentRow document = ownDocument(me.id(), documentId);
        Status status = VerificationWorkflow.status(supplier.review());
        if (status == Status.UNDER_REVIEW || status == Status.PENDING_VERIFICATION || status == Status.VERIFIED) {
            throw VerificationWorkflow.conflict("Documents of a submitted or verified profile cannot be removed");
        }
        documents.markRemoved(Scope.SUPPLIER, documentId);
        history.event(SubjectType.SUPPLIER_IDENTITY, me.id(), supplier.review().round(), "DOCUMENT_REMOVED", me.id(),
                "SUPPLIER", document.label());
        return views.supplier(me.id());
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

    private void requireComplete(UserView me, SupplierRow supplier) {
        FieldErrors errors = new FieldErrors();
        if (requireVerifiedEmail && !me.emailVerified()) {
            errors.add("email", "Verify your email address first");
        }
        VerificationRules.supplierComplete(supplier, documents.active(Scope.SUPPLIER, supplier.userId()), errors);
        errors.throwIfAny("The profile is not complete");
    }

    /** The caller's supplier row, created on first use. One account holds one role (SRD01-D02). */
    private SupplierRow lockOwn(String userId) {
        if (buyers.exists(userId)) {
            throw VerificationWorkflow.conflict("This account already has a buyer profile; one account holds one role");
        }
        suppliers.insertIfMissing(userId);
        return suppliers.findForUpdate(userId).orElseThrow();
    }

    private DocumentRow ownDocument(String userId, UUID documentId) {
        return documents.find(Scope.SUPPLIER, documentId)
                .filter(d -> userId.equals(d.owner()) && d.removedAt() == null)
                .orElseThrow(() -> VerificationWorkflow.notFound("Document not found"));
    }
}
