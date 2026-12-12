package com.agrisupply.platform.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.domain.VerificationTypes;
import com.agrisupply.platform.domain.VerificationTypes.AreaDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.dto.UserDtos.UserView;
import com.agrisupply.platform.dto.VerificationDtos.AreaRequest;
import com.agrisupply.platform.dto.VerificationDtos.AreaView;
import com.agrisupply.platform.dto.VerificationDtos.CropRequest;
import com.agrisupply.platform.dto.VerificationDtos.CropView;
import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.ProductionAreaRepository;
import com.agrisupply.platform.repository.ProductionAreaRepository.AreaRow;
import com.agrisupply.platform.repository.ReviewSql.Review;
import com.agrisupply.platform.repository.SupplierRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository;
import com.agrisupply.platform.repository.VerificationDocumentRepository.DocumentRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository.Scope;
import com.agrisupply.platform.repository.VerificationHistoryRepository;

/**
 * A supplier's production areas (SRD01-F03, F06). Each area is its own request with its own status. Areas are
 * drafted next to the identity and sent with it in one submission (SupplierSubmissionService); an area is
 * verified only after the identity is.
 */
@Service
public class ProductionAreaService {

    private final UserService users;
    private final SupplierRepository suppliers;
    private final ProductionAreaRepository areas;
    private final VerificationDocumentRepository documents;
    private final VerificationHistoryRepository history;
    private final DocumentStorage storage;
    private final PlatformRuleService rules;
    private final VerificationViews views;

    public ProductionAreaService(UserService users, SupplierRepository suppliers, ProductionAreaRepository areas,
                                 VerificationDocumentRepository documents, VerificationHistoryRepository history,
                                 DocumentStorage storage, PlatformRuleService rules, VerificationViews views) {
        this.users = users;
        this.suppliers = suppliers;
        this.areas = areas;
        this.documents = documents;
        this.history = history;
        this.storage = storage;
        this.rules = rules;
        this.views = views;
    }

    @Transactional
    public List<AreaView> list(Jwt jwt) {
        String me = users.sync(jwt).id();
        return areas.bySupplier(me).stream().map(views::area).toList();
    }

    @Transactional
    public AreaView get(Jwt jwt, UUID id) {
        return views.area(own(users.sync(jwt).id(), id, false));
    }

    /** A new area starts as a draft (NOT_SUBMITTED) with its area code. */
    @Transactional
    public AreaView create(Jwt jwt, AreaRequest input) {
        UserView me = users.sync(jwt);
        requireIdentityStarted(me.id());
        AreaRequest request = checked(input);
        UUID id = areas.insert(me.id());
        areas.updateDetails(id, request);
        areas.replaceCrops(id, request.crops());
        history.event(SubjectType.PRODUCTION_AREA, id.toString(), 0, "CREATED", me.id(), "SUPPLIER", null);
        return views.area(id);
    }

    /** Saves the area. On a VERIFIED area a change to a critical field sends it back to the queue (SRD01-FR-37). */
    @Transactional
    public AreaView update(Jwt jwt, UUID id, AreaRequest input) {
        UserView me = users.sync(jwt);
        AreaRow before = own(me.id(), id, true);
        Status status = VerificationWorkflow.status(before.review());
        if (!status.ownerCanEdit()) {
            throw VerificationWorkflow.conflict("The area is waiting for or under verification and cannot be changed now");
        }
        AreaRequest request = checked(input);
        List<CropView> cropsBefore = areas.crops(id);
        areas.updateDetails(id, request);
        areas.replaceCrops(id, request.crops());

        if (status == Status.VERIFIED) {
            AreaRow after = areas.find(id).orElseThrow();
            List<String> changed = VerificationRules.areaCriticalChanges(before, cropsBefore, after, areas.crops(id));
            if (changed.isEmpty()) {
                history.event(SubjectType.PRODUCTION_AREA, id.toString(), before.review().round(), "EDITED", me.id(),
                        "SUPPLIER", "Name or crop schedule changed");
            } else {
                requireVerifiedIdentity(me.id());
                requireComplete(after);
                Review next = VerificationWorkflow.submitted(before.review(), Instant.now(), null);
                startRound(id, next);
                history.event(SubjectType.PRODUCTION_AREA, id.toString(), next.round(), "REVERIFICATION_ON_EDIT", me.id(),
                        "SUPPLIER", "Changed: " + String.join(", ", changed));
            }
        }
        return views.area(id);
    }

