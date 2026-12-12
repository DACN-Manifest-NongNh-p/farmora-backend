-- Farmora application database, part 2: entity verification (M03 Supplier & production area, M04 Buyer).
-- docs/data-specification/farmora_data_specification.md §6, §7, adjusted by docs/srd/01. srd_entity_verification.md:
--
--  * One status set for the supplier identity, each production area and the buyer profile (SRD01-D03):
--    NOT_SUBMITTED → PENDING_VERIFICATION → UNDER_REVIEW → NEEDS_ADDITIONAL_INFORMATION / VERIFIED / REJECTED.
--  * A coordinator takes a request (UNDER_REVIEW) and is recorded as its assignee (SRD01-D04).
--  * No automatic duplicate detection: no unique index on tax codes, ID numbers or PUC (SRD01-D08).
--  * Location comes from an address suggestion (with coordinates) or is typed by hand; no boundary (SRD01-D09).
--  * Decision records and the verification event log are append-only (SRD01-NFR-04).
--  * Files are stored outside the database; file_url is the storage key (DR-G05). Documents are never deleted,
--    only marked removed (DR-G06).

-- ── Shared ─────────────────────────────────────────────────────────────────

-- Rows of the history tables cannot be changed or deleted once written.
CREATE FUNCTION farmora_forbid_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Table % is append-only', TG_TABLE_NAME;
END;
$$;

-- M01 COORDINATOR: subclass of the account; a row is added the first time a coordinator takes a request.
CREATE TABLE coordinator (
    user_id VARCHAR(36) PRIMARY KEY REFERENCES app_user (keycloak_id)
);

-- ── M03 Supplier identity ──────────────────────────────────────────────────

CREATE TABLE supplier (
    user_id VARCHAR(36) PRIMARY KEY REFERENCES app_user (keycloak_id),
    -- Empty while the profile is a draft; required to submit.
    supplier_type VARCHAR(20)
        CHECK (supplier_type IN ('INDIVIDUAL_FARMER', 'HOUSEHOLD_BUSINESS', 'COOPERATIVE', 'ENTERPRISE')),
    legal_name VARCHAR(255),
    address VARCHAR(500),
    contact_name VARCHAR(150),
    contact_phone VARCHAR(20),
    contact_email VARCHAR(254),
    representative VARCHAR(150),
    tax_code VARCHAR(14),
    business_reg_no VARCHAR(30),
    -- Sensitive personal data: only the owner and coordinators can read it (SRD01-NFR-01).
    identity_doc_no VARCHAR(20),
    identity_status VARCHAR(30) NOT NULL DEFAULT 'NOT_SUBMITTED'
        CHECK (identity_status IN ('NOT_SUBMITTED', 'PENDING_VERIFICATION', 'UNDER_REVIEW',
                                   'NEEDS_ADDITIONAL_INFORMATION', 'VERIFIED', 'REJECTED')),
    -- Review round: one round runs from a submission to a final decision (VERIFIED or REJECTED).
    review_round INTEGER NOT NULL DEFAULT 0 CHECK (review_round >= 0),
    submitted_at TIMESTAMPTZ,
    assigned_coordinator_id VARCHAR(36) REFERENCES coordinator (user_id),
    assigned_at TIMESTAMPTZ,
    verified_at TIMESTAMPTZ,
    -- Latest request for more information or rejection reason, shown to the supplier.
    verification_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((identity_status = 'UNDER_REVIEW') = (assigned_coordinator_id IS NOT NULL)),
    CHECK (tax_code IS NULL OR tax_code ~ '^[0-9]{10}(-?[0-9]{3})?$'),
    CHECK (identity_doc_no IS NULL OR supplier_type <> 'INDIVIDUAL_FARMER' OR identity_doc_no ~ '^[0-9]{12}$')
);

CREATE INDEX supplier_status_idx ON supplier (identity_status, submitted_at);

-- ── M03 Production areas ───────────────────────────────────────────────────

CREATE SEQUENCE production_area_code_seq;

