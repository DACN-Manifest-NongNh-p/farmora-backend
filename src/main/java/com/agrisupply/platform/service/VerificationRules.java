package com.agrisupply.platform.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.agrisupply.platform.domain.VerificationTypes;
import com.agrisupply.platform.domain.VerificationTypes.AreaDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.BusinessType;
import com.agrisupply.platform.domain.VerificationTypes.BuyerDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.CultivationMethod;
import com.agrisupply.platform.domain.VerificationTypes.DocumentStatus;
import com.agrisupply.platform.domain.VerificationTypes.LocationSource;
import com.agrisupply.platform.domain.VerificationTypes.OwnershipType;
import com.agrisupply.platform.domain.VerificationTypes.ProcurementFrequency;
import com.agrisupply.platform.domain.VerificationTypes.RepresentativeType;
import com.agrisupply.platform.domain.VerificationTypes.Season;
import com.agrisupply.platform.domain.VerificationTypes.SupplierDocumentType;
import com.agrisupply.platform.domain.VerificationTypes.SupplierType;
import com.agrisupply.platform.dto.VerificationDtos.AreaRequest;
import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileRequest;
import com.agrisupply.platform.dto.VerificationDtos.CropRequest;
import com.agrisupply.platform.dto.VerificationDtos.CropView;
import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileRequest;
import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.BuyerRepository.BuyerRow;
import com.agrisupply.platform.repository.ProductionAreaRepository.AreaRow;
import com.agrisupply.platform.repository.SupplierRepository.SupplierRow;
import com.agrisupply.platform.repository.VerificationDocumentRepository.DocumentRow;

/**
 * The automatic checks of SRD-01: data level only (SRD01-D01), no duplicate detection (SRD01-D08).
 * Format checks run whenever a draft is saved; completeness checks run on submit.
 */
final class VerificationRules {

    static final Pattern PHONE = Pattern.compile("^(0|\\+84)[0-9]{9,10}$");
    static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    /** CCCD: 12 digits. */
    static final Pattern CITIZEN_ID = Pattern.compile("^[0-9]{12}$");
    static final Pattern IDENTITY_DOC = Pattern.compile("^[A-Za-z0-9]{6,20}$");
    /** Supplier tax code: 10 digits, or 10-3 for a branch. */
    static final Pattern SUPPLIER_TAX = Pattern.compile("^[0-9]{10}(-[0-9]{3})?$");
    /** Buyer tax code: 10 or 13 digits (B0B-VAL04). */
    static final Pattern BUYER_TAX = Pattern.compile("^[0-9]{10}([0-9]{3})?$");
    static final Pattern REGISTRATION_NO = Pattern.compile("^[A-Za-z0-9./-]{3,30}$");
    static final Pattern WEBSITE = Pattern.compile("^(https?://)?[^\\s/]+\\.[^\\s]+$");
    static final Pattern COUNTRY = Pattern.compile("^[A-Z]{2}$");

    private VerificationRules() {
    }

    // ── Input clean-up: trimmed, empty text stored as null ─────────────────

    static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * A cooperative's or enterprise's code is also its tax code (Luật Doanh nghiệp 2020, Luật HTX 2023):
     * the form asks once and the registration number takes the tax code.
     */
    static SupplierProfileRequest clean(SupplierProfileRequest r) {
        String type = clean(r.supplierType());
        String taxCode = clean(r.taxCode());
        boolean oneCode = "COOPERATIVE".equals(type) || "ENTERPRISE".equals(type);
        return new SupplierProfileRequest(type, clean(r.legalName()), clean(r.address()),
                clean(r.contactName()), clean(r.contactPhone()), clean(r.contactEmail()), clean(r.representative()),
                taxCode, oneCode ? taxCode : clean(r.businessRegNo()), clean(r.identityDocNo()));
    }

    static AreaRequest clean(AreaRequest r) {
        return new AreaRequest(clean(r.areaName()), clean(r.province()), clean(r.ward()), clean(r.detailAddress()),
                clean(r.locationSource()), clean(r.placeRef()), r.latitude(), r.longitude(), r.totalAreaHa(),
                clean(r.ownershipType()), clean(r.puc()), r.crops() == null ? List.of() : r.crops());
    }