    @Transactional
    public AreaView submit(Jwt jwt, UUID id) {
        UserView me = users.sync(jwt);
        requireIdentitySubmitted(me.id());
        AreaRow area = own(me.id(), id, true);
        Review review = area.review();
        Status status = VerificationWorkflow.status(review);
        if (status != Status.NOT_SUBMITTED && status != Status.NEEDS_ADDITIONAL_INFORMATION && status != Status.REJECTED) {
            throw VerificationWorkflow.conflict("The area is already submitted or verified");
        }
        if (status == Status.REJECTED) {
            Instant at = VerificationWorkflow.resubmitAvailableAt(review, history.lastRejection(null, id),
                    rules.value(PlatformRule.VERIFICATION_RESUBMIT_WAIT_HOURS));
            if (at != null) {
                throw VerificationWorkflow.conflict("The area can be submitted again from " + at);
            }
        }
        requireComplete(area);
        Review next = VerificationWorkflow.submitted(review, Instant.now(), null);
        if (VerificationWorkflow.startsNewRound(review)) {
            startRound(id, next);
        } else {
            areas.saveReview(id, next);
        }
        history.event(SubjectType.PRODUCTION_AREA, id.toString(), next.round(),
                status == Status.NEEDS_ADDITIONAL_INFORMATION ? "RESUBMITTED" : "SUBMITTED", me.id(), "SUPPLIER", null);
        return views.area(id);
    }

