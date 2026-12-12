package com.agrisupply.platform.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request and response bodies of entity verification (SRD-01). Value sets are in VerificationTypes. */
public final class VerificationDtos {

    private VerificationDtos() {
    }

    // ── Shared ─────────────────────────────────────────────────────────────

    /**
     * Where a request stands. resubmitAvailableAt is set while a REJECTED profile must wait before a new round;
     * note is the latest request for more information or rejection reason.
     */
    public record ReviewView(String status, int reviewRound, Instant submittedAt, String assignedCoordinatorId,
                             String assignedCoordinatorName, Instant assignedAt, Instant verifiedAt, String note,
                             Instant resubmitAvailableAt) {
    }

    public record DocumentView(UUID id, String documentType, String fileName, String contentType, long sizeBytes,
                               String description, Instant uploadedAt, String status, String reviewNote, Instant reviewedAt,
                               Map<String, String> details) {
    }

    /** A document typed in by its owner: the fields DocumentFields lists for its type. */
    public record DeclaredDocumentRequest(String documentType, Map<String, String> fields) {
    }

    /** One coordinator decision. stage is IDENTITY, AREA, BUSINESS or REPRESENTATIVE; result is the decision or stage result. */
    public record DecisionView(UUID id, int reviewRound, String stage, String result, String note,
                               List<String> requestedDocumentTypes, String coordinatorId, String coordinatorName,
                               Instant decidedAt, boolean fieldInspected, String inspectionResult, boolean pucChecked,
                               boolean locationConfirmed, List<UUID> documentIds) {
    }

    public record EventView(String eventType, int reviewRound, String actorRole, String actorName, String detail, Instant at) {
    }

    // ── Supplier identity ──────────────────────────────────────────────────

    /** Saved as a draft; required fields are checked on submit. */
    public record SupplierProfileRequest(String supplierType, String legalName, String address, String contactName,
                                         String contactPhone, String contactEmail, String representative, String taxCode,
                                         String businessRegNo, String identityDocNo) {
    }

    public record SupplierProfileView(String userId, boolean created, String supplierType, String legalName, String address,
                                      String contactName, String contactPhone, String contactEmail, String representative,
                                      String taxCode, String businessRegNo, String identityDocNo, ReviewView review,
                                      List<String> requiredDocumentTypes, List<DocumentView> documents,
                                      List<DecisionView> decisions, List<EventView> history) {
    }

    /** What one supplier submission sent: the identity and the production areas, as they now stand. */
    public record SupplierSubmission(SupplierProfileView profile, List<AreaView> areas) {
    }

    // ── Production areas ───────────────────────────────────────────────────

    public record CropRequest(Long varietyId, BigDecimal cultivationAreaHa, String cultivationMethod, String season,
                              LocalDate plantingDate, LocalDate harvestDate, BigDecimal expectedYieldKg) {
    }

    /**
     * locationSource SUGGESTION needs the coordinates of the picked suggestion (placeRef, latitude, longitude);
     * MANUAL takes the typed address only, and a coordinator confirms the location.
     */
    public record AreaRequest(String areaName, String province, String ward, String detailAddress, String locationSource,
                              String placeRef, BigDecimal latitude, BigDecimal longitude, BigDecimal totalAreaHa,
                              String ownershipType, String puc, List<CropRequest> crops) {
    }

    public record CropView(int cropNo, long varietyId, String productName, String productNameVi, String varietyName,
                           BigDecimal cultivationAreaHa, String cultivationMethod, String season, LocalDate plantingDate,
                           LocalDate harvestDate, BigDecimal expectedYieldKg) {
    }

    public record InspectionView(boolean requested, Instant requestedAt, String result, Instant recordedAt) {
    }

    public record AreaView(UUID id, String areaCode, String supplierId, String areaName, String province, String ward,
                           String detailAddress, String locationSource, String placeRef, BigDecimal latitude,
                           BigDecimal longitude, BigDecimal totalAreaHa, String ownershipType, String puc,
                           boolean pucVerified, boolean locationConfirmed, InspectionView inspection, ReviewView review,
                           List<CropView> crops, List<String> requiredDocumentTypes, List<DocumentView> documents,
                           List<DecisionView> decisions, List<EventView> history) {
    }