    static BuyerProfileRequest clean(BuyerProfileRequest r) {
        String country = clean(r.country());
        return new BuyerProfileRequest(clean(r.businessName()), clean(r.businessType()), clean(r.businessRegNo()),
                clean(r.taxCode()), clean(r.industry()), clean(r.businessDescription()), clean(r.website()),
                clean(r.businessEmail()), clean(r.businessPhone()), country == null ? "VN" : country, clean(r.province()),
                clean(r.ward()), clean(r.streetAddress()), clean(r.addressPlaceRef()), clean(r.repName()),
                clean(r.repPosition()), clean(r.repEmail()), clean(r.repPhone()), clean(r.repType()),
                clean(r.expectedPurchaseVolume()), clean(r.procurementFrequency()),
                r.procurementProductIds() == null ? List.of() : r.procurementProductIds(),
                r.preferredProvinces() == null ? List.of() : r.preferredProvinces());
    }

    // ── Supplier identity ──────────────────────────────────────────────────

    static void supplierFormat(SupplierProfileRequest r, FieldErrors errors) {
        errors.oneOf("supplierType", r.supplierType(), SupplierType.class);
        errors.maxLength("legalName", r.legalName(), 255);
        errors.maxLength("address", r.address(), 500);
        errors.maxLength("contactName", r.contactName(), 150);
        errors.matches("contactPhone", r.contactPhone(), PHONE, "Phone number: 0 or +84 followed by 9-10 digits");
        errors.maxLength("contactEmail", r.contactEmail(), 254);
        errors.matches("contactEmail", r.contactEmail(), EMAIL, "Not a valid email address");
        errors.maxLength("representative", r.representative(), 150);
        errors.matches("taxCode", r.taxCode(), SUPPLIER_TAX, "Tax code: 10 digits, or 10 digits-3 digits");
        errors.matches("businessRegNo", r.businessRegNo(), REGISTRATION_NO, "Registration number: 3-30 letters or digits");
        // The farmer's own citizen ID, or the citizen ID of the owner or legal representative.
        errors.matches("identityDocNo", r.identityDocNo(), CITIZEN_ID, "Citizen ID number: 12 digits");
    }

    /** Required information and documents by supplier type (SRD01 §5.2). */
    static void supplierComplete(SupplierRow s, List<DocumentRow> documents, FieldErrors errors) {
        errors.required("supplierType", s.supplierType());
        SupplierType type = VerificationTypes.parse(SupplierType.class, s.supplierType());
        if (type == null) {
            return;
        }
        errors.required("legalName", s.legalName());
        errors.required("identityDocNo", s.identityDocNo());
        errors.required("address", s.address());
        errors.required("contactPhone", s.contactPhone());
        switch (type) {
            case INDIVIDUAL_FARMER -> {
            }
            case HOUSEHOLD_BUSINESS -> {
                errors.required("businessRegNo", s.businessRegNo());
                errors.required("representative", s.representative());
            }
            case COOPERATIVE, ENTERPRISE -> {
                errors.required("taxCode", s.taxCode());
                errors.required("representative", s.representative());
            }
        }
        requireDocuments(supplierDocuments(s), documents, errors);
    }

    static List<String> supplierDocuments(SupplierRow s) {
        SupplierType type = s == null ? null : VerificationTypes.parse(SupplierType.class, s.supplierType());
        if (type == null) {
            return List.of();
        }
        // The registration certificate of the business, and the citizen ID of the person who answers for it.
        String id = SupplierDocumentType.IDENTITY_CARD.name();
        return switch (type) {
            case INDIVIDUAL_FARMER -> List.of(id);
            case HOUSEHOLD_BUSINESS -> List.of(SupplierDocumentType.HOUSEHOLD_BUSINESS_CERT.name(), id);
            case COOPERATIVE -> List.of(SupplierDocumentType.COOPERATIVE_CERT.name(), id);
            case ENTERPRISE -> List.of(SupplierDocumentType.BUSINESS_REGISTRATION_CERT.name(), id);
        };
    }