CREATE TABLE production_area (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Internal area code, unique (BR-B0-04): PA-{YYYY}-{6 digits}.
    area_code VARCHAR(20) NOT NULL UNIQUE
        DEFAULT ('PA-' || to_char(now() AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY') || '-'
                 || lpad(nextval('production_area_code_seq')::text, 6, '0')),
    supplier_id VARCHAR(36) NOT NULL REFERENCES supplier (user_id),
    area_name VARCHAR(255),
    province VARCHAR(100),
    ward VARCHAR(100),
    detail_address VARCHAR(500),
    -- SUGGESTION: picked from the address suggestions, with coordinates.
    -- MANUAL: typed by hand when no suggestion fits; a coordinator confirms the location (SRD01-D09).
    location_source VARCHAR(12) CHECK (location_source IN ('SUGGESTION', 'MANUAL')),
    -- Identifier of the picked suggestion at the map provider, to look the place up again.
    place_ref VARCHAR(255),
    latitude NUMERIC(9, 6),
    longitude NUMERIC(9, 6),
    total_area_ha NUMERIC(12, 4) CHECK (total_area_ha > 0),
    ownership_type VARCHAR(30)
        CHECK (ownership_type IN ('OWNED', 'LEASED', 'CONTRACT_FARMING', 'COOPERATIVE_MANAGED', 'OTHER')),
    puc VARCHAR(50),
    -- Shown as verified only once a coordinator recorded the PUC check (BR-B0-06).
    puc_verified BOOLEAN NOT NULL DEFAULT FALSE,
    location_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    area_status VARCHAR(30) NOT NULL DEFAULT 'NOT_SUBMITTED'
        CHECK (area_status IN ('NOT_SUBMITTED', 'PENDING_VERIFICATION', 'UNDER_REVIEW',
                               'NEEDS_ADDITIONAL_INFORMATION', 'VERIFIED', 'REJECTED')),
    review_round INTEGER NOT NULL DEFAULT 0 CHECK (review_round >= 0),
    submitted_at TIMESTAMPTZ,
    assigned_coordinator_id VARCHAR(36) REFERENCES coordinator (user_id),
    assigned_at TIMESTAMPTZ,
    verified_at TIMESTAMPTZ,
    verification_note TEXT,
    -- Field inspection of the current round: assigned, then its result recorded (SRD01-FR-33).
    inspection_requested BOOLEAN NOT NULL DEFAULT FALSE,
    inspection_requested_at TIMESTAMPTZ,
    inspection_result TEXT,
    inspection_recorded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((area_status = 'UNDER_REVIEW') = (assigned_coordinator_id IS NOT NULL)),
    CHECK ((latitude IS NULL) = (longitude IS NULL)),
    CHECK (latitude IS NULL OR (latitude BETWEEN 8.0 AND 23.5 AND longitude BETWEEN 102.0 AND 110.0)),
    CHECK (location_source <> 'SUGGESTION' OR latitude IS NOT NULL),
    CHECK (NOT puc_verified OR puc IS NOT NULL),
    CHECK (inspection_result IS NULL OR inspection_requested)
);

CREATE INDEX production_area_supplier_idx ON production_area (supplier_id);
CREATE INDEX production_area_status_idx ON production_area (area_status, submitted_at);

-- One crop declared in an area (weak entity, partial key crop_no).
CREATE TABLE production_area_crop (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    production_area_id UUID NOT NULL REFERENCES production_area (id) ON DELETE CASCADE,
    crop_no SMALLINT NOT NULL CHECK (crop_no > 0),
    variety_id BIGINT NOT NULL REFERENCES variety (id),
    cultivation_area_ha NUMERIC(12, 4) NOT NULL CHECK (cultivation_area_ha > 0),
    cultivation_method VARCHAR(20) NOT NULL CHECK (cultivation_method IN ('CONVENTIONAL', 'VIETGAP', 'GLOBALGAP', 'ORGANIC')),
    season VARCHAR(20) NOT NULL CHECK (season IN ('DONG_XUAN', 'HE_THU', 'THU_DONG', 'MUA_KHO', 'MUA_MUA', 'QUANH_NAM')),
    planting_date DATE NOT NULL,
    harvest_date DATE NOT NULL,
    -- Expected yield in kg (DQ-05: the ERD has no unit; kg is the base weight unit).
    expected_yield_kg NUMERIC(14, 2) NOT NULL CHECK (expected_yield_kg > 0),
    UNIQUE (production_area_id, crop_no),
    CHECK (harvest_date >= planting_date)
);

-- ── M03 Documents and decisions ────────────────────────────────────────────

CREATE TABLE verification_document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_id VARCHAR(36) REFERENCES supplier (user_id),
    production_area_id UUID REFERENCES production_area (id),
    document_type VARCHAR(30) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_url VARCHAR(500) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    removed_at TIMESTAMPTZ,
    -- Coordinator's check of this document (SRD01-FR-32).
    doc_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (doc_status IN ('PENDING', 'ACCEPTED', 'NEEDS_REPLACEMENT', 'REJECTED')),
    reviewed_by VARCHAR(36) REFERENCES coordinator (user_id),
    reviewed_at TIMESTAMPTZ,
    review_note TEXT,
    -- Exclusive arc: an identity document or an area document.
    CHECK ((supplier_id IS NULL) <> (production_area_id IS NULL)),
    CHECK (supplier_id IS NULL OR document_type IN
           ('IDENTITY_CARD', 'HOUSEHOLD_BUSINESS_CERT', 'COOPERATIVE_CERT', 'BUSINESS_REGISTRATION_CERT', 'TAX_DOCUMENT', 'OTHER')),
    CHECK (production_area_id IS NULL OR document_type IN
           ('LAND_USE_PROOF', 'FIELD_PHOTO', 'CULTIVATION_PROOF', 'PRODUCTION_STANDARD_CERT', 'PUC_CERTIFICATE',
            'FIELD_INSPECTION_REPORT', 'OTHER')),
    CHECK ((doc_status = 'PENDING') = (reviewed_by IS NULL)),
    CHECK (doc_status NOT IN ('NEEDS_REPLACEMENT', 'REJECTED') OR review_note IS NOT NULL)
);

