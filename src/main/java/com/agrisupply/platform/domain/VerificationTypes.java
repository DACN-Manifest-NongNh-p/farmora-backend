package com.agrisupply.platform.domain;

import java.util.Arrays;
import java.util.Locale;

/**
 * Value sets of entity verification (M03, M04), as in the CHECK constraints of V2__entity_verification.sql.
 * The API carries them as their names.
 */
public final class VerificationTypes {

    private VerificationTypes() {
    }

    /** One status set for the supplier identity, each production area and the buyer profile (SRD01-D03). */
    public enum Status {
        NOT_SUBMITTED, PENDING_VERIFICATION, UNDER_REVIEW, NEEDS_ADDITIONAL_INFORMATION, VERIFIED, REJECTED;

        /** The owner cannot change the profile while it waits for or is with a coordinator (SRD01 §5.3). */
        public boolean ownerCanEdit() {
            return this != PENDING_VERIFICATION && this != UNDER_REVIEW;
        }
    }

    /** What a verification request is about; also the subject_type of the history. */
    public enum SubjectType {
        SUPPLIER_IDENTITY("suppliers"), PRODUCTION_AREA("areas"), BUYER("buyers");

        private final String path;

        SubjectType(String path) {
            this.path = path;
        }

        public String path() {
            return path;
        }

        /** "suppliers", "areas", "buyers" (coordinator URLs) or the enum name; null if neither. */
        public static SubjectType fromPath(String value) {
            if (value == null) {
                return null;
            }
            return Arrays.stream(values())
                    .filter(type -> type.path.equals(value) || type.name().equals(value.toUpperCase(Locale.ROOT)))
                    .findFirst().orElse(null);
        }
    }

    public enum SupplierType { INDIVIDUAL_FARMER, HOUSEHOLD_BUSINESS, COOPERATIVE, ENTERPRISE }

    public enum OwnershipType { OWNED, LEASED, CONTRACT_FARMING, COOPERATIVE_MANAGED, OTHER }

    public enum CultivationMethod { CONVENTIONAL, VIETGAP, GLOBALGAP, ORGANIC }

    public enum Season { DONG_XUAN, HE_THU, THU_DONG, MUA_KHO, MUA_MUA, QUANH_NAM }

    /** SUGGESTION: picked from the address suggestions, with coordinates. MANUAL: typed by hand (SRD01-D09). */
    public enum LocationSource { SUGGESTION, MANUAL }

    public enum SupplierDocumentType {
        IDENTITY_CARD, HOUSEHOLD_BUSINESS_CERT, COOPERATIVE_CERT, BUSINESS_REGISTRATION_CERT, TAX_DOCUMENT, OTHER
    }

    public enum AreaDocumentType {
        LAND_USE_PROOF, FIELD_PHOTO, CULTIVATION_PROOF, PRODUCTION_STANDARD_CERT, PUC_CERTIFICATE, FIELD_INSPECTION_REPORT, OTHER
    }

    public enum BuyerDocumentType {
        BUSINESS_REGISTRATION, TAX_DOCUMENT, REPRESENTATIVE_DOCUMENT, AUTHORIZATION_DOCUMENT, OTHER
    }

    public enum BusinessType {
        PROCESSING_COMPANY, DISTRIBUTOR, WHOLESALER, RETAILER, FOOD_SERVICE, EXPORTER, COOPERATIVE, HOUSEHOLD_BUSINESS, OTHER
    }

    public enum RepresentativeType { LEGAL_REPRESENTATIVE, AUTHORIZED_REPRESENTATIVE }

    public enum ProcurementFrequency { DAILY, WEEKLY, MONTHLY, SEASONAL, AD_HOC }

    public enum DocumentStatus { PENDING, ACCEPTED, NEEDS_REPLACEMENT, REJECTED }

    /** Coordinator decision on a supplier identity or a production area. */
    public enum Decision { VERIFIED, NEEDS_ADDITIONAL_INFORMATION, REJECTED }

    /** The two checks of a buyer profile, in this order (SRD01-FR-31). */
    public enum ReviewStage { BUSINESS, REPRESENTATIVE }

    public enum StageResult { PASSED, NEEDS_ADDITIONAL_INFORMATION, REJECTED }

    /** The constant named by value, or null when value is null or names none. */
    public static <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null) {
            return null;
        }
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equals(value)) {
                return constant;
            }
        }
        return null;
    }
}