    // ── Buyer ──────────────────────────────────────────────────────────────

    public record BuyerProfileRequest(String businessName, String businessType, String businessRegNo, String taxCode,
                                      String industry, String businessDescription, String website, String businessEmail,
                                      String businessPhone, String country, String province, String ward,
                                      String streetAddress, String addressPlaceRef, String repName, String repPosition,
                                      String repEmail, String repPhone, String repType, String expectedPurchaseVolume,
                                      String procurementFrequency, List<Long> procurementProductIds,
                                      List<String> preferredProvinces) {
    }

    /** currentStage is the check a coordinator works on while UNDER_REVIEW: BUSINESS, then REPRESENTATIVE. */
    public record BuyerProfileView(String userId, boolean created, String businessName, String businessType,
                                   String businessRegNo, String taxCode, String industry, String businessDescription,
                                   String website, String businessEmail, String businessPhone, String country,
                                   String province, String ward, String streetAddress, String addressPlaceRef,
                                   String repName, String repPosition, String repEmail, String repPhone, String repType,
                                   LocalDate authorizationExpiryDate, String expectedPurchaseVolume,
                                   String procurementFrequency, List<Long> procurementProductIds,
                                   List<String> preferredProvinces, ReviewView review, String currentStage,
                                   List<String> requiredDocumentTypes, List<DocumentView> documents,
                                   List<DecisionView> decisions, List<EventView> history) {
    }

    // ── Coordinator ────────────────────────────────────────────────────────

    /** subjectType is SUPPLIER_IDENTITY, PRODUCTION_AREA or BUYER; kind is the supplier type, area code or business type. */
    public record QueueItem(String subjectType, String subjectId, String title, String kind, String ownerId,
                            String ownerName, String status, int reviewRound, Instant submittedAt,
                            String assignedCoordinatorId, String assignedCoordinatorName, long waitingHours,
                            boolean overdue, String currentStage) {
    }

    public record AccountView(String id, String username, String name, String email, String phone, boolean emailVerified) {
    }

    /**
     * Everything a coordinator needs on one screen (SRD01-FR-29). autoCheckProblems repeats the automatic checks on
     * the data as it is now; empty means they pass.
     */
    public record SubjectDetail(String subjectType, String subjectId, AccountView owner, SupplierProfileView supplier,
                                AreaView area, BuyerProfileView buyer, Map<String, String> autoCheckProblems) {
    }

    /** For a supplier identity or a production area. note is required unless the decision is VERIFIED. */
    public record DecisionRequest(String decision, String note, List<String> requestedDocumentTypes,
                                  Boolean pucConfirmed, Boolean locationConfirmed) {
    }

    public record BuyerStageRequest(String stage, String result, String note, List<String> requestedDocumentTypes,
                                    LocalDate authorizationExpiryDate) {
    }

    public record DocumentReviewRequest(String status, String note) {
    }

    public record InspectionResultRequest(String result) {
    }

    public record ReasonRequest(String reason) {
    }

    // ── Gating (SRD01-F07) ─────────────────────────────────────────────────

    /** code is stable for the frontend; step names the screen that completes it. */
    public record Blocker(String code, String message, String step) {
    }

    public record SupplierProgress(String identityStatus, int areasDeclared, int areasVerified) {
    }

    public record BuyerProgress(String status, String currentStage) {
    }

    /** canSell: supplier may offer supply; canCommit: buyer may create commitments (SRD01-FR-41, FR-43). */
    public record VerificationSummary(String role, boolean emailVerified, boolean emailVerificationRequired,
                                      SupplierProgress supplier, BuyerProgress buyer, boolean canSell, boolean canCommit,
                                      List<Blocker> blockers) {
    }

    // ── Address suggestions (SRD01-D09) ────────────────────────────────────

    /** available is false when the map service is not configured or did not answer: enter the address by hand. */
    public record AddressSuggestions(boolean available, List<AddressSuggestion> suggestions) {
    }

    public record AddressSuggestion(String placeRef, String description, String mainText, String secondaryText) {
    }

    public record PlaceDetail(String placeRef, String formattedAddress, String province, String ward,
                              BigDecimal latitude, BigDecimal longitude) {
    }
}