CREATE INDEX verification_document_supplier_idx ON verification_document (supplier_id);
CREATE INDEX verification_document_area_idx ON verification_document (production_area_id);

-- Decisions on a supplier identity or a production area. Append-only.
CREATE TABLE verification_record (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    supplier_id VARCHAR(36) REFERENCES supplier (user_id),
    production_area_id UUID REFERENCES production_area (id),
    review_round INTEGER NOT NULL CHECK (review_round > 0),
    coordinator_id VARCHAR(36) NOT NULL REFERENCES coordinator (user_id),
    decision VARCHAR(30) NOT NULL CHECK (decision IN ('VERIFIED', 'NEEDS_ADDITIONAL_INFORMATION', 'REJECTED')),
    reason_or_request TEXT,
    -- Comma-separated document types the supplier is asked to provide (SRD01-FR-30).
    requested_document_types VARCHAR(400),
    decided_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    field_inspected BOOLEAN NOT NULL DEFAULT FALSE,
    inspection_result TEXT,
    puc_checked BOOLEAN NOT NULL DEFAULT FALSE,
    location_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK ((supplier_id IS NULL) <> (production_area_id IS NULL)),
    CHECK (decision = 'VERIFIED' OR reason_or_request IS NOT NULL),
    CHECK (NOT field_inspected OR inspection_result IS NOT NULL),
    CHECK (supplier_id IS NULL OR (NOT field_inspected AND NOT puc_checked AND NOT location_confirmed))
);

CREATE INDEX verification_record_supplier_idx ON verification_record (supplier_id, decided_at);
CREATE INDEX verification_record_area_idx ON verification_record (production_area_id, decided_at);