    /** Type, name, identity number, tax code, registration number, representative (SRD01 §5.4). */
    static List<String> supplierCriticalChanges(SupplierRow before, SupplierRow after) {
        List<String> changed = new ArrayList<>();
        diff(changed, "supplierType", before.supplierType(), after.supplierType());
        diff(changed, "legalName", before.legalName(), after.legalName());
        diff(changed, "identityDocNo", before.identityDocNo(), after.identityDocNo());
        diff(changed, "taxCode", before.taxCode(), after.taxCode());
        diff(changed, "businessRegNo", before.businessRegNo(), after.businessRegNo());
        diff(changed, "representative", before.representative(), after.representative());
        return changed;
    }

    // ── Production areas ───────────────────────────────────────────────────

    /** Field formats and the crop rows; varieties are checked against the catalog by the caller. */
    static void areaFormat(AreaRequest r, FieldErrors errors) {
        errors.maxLength("areaName", r.areaName(), 255);
        errors.maxLength("province", r.province(), 100);
        errors.maxLength("ward", r.ward(), 100);
        errors.maxLength("detailAddress", r.detailAddress(), 500);
        errors.oneOf("locationSource", r.locationSource(), LocationSource.class);
        errors.maxLength("placeRef", r.placeRef(), 255);
        errors.oneOf("ownershipType", r.ownershipType(), OwnershipType.class);
        errors.maxLength("puc", r.puc(), 50);
        errors.positive("totalAreaHa", r.totalAreaHa());
        if ((r.latitude() == null) != (r.longitude() == null)) {
            errors.add("latitude", "Give both latitude and longitude, or neither");
        } else if (r.latitude() != null && !insideVietnam(r.latitude(), r.longitude())) {
            errors.add("latitude", "The location is outside Viet Nam");
        }
        if ("SUGGESTION".equals(r.locationSource()) && r.latitude() == null) {
            errors.add("latitude", "Pick an address suggestion, or enter the address by hand");
        }
        List<CropRequest> crops = r.crops() == null ? List.of() : r.crops();
        for (int i = 0; i < crops.size(); i++) {
            CropRequest crop = crops.get(i);
            String at = "crops[" + i + "].";
            if (crop == null) {
                errors.add("crops[" + i + "]", "Required");
                continue;
            }
            errors.required(at + "varietyId", crop.varietyId());
            errors.required(at + "cultivationAreaHa", crop.cultivationAreaHa());
            errors.positive(at + "cultivationAreaHa", crop.cultivationAreaHa());
            errors.required(at + "cultivationMethod", crop.cultivationMethod());
            errors.oneOf(at + "cultivationMethod", crop.cultivationMethod(), CultivationMethod.class);
            errors.oneOf(at + "season", crop.season(), Season.class);
            if (crop.plantingDate() != null && crop.harvestDate() != null && crop.harvestDate().isBefore(crop.plantingDate())) {
                errors.add(at + "harvestDate", "The harvest cannot come before the planting");
            }
            errors.positive(at + "expectedYieldKg", crop.expectedYieldKg());
        }
        BigDecimal cropTotal = crops.stream().filter(Objects::nonNull).map(CropRequest::cultivationAreaHa)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (r.totalAreaHa() != null && cropTotal.compareTo(r.totalAreaHa()) > 0) {
            errors.add("crops", "The crops cover more than the total area of the production area");
        }
    }

    static void areaComplete(AreaRow a, List<CropView> crops, List<DocumentRow> documents, FieldErrors errors) {
        errors.required("areaName", a.areaName());
        errors.required("province", a.province());
        errors.required("ward", a.ward());
        errors.required("detailAddress", a.detailAddress());
        errors.required("locationSource", a.locationSource());
        errors.required("totalAreaHa", a.totalAreaHa());
        errors.required("ownershipType", a.ownershipType());
        errors.required("crops", crops);
        requireDocuments(areaDocuments(a, crops), documents, errors);
    }

    /**
     * Proof of the right to use the land always; the certificate of the standard when a crop is declared VietGAP,
     * GlobalGAP or organic. A declared PUC code is checked by the coordinator against the public register.
     */
    static List<String> areaDocuments(AreaRow a, List<CropView> crops) {
        List<String> types = new ArrayList<>(List.of(AreaDocumentType.LAND_USE_PROOF.name()));
        if (crops != null && crops.stream().anyMatch(c -> c.cultivationMethod() != null
                && !CultivationMethod.CONVENTIONAL.name().equals(c.cultivationMethod()))) {
            types.add(AreaDocumentType.PRODUCTION_STANDARD_CERT.name());
        }
        return types;
    }

