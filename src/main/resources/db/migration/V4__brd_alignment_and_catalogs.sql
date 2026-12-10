-- Aligns the stored configuration with the BRDs and adds the shared catalogs of M02
-- (docs/data-specification/farmora_data_specification.md §5).
--
--  * Roles: PRODUCER is now SUPPLIER; the LOGISTICS role is gone (carriers are a directory, B5).
--  * Operating rules: the hold / deposit / cold-chain thresholds of the old prototype are replaced by
--    the deadlines and limits of B3–B8 (defaults live in PlatformRule; only overrides are stored).
--  * Products: the product table is the CROP_TYPE of M02. Freshness / cold-chain flags are dropped.
--
-- Ids stay BIGSERIAL like the rest of this schema (the spec's UUIDs are a modelling choice, not a rule).

-- ── Roles and audiences ────────────────────────────────────────────────────

UPDATE announcement SET audiences = REPLACE(audiences, 'PRODUCER', 'SUPPLIER');
UPDATE announcement SET audiences = TRIM(BOTH ',' FROM REPLACE(REPLACE(audiences, 'LOGISTICS', ''), ',,', ','));
DELETE FROM announcement WHERE audiences = '';
COMMENT ON COLUMN announcement.audiences IS 'Comma-separated audiences: PUBLIC, SUPPLIER, BUYER, COORDINATOR';

UPDATE app_user SET account_type = 'SUPPLIER' WHERE account_type = 'PRODUCER';
UPDATE app_user SET account_type = NULL WHERE account_type = 'LOGISTICS';
UPDATE app_user SET roles = REPLACE(roles, 'PRODUCER', 'SUPPLIER') WHERE roles LIKE '%PRODUCER%';
UPDATE app_user SET roles = TRIM(BOTH ',' FROM REPLACE(REPLACE(roles, 'LOGISTICS', ''), ',,', ',')) WHERE roles LIKE '%LOGISTICS%';

-- ── Operating rules ────────────────────────────────────────────────────────

DELETE FROM platform_setting
WHERE setting_key IN ('autoMatchMinScore', 'lockMinutes', 'depositPercent', 'signOffKg', 'holdHours',
                      'holdWarningHours', 'dueSoonDays', 'sellSoonDays', 'coldChainMin', 'coldChainMax');

-- ── M02 catalogs ───────────────────────────────────────────────────────────

-- §5.2 Top-level groups of produce.
CREATE TABLE crop_category (
    id BIGSERIAL PRIMARY KEY,
    category_code VARCHAR(30) NOT NULL UNIQUE,
    category_name VARCHAR(150) NOT NULL UNIQUE,
    description TEXT,
    default_storage_type VARCHAR(20) CHECK (default_storage_type IN ('AMBIENT', 'COOL', 'COLD_CHAIN', 'DRY')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO crop_category (category_code, category_name, default_storage_type) VALUES
    ('FRUIT', 'Trái cây tươi', 'COOL'),
    ('VEGETABLE', 'Rau củ quả', 'COOL'),
    ('GRAIN', 'Lương thực – Ngũ cốc', 'DRY'),
    ('INDUSTRIAL_CROP', 'Cây công nghiệp', 'DRY'),
    ('OTHER', 'Khác', 'AMBIENT');

-- §5.8 Units of measure with conversion to the base unit of their group.
CREATE TABLE measurement_unit (
    id BIGSERIAL PRIMARY KEY,
    unit_code VARCHAR(30) NOT NULL UNIQUE,
    unit_name VARCHAR(100) NOT NULL,
    symbol VARCHAR(20) NOT NULL,
    unit_category VARCHAR(20) NOT NULL
        CHECK (unit_category IN ('QUANTITY_WEIGHT', 'PRICE_UNIT', 'AREA_UNIT', 'CURRENCY', 'QUALITY_METRIC', 'PACKAGING_UNIT')),
    conversion_factor NUMERIC(18, 6) NOT NULL DEFAULT 1 CHECK (conversion_factor > 0),
    decimal_precision SMALLINT NOT NULL DEFAULT 2 CHECK (decimal_precision BETWEEN 0 AND 6),
    min_quantity_step NUMERIC(12, 4) DEFAULT 1,
    is_base_unit BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);
-- At most one base unit per group.
CREATE UNIQUE INDEX measurement_unit_one_base ON measurement_unit (unit_category) WHERE is_base_unit;

INSERT INTO measurement_unit (unit_code, unit_name, symbol, unit_category, conversion_factor, decimal_precision, is_base_unit) VALUES
    ('KG', 'Kilogram', 'kg', 'QUANTITY_WEIGHT', 1, 2, TRUE),
    ('TA', 'Tạ', 'tạ', 'QUANTITY_WEIGHT', 100, 2, FALSE),
    ('TAN', 'Tấn', 'tấn', 'QUANTITY_WEIGHT', 1000, 3, FALSE),
    ('HA', 'Hecta', 'ha', 'AREA_UNIT', 1, 4, TRUE),
    ('M2', 'Mét vuông', 'm²', 'AREA_UNIT', 0.0001, 0, FALSE),
    ('VND', 'Đồng Việt Nam', 'VND', 'CURRENCY', 1, 0, TRUE),
    ('VND_PER_KG', 'Đồng / kg', 'VND/kg', 'PRICE_UNIT', 1, 0, TRUE),
    ('BRIX', 'Độ Brix', '°Brix', 'QUALITY_METRIC', 1, 1, FALSE),
    ('PERCENT', 'Phần trăm', '%', 'QUALITY_METRIC', 1, 2, TRUE),
    ('GRAM_PER_FRUIT', 'Gam / quả', 'g/quả', 'QUALITY_METRIC', 1, 0, FALSE),
    ('CELSIUS', 'Độ C', '°C', 'QUALITY_METRIC', 1, 1, FALSE),
    ('CARTON', 'Thùng carton', 'thùng', 'PACKAGING_UNIT', 1, 0, TRUE),
    ('CRATE', 'Sọt', 'sọt', 'PACKAGING_UNIT', 1, 0, FALSE);

-- §5.3 CROP_TYPE: the existing product table gets its catalog links.
ALTER TABLE product DROP COLUMN cold_chain;
ALTER TABLE product ADD CONSTRAINT product_category_fk FOREIGN KEY (category) REFERENCES crop_category (category_code);
ALTER TABLE product ADD COLUMN default_unit_id BIGINT REFERENCES measurement_unit (id);
ALTER TABLE product ADD COLUMN scientific_name VARCHAR(150);
ALTER TABLE product ADD COLUMN default_season VARCHAR(50);
ALTER TABLE product ADD COLUMN shelf_life_days SMALLINT CHECK (shelf_life_days > 0);
UPDATE product SET default_unit_id = (SELECT id FROM measurement_unit WHERE unit_code = 'KG');
UPDATE product SET scientific_name = 'Hylocereus undatus', default_season = 'QUANH_NAM' WHERE name = 'Dragon fruit';
UPDATE product SET scientific_name = 'Mangifera indica', default_season = 'DONG_XUAN' WHERE name = 'Mango';
UPDATE product SET scientific_name = 'Citrus maxima', default_season = 'QUANH_NAM' WHERE name = 'Pomelo';
UPDATE product SET scientific_name = 'Persea americana' WHERE name = 'Avocado';
UPDATE product SET scientific_name = 'Durio zibethinus' WHERE name = 'Durian';

-- §5.4 Varieties of a crop type.
CREATE TABLE variety (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES product (id),
    variety_name VARCHAR(150) NOT NULL,
    origin_region VARCHAR(150),
    typical_growth_days SMALLINT CHECK (typical_growth_days > 0),
    characteristics TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (product_id, variety_name)
);

INSERT INTO variety (product_id, variety_name, origin_region, typical_growth_days)
SELECT p.id, v.variety_name, v.origin_region, v.days
FROM (VALUES
    ('Dragon fruit', 'Ruột trắng', 'Bình Thuận', 30),
    ('Dragon fruit', 'Ruột đỏ', 'Bình Thuận', 32),
    ('Mango', 'Cát Hòa Lộc', 'Tiền Giang', 110),
    ('Mango', 'Cát Chu', 'Đồng Tháp', 100),
    ('Mango', 'Keo', 'Khánh Hòa', 100),
    ('Pomelo', 'Da xanh', 'Bến Tre', 200),
    ('Pomelo', 'Năm Roi', 'Vĩnh Long', 200),
    ('Avocado', '034', 'Lâm Đồng', 180),
    ('Avocado', 'Booth', 'Đắk Lắk', 180),
    ('Durian', 'Ri6', 'Tiền Giang', 110),
    ('Durian', 'Monthong', 'Đồng Nai', 120)
) AS v (product_name, variety_name, origin_region, days)
JOIN product p ON p.name = v.product_name;

-- §5.6 Quality standards and certifications.
CREATE TABLE quality_standard (
    id BIGSERIAL PRIMARY KEY,
    standard_code VARCHAR(30) NOT NULL UNIQUE,
    standard_name VARCHAR(100) NOT NULL UNIQUE,
    issuing_authority VARCHAR(200),
    standard_scope VARCHAR(20) NOT NULL DEFAULT 'BOTH' CHECK (standard_scope IN ('PRODUCTION_AREA', 'SUPPLY_LOT', 'BOTH')),
    requires_certificate_doc BOOLEAN NOT NULL DEFAULT TRUE,
    validity_months SMALLINT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO quality_standard (standard_code, standard_name, issuing_authority, standard_scope, validity_months) VALUES
    ('VIETGAP', 'VietGAP', 'Bộ Nông nghiệp và Môi trường', 'PRODUCTION_AREA', 24),
    ('GLOBALGAP', 'GlobalG.A.P.', 'FoodPLUS GmbH', 'PRODUCTION_AREA', 12),
    ('ORGANIC', 'Hữu cơ (TCVN 11041)', 'Tổ chức chứng nhận được chỉ định', 'BOTH', 12),
    ('OCOP', 'OCOP', 'UBND tỉnh', 'SUPPLY_LOT', 36),
    ('HACCP', 'HACCP', 'Tổ chức chứng nhận được công nhận', 'SUPPLY_LOT', 36);

CREATE TABLE product_standard (
    product_id BIGINT NOT NULL REFERENCES product (id),
    standard_id BIGINT NOT NULL REFERENCES quality_standard (id),
    PRIMARY KEY (product_id, standard_id)
);
INSERT INTO product_standard (product_id, standard_id)
SELECT p.id, s.id FROM product p CROSS JOIN quality_standard s WHERE s.standard_code IN ('VIETGAP', 'GLOBALGAP', 'ORGANIC');

-- §5.7 Quality grades per crop type; rank 1 is the best (matching checks sell rank <= buy rank).
CREATE TABLE quality_grade (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES product (id),
    grade_code VARCHAR(30) NOT NULL,
    grade_name VARCHAR(100) NOT NULL,
    grade_rank SMALLINT NOT NULL CHECK (grade_rank > 0),
    defect_tolerance_percent NUMERIC(5, 2) CHECK (defect_tolerance_percent BETWEEN 0 AND 100),
    size_weight_spec VARCHAR(200),
    criteria_summary TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (product_id, grade_code)
);

INSERT INTO quality_grade (product_id, grade_code, grade_name, grade_rank, defect_tolerance_percent)
SELECT p.id, g.code, g.name, g.rank, g.tolerance
FROM product p
CROSS JOIN (VALUES
    ('GRADE_1', 'Loại 1 (Xuất khẩu)', 1, 2.0),
    ('GRADE_2', 'Loại 2 (Nội địa chuẩn)', 2, 5.0),
    ('GRADE_3', 'Loại 3', 3, 10.0),
    ('OFF_GRADE', 'Hàng xô', 4, NULL)
) AS g (code, name, rank, tolerance);

-- §5.5 Quality attributes declared on a lot (B2) and checked at acceptance (B7).
CREATE TABLE quality_attribute (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES product (id),
    unit_id BIGINT REFERENCES measurement_unit (id),
    attribute_name VARCHAR(100) NOT NULL,
    value_type VARCHAR(10) NOT NULL DEFAULT 'TEXT' CHECK (value_type IN ('NUMBER', 'RANGE', 'PERCENT', 'TEXT', 'BOOLEAN')),
    min_allowed_value NUMERIC(12, 3),
    max_allowed_value NUMERIC(12, 3),
    is_required BOOLEAN NOT NULL DEFAULT FALSE,
    evaluation_method VARCHAR(255),
    UNIQUE (product_id, attribute_name),
    CHECK (max_allowed_value IS NULL OR min_allowed_value IS NULL OR max_allowed_value >= min_allowed_value)
);

INSERT INTO quality_attribute (product_id, unit_id, attribute_name, value_type, min_allowed_value, max_allowed_value, is_required, evaluation_method)
SELECT p.id, u.id, a.name, a.value_type, a.min_value, a.max_value, a.required, a.method
FROM product p
CROSS JOIN (VALUES
    ('Trọng lượng trung bình', 'GRAM_PER_FRUIT', 'NUMBER', 50, 3000, TRUE, 'Cân ngẫu nhiên 20 quả'),
    ('Tỷ lệ quả dập / lỗi', 'PERCENT', 'PERCENT', 0, 100, TRUE, 'Đếm trên mẫu 100 quả'),
    ('Độ ngọt', 'BRIX', 'NUMBER', 0, 30, FALSE, 'Khúc xạ kế')
) AS a (name, unit_code, value_type, min_value, max_value, required, method)
JOIN measurement_unit u ON u.unit_code = a.unit_code
WHERE p.category = 'FRUIT';

-- §5.9 Delivery zones used by buyers' preferred regions, trade orders (B3.3) and transport plans (B5).
CREATE TABLE delivery_zone (
    id BIGSERIAL PRIMARY KEY,
    zone_code VARCHAR(30) NOT NULL UNIQUE,
    zone_name VARCHAR(150) NOT NULL UNIQUE,
    region_group VARCHAR(10) NOT NULL CHECK (region_group IN ('NORTH', 'CENTRAL', 'HIGHLANDS', 'SOUTH')),
    provinces TEXT NOT NULL,
    allowed_destination_zones TEXT,
    transit_lead_time_hours SMALLINT CHECK (transit_lead_time_hours > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

INSERT INTO delivery_zone (zone_code, zone_name, region_group, provinces, allowed_destination_zones, transit_lead_time_hours) VALUES
    ('DNB', 'Đông Nam Bộ', 'SOUTH', 'TP. Hồ Chí Minh, Đồng Nai, Tây Ninh', 'DNB,DBSCL,NAM_TRUNG_BO,TAY_NGUYEN', 6),
    ('DBSCL', 'Đồng bằng sông Cửu Long', 'SOUTH', 'Cần Thơ, Vĩnh Long, Đồng Tháp, An Giang, Cà Mau', 'DBSCL,DNB', 8),
    ('NAM_TRUNG_BO', 'Nam Trung Bộ', 'CENTRAL', 'Khánh Hòa, Lâm Đồng (Bình Thuận cũ)', 'NAM_TRUNG_BO,DNB,TAY_NGUYEN', 8),
    ('TAY_NGUYEN', 'Tây Nguyên', 'HIGHLANDS', 'Lâm Đồng, Đắk Lắk, Gia Lai', 'TAY_NGUYEN,DNB,NAM_TRUNG_BO', 10),
    ('DBSH', 'Đồng bằng sông Hồng', 'NORTH', 'Hà Nội, Hải Phòng, Hưng Yên, Bắc Ninh', 'DBSH', 30);

CREATE TABLE product_zone (
    product_id BIGINT NOT NULL REFERENCES product (id),
    zone_id BIGINT NOT NULL REFERENCES delivery_zone (id),
    PRIMARY KEY (product_id, zone_id)
);
INSERT INTO product_zone (product_id, zone_id)
SELECT p.id, z.id FROM product p JOIN delivery_zone z ON
    (p.name = 'Dragon fruit' AND z.zone_code IN ('NAM_TRUNG_BO', 'DBSCL')) OR
    (p.name = 'Mango' AND z.zone_code IN ('DBSCL', 'NAM_TRUNG_BO')) OR
    (p.name = 'Pomelo' AND z.zone_code = 'DBSCL') OR
    (p.name = 'Avocado' AND z.zone_code = 'TAY_NGUYEN') OR
    (p.name = 'Durian' AND z.zone_code IN ('DBSCL', 'DNB', 'TAY_NGUYEN'));