-- Documents a decision was based on (USES_EVIDENCE). Append-only.
CREATE TABLE verification_record_document (
    record_id UUID NOT NULL REFERENCES verification_record (id),
    document_id UUID NOT NULL REFERENCES verification_document (id),
    PRIMARY KEY (record_id, document_id)
);

CREATE TRIGGER verification_record_append_only BEFORE UPDATE OR DELETE ON verification_record
    FOR EACH ROW EXECUTE FUNCTION farmora_forbid_change();
CREATE TRIGGER verification_record_document_append_only BEFORE UPDATE OR DELETE ON verification_record_document
    FOR EACH ROW EXECUTE FUNCTION farmora_forbid_change();

-- ── M04 Buyer ──────────────────────────────────────────────────────────────

CREATE TABLE buyer (
    user_id VARCHAR(36) PRIMARY KEY REFERENCES app_user (keycloak_id),
    -- A. Business (required to submit; may be empty while NOT_SUBMITTED).
    business_name VARCHAR(255),
    business_type VARCHAR(30)
        CHECK (business_type IN ('PROCESSING_COMPANY', 'DISTRIBUTOR', 'WHOLESALER', 'RETAILER', 'FOOD_SERVICE',
                                 'EXPORTER', 'COOPERATIVE', 'HOUSEHOLD_BUSINESS', 'OTHER')),
    business_reg_no VARCHAR(30),
    tax_code VARCHAR(14),
    industry VARCHAR(150),
    business_description TEXT,
    website VARCHAR(255),
    business_email VARCHAR(254),
    business_phone VARCHAR(20),
    -- B. Registered address.
    country CHAR(2) NOT NULL DEFAULT 'VN',
    province VARCHAR(100),
    ward VARCHAR(100),
    street_address VARCHAR(500),
    address_place_ref VARCHAR(255),
    -- C. Representative.
    rep_name VARCHAR(150),
    rep_position VARCHAR(100),
    rep_email VARCHAR(254),
    rep_phone VARCHAR(20),
    rep_type VARCHAR(30) CHECK (rep_type IN ('LEGAL_REPRESENTATIVE', 'AUTHORIZED_REPRESENTATIVE')),
    -- Recorded by the coordinator at the representative check (SRD01-FR-31).
    authorization_expiry_date DATE,
    -- D. Procurement (optional, free to change after VERIFIED).
    expected_purchase_volume VARCHAR(100),
    procurement_frequency VARCHAR(20) CHECK (procurement_frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'SEASONAL', 'AD_HOC')),
    -- Verification.
    verification_status VARCHAR(30) NOT NULL DEFAULT 'NOT_SUBMITTED'
        CHECK (verification_status IN ('NOT_SUBMITTED', 'PENDING_VERIFICATION', 'UNDER_REVIEW',
                                       'NEEDS_ADDITIONAL_INFORMATION', 'VERIFIED', 'REJECTED')),
    review_round INTEGER NOT NULL DEFAULT 0 CHECK (review_round >= 0),
    submitted_at TIMESTAMPTZ,
    assigned_coordinator_id VARCHAR(36) REFERENCES coordinator (user_id),
    assigned_at TIMESTAMPTZ,
    verified_at TIMESTAMPTZ,
    verification_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK ((verification_status = 'UNDER_REVIEW') = (assigned_coordinator_id IS NOT NULL)),
    CHECK (tax_code IS NULL OR tax_code ~ '^[0-9]{10}(-?[0-9]{3})?$')
);

CREATE INDEX buyer_status_idx ON buyer (verification_status, submitted_at);