    /** Address, location, total area, ownership, PUC, the crops and their areas (SRD01 §5.4). */
    static List<String> areaCriticalChanges(AreaRow before, List<CropView> cropsBefore, AreaRow after, List<CropView> cropsAfter) {
        List<String> changed = new ArrayList<>();
        diff(changed, "province", before.province(), after.province());
        diff(changed, "ward", before.ward(), after.ward());
        diff(changed, "detailAddress", before.detailAddress(), after.detailAddress());
        diff(changed, "locationSource", before.locationSource(), after.locationSource());
        diff(changed, "latitude", before.latitude(), after.latitude());
        diff(changed, "longitude", before.longitude(), after.longitude());
        diff(changed, "totalAreaHa", before.totalAreaHa(), after.totalAreaHa());
        diff(changed, "ownershipType", before.ownershipType(), after.ownershipType());
        diff(changed, "puc", before.puc(), after.puc());
        if (!cropKeys(cropsBefore).equals(cropKeys(cropsAfter))) {
            changed.add("crops");
        }
        return changed;
    }

    private static List<String> cropKeys(List<CropView> crops) {
        return crops.stream().map(c -> c.varietyId() + "@" + c.cultivationAreaHa().stripTrailingZeros().toPlainString()).toList();
    }

    private static boolean insideVietnam(BigDecimal latitude, BigDecimal longitude) {
        return latitude.compareTo(new BigDecimal("8.0")) >= 0 && latitude.compareTo(new BigDecimal("23.5")) <= 0
                && longitude.compareTo(new BigDecimal("102.0")) >= 0 && longitude.compareTo(new BigDecimal("110.0")) <= 0;
    }

    // ── Buyer ──────────────────────────────────────────────────────────────

    static void buyerFormat(BuyerProfileRequest r, FieldErrors errors) {
        errors.maxLength("businessName", r.businessName(), 255);
        errors.oneOf("businessType", r.businessType(), BusinessType.class);
        errors.matches("businessRegNo", r.businessRegNo(), REGISTRATION_NO, "Registration number: 3-30 letters or digits");
        errors.matches("taxCode", r.taxCode(), BUYER_TAX, "Tax code: 10 or 13 digits");
        errors.maxLength("industry", r.industry(), 150);
        errors.maxLength("website", r.website(), 255);
        errors.matches("website", r.website(), WEBSITE, "Not a valid website address");
        errors.maxLength("businessEmail", r.businessEmail(), 254);
        errors.matches("businessEmail", r.businessEmail(), EMAIL, "Not a valid email address");
        errors.matches("businessPhone", r.businessPhone(), PHONE, "Phone number: 0 or +84 followed by 9-10 digits");
        errors.matches("country", r.country(), COUNTRY, "Country: two-letter code, such as VN");
        errors.maxLength("province", r.province(), 100);
        errors.maxLength("ward", r.ward(), 100);
        errors.maxLength("streetAddress", r.streetAddress(), 500);
        errors.maxLength("addressPlaceRef", r.addressPlaceRef(), 255);
        errors.maxLength("repName", r.repName(), 150);
        errors.maxLength("repPosition", r.repPosition(), 100);
        errors.maxLength("repEmail", r.repEmail(), 254);
        errors.matches("repEmail", r.repEmail(), EMAIL, "Not a valid email address");
        errors.matches("repPhone", r.repPhone(), PHONE, "Phone number: 0 or +84 followed by 9-10 digits");
        errors.oneOf("repType", r.repType(), RepresentativeType.class);
        errors.maxLength("expectedPurchaseVolume", r.expectedPurchaseVolume(), 100);
        errors.oneOf("procurementFrequency", r.procurementFrequency(), ProcurementFrequency.class);
        if (r.preferredProvinces() != null && r.preferredProvinces().stream().anyMatch(p -> p == null || p.length() > 100)) {
            errors.add("preferredProvinces", "Each province: 1-100 characters");
        }
    }

