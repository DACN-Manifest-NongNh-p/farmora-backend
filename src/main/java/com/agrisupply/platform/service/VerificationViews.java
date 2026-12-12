package com.agrisupply.platform.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.agrisupply.platform.domain.PlatformRule;
import com.agrisupply.platform.domain.VerificationTypes.Status;
import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.dto.VerificationDtos.AreaView;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileView;
import com.agrisupply.platform.dto.VerificationDtos.DocumentView;
import com.agrisupply.platform.dto.VerificationDtos.InspectionView;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileView;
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

/** Builds the full views of a supplier identity, a production area and a buyer profile (owner and coordinator). */
@Component
class VerificationViews {

    private final SupplierRepository suppliers;
    private final ProductionAreaRepository areas;
    private final BuyerRepository buyers;
    private final VerificationDocumentRepository documents;
    private final VerificationHistoryRepository history;
    private final PlatformRuleService rules;

    VerificationViews(SupplierRepository suppliers, ProductionAreaRepository areas, BuyerRepository buyers,
                      VerificationDocumentRepository documents, VerificationHistoryRepository history,
                      PlatformRuleService rules) {
        this.suppliers = suppliers;
        this.areas = areas;
        this.buyers = buyers;
        this.documents = documents;
        this.history = history;
        this.rules = rules;
    }

    SupplierProfileView supplier(String userId) {
        SupplierRow s = suppliers.find(userId).orElse(null);
        if (s == null) {
            return new SupplierProfileView(userId, false, null, null, null, null, null, null, null, null, null, null,
                    VerificationWorkflow.view(VerificationWorkflow.empty(), null), List.of(), List.of(), List.of(), List.of());
        }
        Review review = s.review();
        return new SupplierProfileView(userId, true, s.supplierType(), s.legalName(), s.address(), s.contactName(),
                s.contactPhone(), s.contactEmail(), s.representative(), s.taxCode(), s.businessRegNo(), s.identityDocNo(),
                VerificationWorkflow.view(review, VerificationWorkflow.resubmitAvailableAt(review,
                        history.lastRejection(userId, null), waitHours())),
                VerificationRules.supplierDocuments(s), documents(Scope.SUPPLIER, userId),
                history.decisions(userId, null), history.events(SubjectType.SUPPLIER_IDENTITY, userId));
    }

    AreaView area(UUID id) {
        return area(areas.find(id).orElseThrow(() -> VerificationWorkflow.notFound("Production area not found")));
    }

    AreaView area(AreaRow a) {
        Review review = a.review();
        return new AreaView(a.id(), a.areaCode(), a.supplierId(), a.areaName(), a.province(), a.ward(), a.detailAddress(),
                a.locationSource(), a.placeRef(), a.latitude(), a.longitude(), a.totalAreaHa(), a.ownershipType(), a.puc(),
                a.pucVerified(), a.locationConfirmed(),
                new InspectionView(a.inspectionRequested(), a.inspectionRequestedAt(), a.inspectionResult(), a.inspectionRecordedAt()),
                VerificationWorkflow.view(review, VerificationWorkflow.resubmitAvailableAt(review,
                        history.lastRejection(null, a.id()), waitHours())),
                areas.crops(a.id()), VerificationRules.areaDocuments(a, areas.crops(a.id())), documents(Scope.AREA, a.id()),
                history.decisions(null, a.id()), history.events(SubjectType.PRODUCTION_AREA, a.id().toString()));
    }

    BuyerProfileView buyer(String userId) {
        BuyerRow b = buyers.find(userId).orElse(null);
        if (b == null) {
            return new BuyerProfileView(userId, false, null, null, null, null, null, null, null, null, null, "VN", null,
                    null, null, null, null, null, null, null, null, null, null, null, List.of(), List.of(),
                    VerificationWorkflow.view(VerificationWorkflow.empty(), null), null, List.of(), List.of(), List.of(),
                    List.of());
        }
        Review review = b.review();
        return new BuyerProfileView(userId, true, b.businessName(), b.businessType(), b.businessRegNo(), b.taxCode(),
                b.industry(), b.businessDescription(), b.website(), b.businessEmail(), b.businessPhone(), b.country(),
                b.province(), b.ward(), b.streetAddress(), b.addressPlaceRef(), b.repName(), b.repPosition(), b.repEmail(),
                b.repPhone(), b.repType(), b.authorizationExpiryDate(), b.expectedPurchaseVolume(),
                b.procurementFrequency(), buyers.procurementProducts(userId), buyers.preferredProvinces(userId),
                VerificationWorkflow.view(review, VerificationWorkflow.resubmitAvailableAt(review,
                        history.lastBuyerRejection(userId), waitHours())),
                currentStage(b), VerificationRules.buyerDocuments(b), documents(Scope.BUYER, userId),
                history.buyerChecks(userId), history.events(SubjectType.BUYER, userId));
    }

    /** BUSINESS until the business check of the round has passed, then REPRESENTATIVE; null outside review. */
    String currentStage(BuyerRow b) {
        if (VerificationWorkflow.status(b.review()) != Status.UNDER_REVIEW) {
            return null;
        }
        return history.businessCheckPassed(b.userId(), b.review().round()) ? "REPRESENTATIVE" : "BUSINESS";
    }

    List<DocumentView> documents(Scope scope, Object owner) {
        return documents.active(scope, owner).stream().map(VerificationViews::document).toList();
    }

    static DocumentView document(DocumentRow d) {
        return new DocumentView(d.id(), d.documentType(), d.fileName(), d.contentType(), d.sizeBytes(), d.description(),
                d.uploadedAt(), d.status(), d.reviewNote(), d.reviewedAt(), d.details());
    }

    private java.math.BigDecimal waitHours() {
        return rules.value(PlatformRule.VERIFICATION_RESUBMIT_WAIT_HOURS);
    }
}
