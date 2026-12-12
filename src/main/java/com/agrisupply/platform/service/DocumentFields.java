package com.agrisupply.platform.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.agrisupply.platform.exception.FieldErrors;
import com.agrisupply.platform.repository.VerificationDocumentRepository.Scope;

/**
 * What each document type asks the owner to type in, in place of uploading the document. The frontend shows
 * the same fields (src/lib/verification/documentFields.ts).
 */
public final class DocumentFields {

    public enum Kind { TEXT, LONG_TEXT, DATE, ID_NUMBER, CHOICE }

    /** options: the allowed values of a CHOICE field. */
    public record Field(String key, Kind kind, boolean required, List<String> options) {
        Field(String key, Kind kind, boolean required) {
            this(key, kind, required, List.of());
        }
    }

    private static final Pattern ID_NUMBER = Pattern.compile("\\d{12}");

    private static Field req(String key) {
        return new Field(key, Kind.TEXT, true);
    }

    private static Field opt(String key) {
        return new Field(key, Kind.TEXT, false);
    }

    private static Field date(String key, boolean required) {
        return new Field(key, Kind.DATE, required);
    }

    private static Field note(String key, boolean required) {
        return new Field(key, Kind.LONG_TEXT, required);
    }

    private static Field choice(String key, String... options) {
        return new Field(key, Kind.CHOICE, true, List.of(options));
    }

    // Each document asks only for what is printed on it and not already in the profile: names, the citizen ID
    // number, the enterprise or tax code, the representative and the PUC code are entered once, in the profile.

    /** Căn cước công dân / căn cước: the number is in the profile; expiry is blank for "không thời hạn". */
    private static final List<Field> CITIZEN_ID_CARD = List.of(date("dateOfBirth", true), date("issueDate", true),
            req("issuedBy"), date("expiryDate", false));
    private static final List<Field> OTHER = List.of(req("title"), opt("referenceNo"), opt("issuedBy"),
            date("issueDate", false), note("note", false));
    private static final List<Field> TAX = List.of(req("taxOffice"), date("issueDate", false));

    private static final Map<String, List<Field>> SUPPLIER = Map.of(
            "IDENTITY_CARD", CITIZEN_ID_CARD,
            // Giấy chứng nhận đăng ký hộ kinh doanh (Nghị định 01/2021): registered at the commune or district.
            "HOUSEHOLD_BUSINESS_CERT", List.of(req("issuedBy"), date("firstIssueDate", true), note("businessLines", true),
                    opt("capital")),
            // Giấy chứng nhận đăng ký hợp tác xã (Luật HTX 2023).
            "COOPERATIVE_CERT", List.of(req("issuedBy"), date("firstIssueDate", true), note("businessLines", true),
                    opt("charterCapital"), opt("memberCount")),
            // Giấy chứng nhận đăng ký doanh nghiệp (Luật Doanh nghiệp 2020).
            "BUSINESS_REGISTRATION_CERT", List.of(choice("enterpriseType", "SOLE_LLC", "MULTI_LLC", "JOINT_STOCK",
                    "PRIVATE", "PARTNERSHIP"), req("issuedBy"), date("firstIssueDate", true), req("charterCapital")),
            "TAX_DOCUMENT", TAX,
            "OTHER", OTHER);

    private static final Map<String, List<Field>> AREA = Map.of(
            // What the coordinator looks up: the document's number and who holds it. Leases and farming contracts
            // also end on a date. The kind of proof follows the area's ownership type.
            "LAND_USE_PROOF", List.of(req("documentNo"), req("holderName"), date("validUntil", false)),
            "PUC_CERTIFICATE", List.of(req("issuedBy"), date("issueDate", true)),
            // The standard follows the crops' method.
            "PRODUCTION_STANDARD_CERT", List.of(req("certificateNo"), req("certifiedBy"), date("validUntil", true)),
            "CULTIVATION_PROOF", List.of(req("title"), opt("referenceNo"), note("note", true)),
            "FIELD_INSPECTION_REPORT", List.of(req("inspector"), date("inspectionDate", true), note("note", true)),
            "OTHER", OTHER);

    private static final Map<String, List<Field>> BUYER = Map.of(
            "BUSINESS_REGISTRATION", List.of(req("issuedBy"), date("firstIssueDate", true), opt("charterCapital")),
            "TAX_DOCUMENT", TAX,
            "REPRESENTATIVE_DOCUMENT", List.of(new Field("idNumber", Kind.ID_NUMBER, true), date("dateOfBirth", true),
                    date("issueDate", true), req("issuedBy"), date("expiryDate", false)),
            // Giấy ủy quyền: who signed it, for what, and until when.
            "AUTHORIZATION_DOCUMENT", List.of(req("documentNo"), req("authorizedBy"), note("scope", true),
                    date("issueDate", true), date("validUntil", true)),
            "OTHER", OTHER);

    private DocumentFields() {
    }

    /** The fields of a document type, or null when that type cannot be declared in this scope. */
    public static List<Field> of(Scope scope, String documentType) {
        Map<String, List<Field>> specs = switch (scope) {
            case SUPPLIER -> SUPPLIER;
            case AREA -> AREA;
            case BUYER -> BUYER;
        };
        return documentType == null ? null : specs.get(documentType);
    }

    /**
     * The declared values, trimmed, in field order, with blanks left out. Problems are keyed "fields.key".
     * Throws when the type is unknown or a value is missing or malformed.
     */
    public static Map<String, String> validate(Scope scope, String documentType, Map<String, String> values) {
        List<Field> fields = of(scope, documentType);
        if (fields == null) {
            throw new FieldErrors().add("documentType", "Unknown document type: " + documentType).asException();
        }
        Map<String, String> input = values == null ? Map.of() : values;
        FieldErrors errors = new FieldErrors();
        Map<String, String> clean = new LinkedHashMap<>();
        for (Field field : fields) {
            String key = "fields." + field.key();
            String value = VerificationRules.clean(input.get(field.key()));
            if (value == null) {
                if (field.required()) {
                    errors.add(key, "Required");
                }
                continue;
            }
            switch (field.kind()) {
                case TEXT -> errors.maxLength(key, value, 200);
                case LONG_TEXT -> errors.maxLength(key, value, 1000);
                case ID_NUMBER -> errors.matches(key, value, ID_NUMBER, "12 digits");
                case CHOICE -> {
                    if (!field.options().contains(value)) {
                        errors.add(key, "Choose one of the options");
                    }
                }
                case DATE -> {
                    try {
                        LocalDate.parse(value);
                    } catch (DateTimeParseException e) {
                        errors.add(key, "Use a date (yyyy-mm-dd)");
                    }
                }
            }
            clean.put(field.key(), value);
        }
        errors.throwIfAny("Check the document details");
        return clean;
    }
}