    @Transactional
    public AreaView upload(Jwt jwt, UUID id, String documentType, MultipartFile file) {
        UserView me = users.sync(jwt);
        if (VerificationTypes.parse(AreaDocumentType.class, documentType) == null) {
            throw new FieldErrors().add("documentType", "Unknown document type: " + documentType).asException();
        }
        AreaRow area = own(me.id(), id, true);
        if (!VerificationWorkflow.status(area.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the area waits for or is under verification");
        }
        DocumentStorage.StoredFile stored = storage.store(file);
        documents.insert(Scope.AREA, id, documentType, stored.fileName(), stored.key(), stored.contentType(),
                stored.sizeBytes(), null);
        history.event(SubjectType.PRODUCTION_AREA, id.toString(), area.review().round(), "DOCUMENT_ADDED", me.id(),
                "SUPPLIER", documentType + ": " + stored.fileName());
        return views.area(id);
    }

    /** Types in a document instead of uploading it; a newer declaration of the same type replaces the older one. */
    @Transactional
    public AreaView declare(Jwt jwt, UUID id, String documentType, java.util.Map<String, String> fields) {
        UserView me = users.sync(jwt);
        java.util.Map<String, String> details = DocumentFields.validate(Scope.AREA, documentType, fields);
        AreaRow area = own(me.id(), id, true);
        if (!VerificationWorkflow.status(area.review()).ownerCanEdit()) {
            throw VerificationWorkflow.conflict("Documents cannot change while the area waits for or is under verification");
        }
        if (!"OTHER".equals(documentType)) {
            documents.active(Scope.AREA, id).stream().filter(d -> documentType.equals(d.documentType()))
                    .forEach(d -> documents.markRemoved(Scope.AREA, d.id()));
        }
        documents.insertDeclared(Scope.AREA, id, documentType, details);
        history.event(SubjectType.PRODUCTION_AREA, id.toString(), area.review().round(), "DOCUMENT_ADDED", me.id(),
                "SUPPLIER", documentType);
        return views.area(id);
    }

    @Transactional
    public AreaView removeDocument(Jwt jwt, UUID id, UUID documentId) {
        UserView me = users.sync(jwt);
        AreaRow area = own(me.id(), id, true);
        DocumentRow document = ownDocument(id, documentId);
        Status status = VerificationWorkflow.status(area.review());
        if (!status.ownerCanEdit() || status == Status.VERIFIED) {
            throw VerificationWorkflow.conflict("Documents of a submitted or verified area cannot be removed");
        }
        documents.markRemoved(Scope.AREA, documentId);
        history.event(SubjectType.PRODUCTION_AREA, id.toString(), area.review().round(), "DOCUMENT_REMOVED", me.id(),
                "SUPPLIER", document.label());
        return views.area(id);
    }

    @Transactional
    public DocumentStorage.Download download(Jwt jwt, UUID id, UUID documentId) {
        own(users.sync(jwt).id(), id, false);
        DocumentRow document = ownDocument(id, documentId);
        if (!document.hasFile()) {
            throw VerificationWorkflow.notFound("This document has no file");
        }
        return new DocumentStorage.Download(storage.load(document.fileUrl()), document.fileName(), document.contentType());
    }

    /** Cleans the input, checks formats and that each variety is in the catalog. */
    private AreaRequest checked(AreaRequest input) {
        AreaRequest request = VerificationRules.clean(input);
        FieldErrors errors = new FieldErrors();
        VerificationRules.areaFormat(request, errors);
        List<Long> varietyIds = request.crops().stream().filter(Objects::nonNull).map(CropRequest::varietyId)
                .filter(Objects::nonNull).distinct().toList();
        Set<Long> known = new HashSet<>(areas.activeVarieties(varietyIds));
        for (int i = 0; i < request.crops().size(); i++) {
            CropRequest crop = request.crops().get(i);
            if (crop != null && crop.varietyId() != null && !known.contains(crop.varietyId())) {
                errors.add("crops[" + i + "].varietyId", "Unknown variety");
            }
        }
        errors.throwIfAny("Some fields are not valid");
        return request;
    }

    private void requireComplete(AreaRow area) {
        FieldErrors errors = new FieldErrors();
        VerificationRules.areaComplete(area, areas.crops(area.id()), documents.active(Scope.AREA, area.id()), errors);
        errors.throwIfAny("The production area is not complete");
    }

    /** A new review round: the coordinator's confirmations and the field inspection start over. */
    private void startRound(UUID id, Review next) {
        areas.saveReview(id, next);
        areas.setConfirmations(id, false, false);
        areas.clearInspection(id);
    }

    /** Areas are drafted once the supplier has chosen a type: the profile exists. */
    private void requireIdentityStarted(String userId) {
        boolean started = suppliers.find(userId).map(s -> s.supplierType() != null).orElse(false);
        if (!started) {
            throw VerificationWorkflow.conflict("Fill in your identity before declaring a production area");
        }
    }

    /** An area goes to the queue with or after its supplier's identity. */
    private void requireIdentitySubmitted(String userId) {
        Status status = suppliers.find(userId).map(s -> VerificationWorkflow.status(s.review())).orElse(Status.NOT_SUBMITTED);
        if (status != Status.PENDING_VERIFICATION && status != Status.UNDER_REVIEW && status != Status.VERIFIED) {
            throw VerificationWorkflow.conflict("Submit your identity together with the production area");
        }
    }

    /** True when the area can be sent to the queue now: a draft, sent back, or rejected after the wait. */
    public boolean submittable(AreaRow area) {
        Status status = VerificationWorkflow.status(area.review());
        return status == Status.NOT_SUBMITTED || status == Status.NEEDS_ADDITIONAL_INFORMATION
                || status == Status.REJECTED && VerificationWorkflow.resubmitAvailableAt(area.review(),
                        history.lastRejection(null, area.id()), rules.value(PlatformRule.VERIFICATION_RESUBMIT_WAIT_HOURS)) == null;
    }

    private void requireVerifiedIdentity(String userId) {
        boolean verified = suppliers.find(userId)
                .map(s -> VerificationWorkflow.status(s.review()) == Status.VERIFIED).orElse(false);
        if (!verified) {
            throw VerificationWorkflow.conflict("Production areas can be declared once your identity is verified");
        }
    }

    private AreaRow own(String userId, UUID id, boolean lock) {
        return (lock ? areas.findForUpdate(id) : areas.find(id))
                .filter(a -> a.supplierId().equals(userId))
                .orElseThrow(() -> VerificationWorkflow.notFound("Production area not found"));
    }

    private DocumentRow ownDocument(UUID areaId, UUID documentId) {
        return documents.find(Scope.AREA, documentId)
                .filter(d -> areaId.toString().equals(d.owner()) && d.removedAt() == null)
                .orElseThrow(() -> VerificationWorkflow.notFound("Document not found"));
    }
}