CREATE TABLE buyer_procurement_category (
    buyer_id VARCHAR(36) NOT NULL REFERENCES buyer (user_id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES product (id),
    PRIMARY KEY (buyer_id, product_id)
);

CREATE TABLE buyer_preferred_region (
    buyer_id VARCHAR(36) NOT NULL REFERENCES buyer (user_id) ON DELETE CASCADE,
    province VARCHAR(100) NOT NULL,
    PRIMARY KEY (buyer_id, province)
);

CREATE TABLE buyer_verification_document (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    buyer_id VARCHAR(36) NOT NULL REFERENCES buyer (user_id),
    document_type VARCHAR(30) NOT NULL
        CHECK (document_type IN ('BUSINESS_REGISTRATION', 'TAX_DOCUMENT', 'REPRESENTATIVE_DOCUMENT', 'AUTHORIZATION_DOCUMENT', 'OTHER')),
    file_name VARCHAR(255) NOT NULL,
    file_url VARCHAR(500) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    description TEXT,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    removed_at TIMESTAMPTZ,
    doc_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (doc_status IN ('PENDING', 'ACCEPTED', 'NEEDS_REPLACEMENT', 'REJECTED')),
    reviewed_by VARCHAR(36) REFERENCES coordinator (user_id),
    reviewed_at TIMESTAMPTZ,
    review_note TEXT,
    CHECK ((doc_status = 'PENDING') = (reviewed_by IS NULL)),
    CHECK (doc_status NOT IN ('NEEDS_REPLACEMENT', 'REJECTED') OR review_note IS NOT NULL)
);

CREATE INDEX buyer_verification_document_buyer_idx ON buyer_verification_document (buyer_id);

-- Business and representative checks of a buyer. Append-only.
CREATE TABLE buyer_verification_record (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    buyer_id VARCHAR(36) NOT NULL REFERENCES buyer (user_id),
    review_round INTEGER NOT NULL CHECK (review_round > 0),
    coordinator_id VARCHAR(36) NOT NULL REFERENCES coordinator (user_id),
    review_stage VARCHAR(20) NOT NULL CHECK (review_stage IN ('BUSINESS', 'REPRESENTATIVE')),
    verification_result VARCHAR(30) NOT NULL CHECK (verification_result IN ('PASSED', 'NEEDS_ADDITIONAL_INFORMATION', 'REJECTED')),
    review_note TEXT,
    requested_document_types VARCHAR(400),
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (verification_result = 'PASSED' OR review_note IS NOT NULL)
);

CREATE INDEX buyer_verification_record_buyer_idx ON buyer_verification_record (buyer_id, reviewed_at);

CREATE TABLE buyer_verification_record_document (
    record_id UUID NOT NULL REFERENCES buyer_verification_record (id),
    document_id UUID NOT NULL REFERENCES buyer_verification_document (id),
    PRIMARY KEY (record_id, document_id)
);

CREATE TRIGGER buyer_verification_record_append_only BEFORE UPDATE OR DELETE ON buyer_verification_record
    FOR EACH ROW EXECUTE FUNCTION farmora_forbid_change();
CREATE TRIGGER buyer_verification_record_document_append_only BEFORE UPDATE OR DELETE ON buyer_verification_record_document
    FOR EACH ROW EXECUTE FUNCTION farmora_forbid_change();

-- ── Verification history ───────────────────────────────────────────────────

-- Everything else that happens to a request (submitted, taken, edited, re-verification asked, documents,
-- field inspection), so the owner and coordinators see the whole history (SRD01-FR-47, FR-48). Append-only.
CREATE TABLE verification_event (
    id BIGSERIAL PRIMARY KEY,
    subject_type VARCHAR(20) NOT NULL CHECK (subject_type IN ('SUPPLIER_IDENTITY', 'PRODUCTION_AREA', 'BUYER')),
    -- supplier.user_id, production_area.id or buyer.user_id.
    subject_id VARCHAR(36) NOT NULL,
    review_round INTEGER NOT NULL DEFAULT 0,
    event_type VARCHAR(40) NOT NULL,
    actor_id VARCHAR(36) REFERENCES app_user (keycloak_id),
    actor_role VARCHAR(20) NOT NULL CHECK (actor_role IN ('SUPPLIER', 'BUYER', 'COORDINATOR', 'SYSTEM')),
    detail TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX verification_event_subject_idx ON verification_event (subject_type, subject_id, created_at);

CREATE TRIGGER verification_event_append_only BEFORE UPDATE OR DELETE ON verification_event
    FOR EACH ROW EXECUTE FUNCTION farmora_forbid_change();