    /** Groups A, B and C, and the documents for the business type and representative type (SRD01-FR-23, FR-25). */
    static void buyerComplete(BuyerRow b, List<DocumentRow> documents, FieldErrors errors) {
        errors.required("businessName", b.businessName());
        errors.required("businessType", b.businessType());
        errors.required("industry", b.industry());
        errors.required("businessEmail", b.businessEmail());
        errors.required("businessPhone", b.businessPhone());
        if (b.businessType() != null && !BusinessType.OTHER.name().equals(b.businessType())) {
            errors.required("businessRegNo", b.businessRegNo());
        }
        errors.required("country", b.country());
        errors.required("province", b.province());
        errors.required("ward", b.ward());
        errors.required("streetAddress", b.streetAddress());
        errors.required("repName", b.repName());
        errors.required("repPosition", b.repPosition());
        errors.required("repEmail", b.repEmail());
        errors.required("repPhone", b.repPhone());
        errors.required("repType", b.repType());
        requireDocuments(buyerDocuments(b), documents, errors);
    }

    /** The registration certificate (unless the type has none), the representative's citizen ID, the authorisation. */
    static List<String> buyerDocuments(BuyerRow b) {
        List<String> types = new ArrayList<>();
        if (b == null || !BusinessType.OTHER.name().equals(b.businessType())) {
            types.add(BuyerDocumentType.BUSINESS_REGISTRATION.name());
        }
        types.add(BuyerDocumentType.REPRESENTATIVE_DOCUMENT.name());
        if (b != null && RepresentativeType.AUTHORIZED_REPRESENTATIVE.name().equals(b.repType())) {
            types.add(BuyerDocumentType.AUTHORIZATION_DOCUMENT.name());
        }
        return types;
    }

    /** Business details whose change voids a business check already passed in this round. */
    static List<String> buyerBusinessChanges(BuyerRow before, BuyerRow after) {
        List<String> changed = new ArrayList<>();
        diff(changed, "businessName", before.businessName(), after.businessName());
        diff(changed, "businessType", before.businessType(), after.businessType());
        diff(changed, "businessRegNo", before.businessRegNo(), after.businessRegNo());
        diff(changed, "taxCode", before.taxCode(), after.taxCode());
        diff(changed, "country", before.country(), after.country());
        diff(changed, "province", before.province(), after.province());
        diff(changed, "ward", before.ward(), after.ward());
        diff(changed, "streetAddress", before.streetAddress(), after.streetAddress());
        return changed;
    }

    /** Name, type, registration number, tax code, head office address and the whole representative group (SRD01 §5.4). */
    static List<String> buyerCriticalChanges(BuyerRow before, BuyerRow after) {
        List<String> changed = buyerBusinessChanges(before, after);
        diff(changed, "repName", before.repName(), after.repName());
        diff(changed, "repPosition", before.repPosition(), after.repPosition());
        diff(changed, "repEmail", before.repEmail(), after.repEmail());
        diff(changed, "repPhone", before.repPhone(), after.repPhone());
        diff(changed, "repType", before.repType(), after.repType());
        return changed;
    }

    // ── Shared ─────────────────────────────────────────────────────────────

    /** Documents rejected or sent back for replacement do not count; a new file is needed. */
    static void requireDocuments(List<String> requiredTypes, List<DocumentRow> documents, FieldErrors errors) {
        Set<String> usable = documents.stream()
                .filter(d -> d.removedAt() == null)
                .filter(d -> DocumentStatus.PENDING.name().equals(d.status()) || DocumentStatus.ACCEPTED.name().equals(d.status()))
                .map(DocumentRow::documentType).collect(Collectors.toSet());
        for (String type : requiredTypes) {
            if (!usable.contains(type)) {
                errors.add("documents." + type, "Upload this document");
            }
        }
    }

    private static void diff(List<String> changed, String field, Object before, Object after) {
        boolean same = before instanceof BigDecimal a && after instanceof BigDecimal b
                ? a.compareTo(b) == 0
                : Objects.equals(blankToNull(before), blankToNull(after));
        if (!same) {
            changed.add(field);
        }
    }

    private static Object blankToNull(Object value) {
        return value instanceof String text && text.isBlank() ? null : value;
    }
}
