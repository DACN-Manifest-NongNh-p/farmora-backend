-- Farmora local data: accounts, supplier and buyer profiles at every stage of verification, production areas,
-- declared documents, coordinator decisions and the history. Loaded by Flyway after the migrations when
-- db/seed is on spring.flyway.locations (the default for local work; leave it out in production).
--
-- Every account here also exists in Keycloak with the same id: keycloak/seed/test-users.json
-- (password Test@1234). Rows are inserted only when missing, so running this again changes nothing and
-- never overwrites what you changed through the app. To start over: docker compose down -v.
--
-- Names of people and businesses are invented; places, crops, varieties and number formats are real
-- (CCCD: province code + century/sex digit + birth year + 6 digits; tax codes by province prefix).

-- ── Accounts (copies of the Keycloak accounts) ────────────────────────────

INSERT INTO app_user (keycloak_id, username, email, phone, first_name, last_name, email_verified, account_type, roles,
                      enabled, registered_at, first_seen_at, last_seen_at, synced_at)
VALUES
    ('f0a7a000-0000-4000-8000-000000000001', 'admin.quan', 'quan.admin@farmora.local', '0902000001', 'Quân', 'Trần', TRUE, NULL, 'ADMIN', TRUE, '2026-08-01 08:00+07', '2026-08-01 08:05+07', '2026-12-11 17:20+07', now()),
    ('f0a7a000-0000-4000-8000-000000000002', 'coord.ha', 'ha.coord@farmora.local', '0902000002', 'Hà', 'Nguyễn', TRUE, NULL, 'COORDINATOR', TRUE, '2026-08-01 08:10+07', '2026-08-01 08:30+07', '2026-12-12 08:45+07', now()),
    ('f0a7a000-0000-4000-8000-000000000003', 'coord.khoa', 'khoa.coord@farmora.local', '0902000003', 'Khoa', 'Lê', TRUE, NULL, 'COORDINATOR', TRUE, '2026-08-01 08:12+07', '2026-08-02 09:00+07', '2026-12-11 16:10+07', now()),
    ('f0a7a000-0000-4000-8000-000000000012', 'ncc.nguyenvantam', 'tam.nguyenvan@gmail.test', '0918235476', 'Tám', 'Nguyễn Văn', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-09-28 19:42+07', '2026-09-28 19:45+07', '2026-12-10 06:30+07', now()),
    ('f0a7a000-0000-4000-8000-000000000013', 'ncc.xoaibahung', 'xoaibahung.caolanh@gmail.test', '0939441208', 'Hùng', 'Trần Văn', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-12-05 20:11+07', '2026-12-05 20:13+07', '2026-12-09 21:02+07', now()),
    ('f0a7a000-0000-4000-8000-000000000014', 'ncc.htxhamminh', 'htx.thanhlonghamminh@gmail.test', '0913726094', 'Lợi', 'Phạm Văn', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-09-10 08:20+07', '2026-09-10 08:22+07', '2026-12-08 14:15+07', now()),
    ('f0a7a000-0000-4000-8000-000000000015', 'ncc.xanhkrongpac', 'lienhe@nongsanxanhkp.vn.test', '0905618342', 'Hạnh', 'Y Niê', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-12-08 10:05+07', '2026-12-08 10:06+07', '2026-12-11 15:40+07', now()),
    ('f0a7a000-0000-4000-8000-000000000016', 'ncc.lethimydung', 'mydung.mocay@gmail.test', '0987320516', 'Dung', 'Lê Thị Mỹ', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-11-08 18:30+07', '2026-11-08 18:31+07', '2026-11-16 07:12+07', now()),
    ('f0a7a000-0000-4000-8000-000000000017', 'ncc.vuonlongkhanh', 'saurieng.longkhanh@gmail.test', '0976154820', 'Thắng', 'Đỗ Đức', TRUE, 'SUPPLIER', 'SUPPLIER', TRUE, '2026-12-11 21:15+07', '2026-12-11 21:16+07', '2026-12-11 21:40+07', now()),
    ('f0a7a000-0000-4000-8000-000000000018', 'mua.phuongnamviet', 'thumua@phuongnamviet.vn.test', '02838621456', 'Ngọc', 'Võ Thị Bích', TRUE, 'BUYER', 'BUYER', TRUE, '2026-10-12 09:00+07', '2026-10-12 09:02+07', '2026-12-11 10:25+07', now()),
    ('f0a7a000-0000-4000-8000-000000000019', 'mua.cuulongvang', 'purchasing@cuulongvang.vn.test', '02923817740', 'Khang', 'Huỳnh Minh', TRUE, 'BUYER', 'BUYER', TRUE, '2026-12-04 14:30+07', '2026-12-04 14:31+07', '2026-12-09 16:50+07', now()),
    ('f0a7a000-0000-4000-8000-000000000020', 'mua.bepmoc', 'bep@bepmoc.vn.test', '02437366209', 'Thu', 'Nguyễn Hoài', TRUE, 'BUYER', 'BUYER', TRUE, '2026-11-20 11:00+07', '2026-11-20 11:02+07', '2026-11-27 09:18+07', now()),
    ('f0a7a000-0000-4000-8000-000000000021', 'mua.minhchau', 'taphoaminhchau@gmail.test', '0934806217', 'Châu', 'Lý Minh', TRUE, 'BUYER', 'BUYER', TRUE, '2026-12-10 19:45+07', '2026-12-10 19:46+07', '2026-12-11 20:05+07', now())
ON CONFLICT (keycloak_id) DO NOTHING;

INSERT INTO coordinator (user_id)
VALUES ('f0a7a000-0000-4000-8000-000000000002'), ('f0a7a000-0000-4000-8000-000000000003')
ON CONFLICT DO NOTHING;

-- ── Catalog: more of the varieties grown and traded in Viet Nam ───────────

INSERT INTO variety (product_id, variety_name, origin_region, typical_growth_days, characteristics)
SELECT p.id, v.name, v.region, v.days, v.notes
FROM (VALUES
    ('Longan', 'Xuồng cơm vàng', 'Vĩnh Long', 150, 'Cùi dày, màu vàng, giòn ngọt; chủ yếu ở Chợ Lách và các cù lao ven sông Tiền'),
    ('Lychee', 'Thiều Thanh Hà', 'Hải Phòng', 110, 'Quả to, vỏ đỏ, hạt nhỏ; chín tháng 6; xuất khẩu Nhật Bản, Mỹ, EU'),
    ('Rambutan', 'Java', 'Vĩnh Long', 120, 'Cùi tróc, ngọt, vỏ đỏ râu xanh; mùa chính tháng 5–8'),
    ('Mangosteen', 'Lái Thiêu', 'Ho Chi Minh City', 150, 'Vỏ tím, múi trắng, chua ngọt; mùa tháng 5–7'),
    ('Banana', 'Cavendish (Grand Naine)', 'Lâm Đồng', 300, 'Chuẩn xuất khẩu Trung Quốc, Nhật Bản, Hàn Quốc; trồng tập trung quy mô lớn'),
    ('Pineapple', 'Queen (Tắc Cậu)', 'An Giang', 540, 'Trái nhỏ, thịt vàng thơm; trồng trên đất phèn U Minh Thượng, Tắc Cậu'),
    ('Durian', 'Musang King', 'Đắk Lắk', 120, 'Cơm vàng đậm, vị đắng nhẹ; giá cao, trồng ghép trên gốc bản địa')
) AS v(product, name, region, days, notes)
JOIN product p ON p.name = v.product
WHERE NOT EXISTS (SELECT 1 FROM variety x WHERE x.product_id = p.id AND x.variety_name = v.name);

-- ── Suppliers ─────────────────────────────────────────────────────────────
-- 12 Nguyễn Văn Tám: individual farmer, durian Ri6, identity and area verified (can sell).
-- 13 HKD Vườn xoài Ba Hùng: household business, mango, under review (coord.ha).
-- 14 HTX Thanh long Hàm Minh: cooperative, verified; one area verified, one sent back (lease expired).
-- 15 Công ty TNHH Nông sản Xanh Krông Pắc: enterprise, avocado, waiting in the queue.
-- 16 Lê Thị Mỹ Dung: individual farmer, pomelo, rejected (ID details do not match).
-- 17 Đỗ Đức Thắng: individual farmer, still filling in the profile.

INSERT INTO supplier (user_id, supplier_type, legal_name, address, contact_name, contact_phone, contact_email, representative,
                      tax_code, business_reg_no, identity_doc_no, identity_status, review_round, submitted_at,
                      assigned_coordinator_id, assigned_at, verified_at, verification_note, created_at, updated_at)
VALUES
    ('f0a7a000-0000-4000-8000-000000000012', 'INDIVIDUAL_FARMER', 'Nguyễn Văn Tám', 'Ấp Mỹ Thuận, xã Ngũ Hiệp, tỉnh Đồng Tháp',
     'Nguyễn Văn Tám', '0918235476', 'tam.nguyenvan@gmail.test', NULL, NULL, NULL, '082075004517',
     'VERIFIED', 1, '2026-10-02 20:15+07', NULL, NULL, '2026-10-06 10:40+07', NULL, '2026-09-28 19:50+07', '2026-10-06 10:40+07'),
    ('f0a7a000-0000-4000-8000-000000000013', 'HOUSEHOLD_BUSINESS', 'Hộ kinh doanh Vườn xoài Ba Hùng', 'Ấp 3, xã Mỹ Xương, tỉnh Đồng Tháp',
     'Trần Văn Hùng', '0939441208', 'xoaibahung.caolanh@gmail.test', 'Trần Văn Hùng', NULL, '51G8004215', '087068003921',
     'UNDER_REVIEW', 1, '2026-12-09 21:00+07', 'f0a7a000-0000-4000-8000-000000000002', '2026-12-10 08:35+07', NULL, NULL, '2026-12-05 20:20+07', '2026-12-10 08:35+07'),
    ('f0a7a000-0000-4000-8000-000000000014', 'COOPERATIVE', 'Hợp tác xã Nông nghiệp Thanh long Hàm Minh', 'Thôn 2, xã Hàm Minh, tỉnh Lâm Đồng',
     'Phạm Văn Lợi', '0913726094', 'htx.thanhlonghamminh@gmail.test', 'Phạm Văn Lợi', '3401187654', '3401187654', '060072009834',
     'VERIFIED', 1, '2026-09-15 09:30+07', NULL, NULL, '2026-09-20 15:05+07', NULL, '2026-09-10 08:30+07', '2026-09-20 15:05+07'),
    ('f0a7a000-0000-4000-8000-000000000015', 'ENTERPRISE', 'Công ty TNHH Nông sản Xanh Krông Pắc', 'Số 85 đường Giải Phóng, xã Krông Pắc, tỉnh Đắk Lắk',
     'Y Niê Hạnh', '0905618342', 'lienhe@nongsanxanhkp.vn.test', 'Lê Quang Hiếu', '6001784523', '6001784523', '066081002714',
     'PENDING_VERIFICATION', 1, '2026-12-11 15:35+07', NULL, NULL, NULL, NULL, '2026-12-08 10:10+07', '2026-12-11 15:35+07'),
    ('f0a7a000-0000-4000-8000-000000000016', 'INDIVIDUAL_FARMER', 'Lê Thị Mỹ Dung', 'Ấp Tân Bình, xã Mỏ Cày, tỉnh Vĩnh Long',
     'Lê Thị Mỹ Dung', '0987320516', 'mydung.mocay@gmail.test', NULL, NULL, NULL, '083186007265',
     'REJECTED', 1, '2026-11-09 19:10+07', NULL, NULL, NULL,
     'Số CCCD khai báo không khớp với họ tên và ngày sinh trên thẻ. Vui lòng kiểm tra lại thông tin CCCD rồi nộp hồ sơ mới.',
     '2026-11-08 18:35+07', '2026-11-15 10:20+07'),
    ('f0a7a000-0000-4000-8000-000000000017', 'INDIVIDUAL_FARMER', 'Đỗ Đức Thắng', 'Tổ 6, khu phố Suối Chồn, phường Bảo Vinh, tỉnh Đồng Nai',
     'Đỗ Đức Thắng', '0976154820', 'saurieng.longkhanh@gmail.test', NULL, NULL, NULL, '075079011384',
     'NOT_SUBMITTED', 0, NULL, NULL, NULL, NULL, NULL, '2026-12-11 21:20+07', '2026-12-11 21:38+07')
ON CONFLICT (user_id) DO NOTHING;

-- ── Production areas ──────────────────────────────────────────────────────

INSERT INTO production_area (id, area_code, supplier_id, area_name, province, ward, detail_address, location_source, place_ref,
                             latitude, longitude, total_area_ha, ownership_type, puc, puc_verified, location_confirmed,
                             area_status, review_round, submitted_at, assigned_coordinator_id, assigned_at, verified_at,
                             verification_note, inspection_requested, inspection_requested_at, inspection_result,
                             inspection_recorded_at, created_at, updated_at)
VALUES
    ('5eed0a00-0000-4000-8000-000000000101', 'PA-2026-900101', 'f0a7a000-0000-4000-8000-000000000012',
     'Vườn sầu riêng Ri6 ấp Mỹ Thuận', 'Dong Thap', 'Xã Ngũ Hiệp', 'Ấp Mỹ Thuận, xã Ngũ Hiệp, tỉnh Đồng Tháp', 'SUGGESTION', 'seed:ngu-hiep-my-thuan',
     10.372140, 106.104310, 2.4000, 'OWNED', 'VN-TGOR-0112', TRUE, TRUE,
     'VERIFIED', 1, '2026-10-02 20:15+07', NULL, NULL, '2026-10-08 16:20+07', NULL,
     TRUE, '2026-10-06 10:45+07', 'Vườn 2,4 ha, cây 8–9 năm tuổi, đang ra hoa; ranh giới khớp sổ đỏ; nhật ký VietGAP ghi đủ đến tháng 9/2026.', '2026-10-08 09:30+07',
     '2026-09-29 07:10+07', '2026-10-08 16:20+07'),
    ('5eed0a00-0000-4000-8000-000000000102', 'PA-2026-900102', 'f0a7a000-0000-4000-8000-000000000013',
     'Vườn xoài Cát Chu Mỹ Xương', 'Dong Thap', 'Xã Mỹ Xương', 'Ấp 3, xã Mỹ Xương (bờ kênh Ba Răng), tỉnh Đồng Tháp', 'MANUAL', NULL,
     NULL, NULL, 3.5000, 'OWNED', NULL, FALSE, FALSE,
     'PENDING_VERIFICATION', 1, '2026-12-09 21:00+07', NULL, NULL, NULL, NULL,
     FALSE, NULL, NULL, NULL, '2026-12-06 19:30+07', '2026-12-09 21:00+07'),
    ('5eed0a00-0000-4000-8000-000000000103', 'PA-2026-900103', 'f0a7a000-0000-4000-8000-000000000014',
     'Cánh đồng thanh long VietGAP Hàm Minh', 'Lam Dong', 'Xã Hàm Minh', 'Thôn 2 và thôn 3, xã Hàm Minh, tỉnh Lâm Đồng', 'SUGGESTION', 'seed:ham-minh-thon-2',
     10.869520, 107.981240, 18.5000, 'COOPERATIVE_MANAGED', 'VN-BTOR-0035', TRUE, TRUE,
     'VERIFIED', 1, '2026-09-21 08:10+07', NULL, NULL, '2026-09-24 11:00+07', NULL,
     FALSE, NULL, NULL, NULL, '2026-09-12 14:00+07', '2026-09-24 11:00+07'),
    ('5eed0a00-0000-4000-8000-000000000104', 'PA-2026-900104', 'f0a7a000-0000-4000-8000-000000000014',
     'Khu đất thuê Hàm Kiệm', 'Lam Dong', 'Xã Hàm Kiệm', 'Thôn Ninh Thuận, xã Hàm Kiệm, tỉnh Lâm Đồng', 'MANUAL', NULL,
     NULL, NULL, 6.0000, 'LEASED', NULL, FALSE, FALSE,
     'NEEDS_ADDITIONAL_INFORMATION', 1, '2026-11-25 09:00+07', NULL, NULL, NULL,
     'Hợp đồng thuê đất số 12/2021/HĐTĐ đã hết hạn ngày 30/06/2026. Vui lòng cung cấp phụ lục gia hạn hoặc hợp đồng thuê mới.',
     FALSE, NULL, NULL, NULL, '2026-11-20 10:30+07', '2026-11-28 14:10+07'),
    ('5eed0a00-0000-4000-8000-000000000105', 'PA-2026-900105', 'f0a7a000-0000-4000-8000-000000000015',
     'Vùng bơ Booth liên kết Ea Kly', 'Dak Lak', 'Xã Ea Kly', 'Buôn Ea Kly, xã Ea Kly, tỉnh Đắk Lắk', 'SUGGESTION', 'seed:ea-kly-buon',
     12.737810, 108.315540, 9.2000, 'CONTRACT_FARMING', NULL, FALSE, FALSE,
     'PENDING_VERIFICATION', 1, '2026-12-11 15:35+07', NULL, NULL, NULL, NULL,
     FALSE, NULL, NULL, NULL, '2026-12-09 09:00+07', '2026-12-11 15:35+07'),
    ('5eed0a00-0000-4000-8000-000000000106', 'PA-2026-900106', 'f0a7a000-0000-4000-8000-000000000016',
     'Vườn bưởi da xanh Tân Bình', 'Vinh Long', 'Xã Mỏ Cày', 'Ấp Tân Bình, xã Mỏ Cày, tỉnh Vĩnh Long', 'MANUAL', NULL,
     NULL, NULL, 1.8000, 'OWNED', NULL, FALSE, FALSE,
     'REJECTED', 1, '2026-11-09 19:10+07', NULL, NULL, NULL,
     'Hồ sơ chủ thể bị từ chối nên vùng trồng chưa thể xác minh. Nộp lại cùng hồ sơ chủ thể.',
     FALSE, NULL, NULL, NULL, '2026-11-08 19:00+07', '2026-11-15 10:25+07')
ON CONFLICT (id) DO NOTHING;

INSERT INTO production_area_crop (production_area_id, crop_no, variety_id, cultivation_area_ha, cultivation_method, season,
                                  planting_date, harvest_date, expected_yield_kg)
SELECT c.area::uuid, c.no, v.id, c.ha, c.method, c.season, c.planting::date, c.harvest::date, c.yield
FROM (VALUES
    ('5eed0a00-0000-4000-8000-000000000101', 1, 'Durian', 'Ri6', 2.2000, 'VIETGAP', 'MUA_KHO', '2017-06-15', '2027-05-20', 33000),
    ('5eed0a00-0000-4000-8000-000000000102', 1, 'Mango', 'Cát Chu', 3.5000, 'CONVENTIONAL', 'MUA_KHO', '2012-07-01', '2027-04-10', 42000),
    ('5eed0a00-0000-4000-8000-000000000103', 1, 'Dragon fruit', 'Ruột đỏ', 12.0000, 'VIETGAP', 'QUANH_NAM', '2016-05-01', '2027-01-15', 300000),
    ('5eed0a00-0000-4000-8000-000000000103', 2, 'Dragon fruit', 'Ruột trắng', 6.0000, 'VIETGAP', 'QUANH_NAM', '2015-05-01', '2027-01-15', 180000),
    ('5eed0a00-0000-4000-8000-000000000104', 1, 'Dragon fruit', 'Ruột trắng', 5.5000, 'CONVENTIONAL', 'QUANH_NAM', '2021-08-01', '2027-02-20', 140000),
    ('5eed0a00-0000-4000-8000-000000000105', 1, 'Avocado', 'Booth', 7.0000, 'GLOBALGAP', 'MUA_MUA', '2018-06-01', '2027-08-15', 84000),
    ('5eed0a00-0000-4000-8000-000000000105', 2, 'Avocado', '034', 2.0000, 'CONVENTIONAL', 'MUA_MUA', '2020-06-01', '2027-07-20', 26000),
    ('5eed0a00-0000-4000-8000-000000000106', 1, 'Pomelo', 'Da xanh', 1.8000, 'CONVENTIONAL', 'QUANH_NAM', '2018-03-01', '2027-08-01', 36000)
) AS c(area, no, product, variety, ha, method, season, planting, harvest, yield)
JOIN product p ON p.name = c.product
JOIN variety v ON v.product_id = p.id AND v.variety_name = c.variety
ON CONFLICT (production_area_id, crop_no) DO NOTHING;

-- ── Declared documents (supplier identity and areas) ──────────────────────

INSERT INTO verification_document (id, supplier_id, production_area_id, document_type, details, uploaded_at, doc_status,
                                   reviewed_by, reviewed_at, review_note)
VALUES
    -- 12 Nguyễn Văn Tám
    ('5eed0d00-0000-4000-8000-000000000201', 'f0a7a000-0000-4000-8000-000000000012', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1975-04-18", "issueDate": "2021-07-09", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2035-04-18"}',
     '2026-10-02 20:05+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000002', '2026-10-06 10:30+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000202', NULL, '5eed0a00-0000-4000-8000-000000000101', 'LAND_USE_PROOF',
     '{"documentNo": "CS 04512", "holderName": "Nguyễn Văn Tám"}',
     '2026-10-02 20:08+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000002', '2026-10-08 16:10+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000203', NULL, '5eed0a00-0000-4000-8000-000000000101', 'PRODUCTION_STANDARD_CERT',
     '{"certificateNo": "VietGAP-TT-12-0398", "certifiedBy": "Tổ chức chứng nhận VietGAP được Bộ Nông nghiệp và Môi trường chỉ định", "validUntil": "2027-03-14"}',
     '2026-10-02 20:10+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000002', '2026-10-08 16:12+07', NULL),
    -- 13 HKD Vườn xoài Ba Hùng
    ('5eed0d00-0000-4000-8000-000000000204', 'f0a7a000-0000-4000-8000-000000000013', NULL, 'HOUSEHOLD_BUSINESS_CERT',
     '{"issuedBy": "UBND xã Mỹ Xương", "firstIssueDate": "2019-03-12", "businessLines": "Trồng xoài và cây ăn quả; mua bán trái cây tươi", "capital": "300.000.000"}',
     '2026-12-09 20:50+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000205', 'f0a7a000-0000-4000-8000-000000000013', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1968-09-02", "issueDate": "2021-05-20", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2028-09-02"}',
     '2026-12-09 20:52+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000206', NULL, '5eed0a00-0000-4000-8000-000000000102', 'LAND_USE_PROOF',
     '{"documentNo": "BX 128734", "holderName": "Trần Văn Hùng"}',
     '2026-12-09 20:55+07', 'PENDING', NULL, NULL, NULL),
    -- 14 HTX Thanh long Hàm Minh
    ('5eed0d00-0000-4000-8000-000000000207', 'f0a7a000-0000-4000-8000-000000000014', NULL, 'COOPERATIVE_CERT',
     '{"issuedBy": "Sở Kế hoạch và Đầu tư tỉnh Bình Thuận", "firstIssueDate": "2017-08-15", "businessLines": "Trồng, thu mua, sơ chế và tiêu thụ thanh long; cung ứng vật tư nông nghiệp cho thành viên", "charterCapital": "2.500.000.000", "memberCount": "46"}',
     '2026-09-15 09:20+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-09-20 14:50+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000208', 'f0a7a000-0000-4000-8000-000000000014', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1972-11-23", "issueDate": "2022-02-14", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2032-11-23"}',
     '2026-09-15 09:22+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-09-20 14:52+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000209', NULL, '5eed0a00-0000-4000-8000-000000000103', 'LAND_USE_PROOF',
     '{"documentNo": "07/2024/XN-HTX", "holderName": "HTX Nông nghiệp Thanh long Hàm Minh"}',
     '2026-09-21 08:00+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-09-24 10:40+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000210', NULL, '5eed0a00-0000-4000-8000-000000000103', 'PRODUCTION_STANDARD_CERT',
     '{"certificateNo": "VG-BT-0421-2025", "certifiedBy": "Tổ chức chứng nhận VietGAP được Bộ Nông nghiệp và Môi trường chỉ định", "validUntil": "2027-08-30"}',
     '2026-09-21 08:02+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-09-24 10:42+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000211', NULL, '5eed0a00-0000-4000-8000-000000000104', 'LAND_USE_PROOF',
     '{"documentNo": "12/2021/HĐTĐ", "holderName": "Nguyễn Thị Sáu", "validUntil": "2026-06-30"}',
     '2026-11-25 08:55+07', 'NEEDS_REPLACEMENT', 'f0a7a000-0000-4000-8000-000000000003', '2026-11-28 14:05+07',
     'Hợp đồng đã hết hạn ngày 30/06/2026. Cần phụ lục gia hạn hoặc hợp đồng thuê mới.'),
    -- 15 Công ty TNHH Nông sản Xanh Krông Pắc
    ('5eed0d00-0000-4000-8000-000000000212', 'f0a7a000-0000-4000-8000-000000000015', NULL, 'BUSINESS_REGISTRATION_CERT',
     '{"enterpriseType": "MULTI_LLC", "issuedBy": "Sở Kế hoạch và Đầu tư tỉnh Đắk Lắk", "firstIssueDate": "2020-11-03", "charterCapital": "5.000.000.000"}',
     '2026-12-11 15:20+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000213', 'f0a7a000-0000-4000-8000-000000000015', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1981-01-30", "issueDate": "2021-09-17", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2041-01-30"}',
     '2026-12-11 15:22+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000214', NULL, '5eed0a00-0000-4000-8000-000000000105', 'LAND_USE_PROOF',
     '{"documentNo": "LK-2023/015", "holderName": "Hộ ông Y Bhin Êban", "validUntil": "2028-12-31"}',
     '2026-12-11 15:28+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000215', NULL, '5eed0a00-0000-4000-8000-000000000105', 'PRODUCTION_STANDARD_CERT',
     '{"certificateNo": "GGN 4063061982045", "certifiedBy": "Tổ chức chứng nhận được GLOBALG.A.P. công nhận", "validUntil": "2027-05-20"}',
     '2026-12-11 15:30+07', 'PENDING', NULL, NULL, NULL),
    -- 16 Lê Thị Mỹ Dung
    ('5eed0d00-0000-4000-8000-000000000216', 'f0a7a000-0000-4000-8000-000000000016', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1984-12-05", "issueDate": "2025-01-10", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2044-12-05"}',
     '2026-11-09 19:00+07', 'REJECTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-11-15 10:15+07',
     'Ngày sinh khai báo (05/12/1984) không khớp với năm sinh trong số CCCD.'),
    ('5eed0d00-0000-4000-8000-000000000217', NULL, '5eed0a00-0000-4000-8000-000000000106', 'LAND_USE_PROOF',
     '{"documentNo": "CH 03219", "holderName": "Lê Văn Bảy"}',
     '2026-11-09 19:05+07', 'PENDING', NULL, NULL, NULL),
    -- 17 Đỗ Đức Thắng (draft)
    ('5eed0d00-0000-4000-8000-000000000218', 'f0a7a000-0000-4000-8000-000000000017', NULL, 'IDENTITY_CARD',
     '{"dateOfBirth": "1979-07-14", "issueDate": "2022-03-02", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội"}',
     '2026-12-11 21:36+07', 'PENDING', NULL, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- ── Coordinator decisions (supplier identity and areas) ───────────────────

INSERT INTO verification_record (id, supplier_id, production_area_id, review_round, coordinator_id, decision, reason_or_request,
                                 requested_document_types, decided_at, field_inspected, inspection_result, puc_checked,
                                 location_confirmed)
VALUES
    ('5eed0e00-0000-4000-8000-000000000301', 'f0a7a000-0000-4000-8000-000000000012', NULL, 1, 'f0a7a000-0000-4000-8000-000000000002',
     'VERIFIED', NULL, NULL, '2026-10-06 10:40+07', FALSE, NULL, FALSE, FALSE),
    ('5eed0e00-0000-4000-8000-000000000302', NULL, '5eed0a00-0000-4000-8000-000000000101', 1, 'f0a7a000-0000-4000-8000-000000000002',
     'VERIFIED', NULL, NULL, '2026-10-08 16:20+07', TRUE,
     'Vườn 2,4 ha, cây 8–9 năm tuổi, đang ra hoa; ranh giới khớp sổ đỏ; nhật ký VietGAP ghi đủ đến tháng 9/2026.', TRUE, TRUE),
    ('5eed0e00-0000-4000-8000-000000000303', 'f0a7a000-0000-4000-8000-000000000014', NULL, 1, 'f0a7a000-0000-4000-8000-000000000003',
     'VERIFIED', NULL, NULL, '2026-09-20 15:05+07', FALSE, NULL, FALSE, FALSE),
    ('5eed0e00-0000-4000-8000-000000000304', NULL, '5eed0a00-0000-4000-8000-000000000103', 1, 'f0a7a000-0000-4000-8000-000000000003',
     'VERIFIED', NULL, NULL, '2026-09-24 11:00+07', FALSE, NULL, TRUE, TRUE),
    ('5eed0e00-0000-4000-8000-000000000305', NULL, '5eed0a00-0000-4000-8000-000000000104', 1, 'f0a7a000-0000-4000-8000-000000000003',
     'NEEDS_ADDITIONAL_INFORMATION',
     'Hợp đồng thuê đất số 12/2021/HĐTĐ đã hết hạn ngày 30/06/2026. Vui lòng cung cấp phụ lục gia hạn hoặc hợp đồng thuê mới.',
     'LAND_USE_PROOF', '2026-11-28 14:10+07', FALSE, NULL, FALSE, FALSE),
    ('5eed0e00-0000-4000-8000-000000000306', 'f0a7a000-0000-4000-8000-000000000016', NULL, 1, 'f0a7a000-0000-4000-8000-000000000003',
     'REJECTED',
     'Số CCCD khai báo không khớp với họ tên và ngày sinh trên thẻ. Vui lòng kiểm tra lại thông tin CCCD rồi nộp hồ sơ mới.',
     NULL, '2026-11-15 10:20+07', FALSE, NULL, FALSE, FALSE),
    ('5eed0e00-0000-4000-8000-000000000307', NULL, '5eed0a00-0000-4000-8000-000000000106', 1, 'f0a7a000-0000-4000-8000-000000000003',
     'REJECTED', 'Hồ sơ chủ thể bị từ chối nên vùng trồng chưa thể xác minh. Nộp lại cùng hồ sơ chủ thể.',
     NULL, '2026-11-15 10:25+07', FALSE, NULL, FALSE, FALSE)
ON CONFLICT (id) DO NOTHING;

INSERT INTO verification_record_document (record_id, document_id)
VALUES
    ('5eed0e00-0000-4000-8000-000000000301', '5eed0d00-0000-4000-8000-000000000201'),
    ('5eed0e00-0000-4000-8000-000000000302', '5eed0d00-0000-4000-8000-000000000202'),
    ('5eed0e00-0000-4000-8000-000000000302', '5eed0d00-0000-4000-8000-000000000203'),
    ('5eed0e00-0000-4000-8000-000000000303', '5eed0d00-0000-4000-8000-000000000207'),
    ('5eed0e00-0000-4000-8000-000000000303', '5eed0d00-0000-4000-8000-000000000208'),
    ('5eed0e00-0000-4000-8000-000000000304', '5eed0d00-0000-4000-8000-000000000209'),
    ('5eed0e00-0000-4000-8000-000000000304', '5eed0d00-0000-4000-8000-000000000210'),
    ('5eed0e00-0000-4000-8000-000000000305', '5eed0d00-0000-4000-8000-000000000211'),
    ('5eed0e00-0000-4000-8000-000000000306', '5eed0d00-0000-4000-8000-000000000216')
ON CONFLICT DO NOTHING;

-- ── Buyers ────────────────────────────────────────────────────────────────
-- 18 CTCP Phân phối Nông sản Phương Nam Việt: distributor, verified.
-- 19 Công ty TNHH XNK Trái cây Cửu Long Vàng: exporter, business check passed, representative check in progress.
-- 20 Công ty TNHH Dịch vụ Ẩm thực Bếp Mộc: restaurant group, sent back (name on the registration differs).
-- 21 HKD Tạp hóa sạch Minh Châu: household shop, waiting in the queue.

INSERT INTO buyer (user_id, business_name, business_type, business_reg_no, tax_code, industry, business_description, website,
                   business_email, business_phone, country, province, ward, street_address, address_place_ref, rep_name,
                   rep_position, rep_email, rep_phone, rep_type, authorization_expiry_date, expected_purchase_volume,
                   procurement_frequency, verification_status, review_round, submitted_at, assigned_coordinator_id,
                   assigned_at, verified_at, verification_note, created_at, updated_at)
VALUES
    ('f0a7a000-0000-4000-8000-000000000018', 'Công ty Cổ phần Phân phối Nông sản Phương Nam Việt', 'DISTRIBUTOR', '0316745281', '0316745281',
     'Phân phối trái cây tươi', 'Thu mua trái cây tại vườn miền Tây, sơ chế, đóng gói và giao cho chuỗi siêu thị, cửa hàng tiện lợi khu vực TP. Hồ Chí Minh.',
     'https://phuongnamviet.example', 'thumua@phuongnamviet.vn.test', '02838621456', 'VN', 'Ho Chi Minh City', 'Phường Tân Định',
     '112 Trần Quang Khải, phường Tân Định, TP. Hồ Chí Minh', NULL, 'Võ Thị Bích Ngọc', 'Tổng Giám đốc', 'ngoc.vtb@phuongnamviet.vn.test',
     '0903817264', 'LEGAL_REPRESENTATIVE', NULL, '40 tấn/tháng', 'WEEKLY',
     'VERIFIED', 1, '2026-10-13 10:00+07', NULL, NULL, '2026-10-20 15:30+07', NULL, '2026-10-12 09:10+07', '2026-10-20 15:30+07'),
    ('f0a7a000-0000-4000-8000-000000000019', 'Công ty TNHH Xuất nhập khẩu Trái cây Cửu Long Vàng', 'EXPORTER', '1801692437', '1801692437',
     'Xuất khẩu trái cây tươi', 'Xuất khẩu sầu riêng, thanh long, xoài sang Trung Quốc và Hàn Quốc bằng container lạnh; có kho mát 800 m² tại Cần Thơ.',
     'https://cuulongvang.example', 'purchasing@cuulongvang.vn.test', '02923817740', 'VN', 'Can Tho', 'Phường Ninh Kiều',
     '45 Hai Bà Trưng, phường Ninh Kiều, TP. Cần Thơ', NULL, 'Huỳnh Minh Khang', 'Trưởng phòng Thu mua', 'khang.hm@cuulongvang.vn.test',
     '0939275481', 'AUTHORIZED_REPRESENTATIVE', NULL, '300 tấn/tháng', 'WEEKLY',
     'UNDER_REVIEW', 1, '2026-12-07 16:40+07', 'f0a7a000-0000-4000-8000-000000000002', '2026-12-08 09:15+07', NULL, NULL,
     '2026-12-04 14:40+07', '2026-12-09 11:30+07'),
    ('f0a7a000-0000-4000-8000-000000000020', 'Công ty TNHH Ẩm thực Bếp Mộc', 'FOOD_SERVICE', '0109834562', '0109834562',
     'Nhà hàng', 'Chuỗi 6 nhà hàng món Việt tại Hà Nội; cần nguồn trái cây tráng miệng và nguyên liệu ổn định theo tuần.',
     NULL, 'bep@bepmoc.vn.test', '02437366209', 'VN', 'Ha Noi', 'Phường Cửa Nam',
     '18 Lý Thường Kiệt, phường Cửa Nam, TP. Hà Nội', NULL, 'Nguyễn Hoài Thu', 'Giám đốc', 'thu.nh@bepmoc.vn.test',
     '0912645038', 'LEGAL_REPRESENTATIVE', NULL, '1,5 tấn/tuần', 'WEEKLY',
     'NEEDS_ADDITIONAL_INFORMATION', 1, '2026-11-21 08:30+07', NULL, NULL, NULL,
     'Tên doanh nghiệp khai báo khác với tên trên Giấy chứng nhận đăng ký doanh nghiệp (trên giấy là "Công ty TNHH Dịch vụ Ẩm thực Bếp Mộc"). Vui lòng sửa tên cho khớp.',
     '2026-11-20 11:10+07', '2026-11-24 16:00+07'),
    ('f0a7a000-0000-4000-8000-000000000021', 'Hộ kinh doanh Tạp hóa sạch Minh Châu', 'HOUSEHOLD_BUSINESS', '57K8031567', '8412736590',
     'Bán lẻ thực phẩm sạch', 'Cửa hàng bán lẻ rau củ và trái cây sạch cho khu dân cư.',
     NULL, 'taphoaminhchau@gmail.test', '0934806217', 'VN', 'Can Tho', 'Phường Cái Khế',
     '27 Trần Văn Khéo, phường Cái Khế, TP. Cần Thơ', NULL, 'Lý Minh Châu', 'Chủ hộ', 'taphoaminhchau@gmail.test',
     '0934806217', 'LEGAL_REPRESENTATIVE', NULL, '600 kg/tuần', 'WEEKLY',
     'PENDING_VERIFICATION', 1, '2026-12-11 20:00+07', NULL, NULL, NULL, NULL, '2026-12-10 19:50+07', '2026-12-11 20:00+07')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO buyer_procurement_category (buyer_id, product_id)
SELECT b.buyer, p.id
FROM (VALUES
    ('f0a7a000-0000-4000-8000-000000000018', 'Mango'), ('f0a7a000-0000-4000-8000-000000000018', 'Pomelo'),
    ('f0a7a000-0000-4000-8000-000000000018', 'Durian'), ('f0a7a000-0000-4000-8000-000000000018', 'Longan'),
    ('f0a7a000-0000-4000-8000-000000000019', 'Durian'), ('f0a7a000-0000-4000-8000-000000000019', 'Dragon fruit'),
    ('f0a7a000-0000-4000-8000-000000000019', 'Mango'),
    ('f0a7a000-0000-4000-8000-000000000020', 'Longan'), ('f0a7a000-0000-4000-8000-000000000020', 'Lychee'),
    ('f0a7a000-0000-4000-8000-000000000020', 'Pomelo'), ('f0a7a000-0000-4000-8000-000000000020', 'Mangosteen'),
    ('f0a7a000-0000-4000-8000-000000000021', 'Banana'), ('f0a7a000-0000-4000-8000-000000000021', 'Pomelo')
) AS b(buyer, product)
JOIN product p ON p.name = b.product
ON CONFLICT DO NOTHING;

INSERT INTO buyer_preferred_region (buyer_id, province)
VALUES
    ('f0a7a000-0000-4000-8000-000000000018', 'Dong Thap'), ('f0a7a000-0000-4000-8000-000000000018', 'Vinh Long'),
    ('f0a7a000-0000-4000-8000-000000000018', 'Tay Ninh'),
    ('f0a7a000-0000-4000-8000-000000000019', 'Dong Thap'), ('f0a7a000-0000-4000-8000-000000000019', 'Lam Dong'),
    ('f0a7a000-0000-4000-8000-000000000019', 'Dak Lak'),
    ('f0a7a000-0000-4000-8000-000000000020', 'Hai Phong'), ('f0a7a000-0000-4000-8000-000000000020', 'Hung Yen'),
    ('f0a7a000-0000-4000-8000-000000000021', 'Vinh Long'), ('f0a7a000-0000-4000-8000-000000000021', 'Can Tho')
ON CONFLICT DO NOTHING;

INSERT INTO buyer_verification_document (id, buyer_id, document_type, details, uploaded_at, doc_status, reviewed_by,
                                         reviewed_at, review_note)
VALUES
    ('5eed0d00-0000-4000-8000-000000000401', 'f0a7a000-0000-4000-8000-000000000018', 'BUSINESS_REGISTRATION',
     '{"issuedBy": "Sở Kế hoạch và Đầu tư TP. Hồ Chí Minh", "firstIssueDate": "2021-03-18", "charterCapital": "15.000.000.000"}',
     '2026-10-13 09:40+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-10-19 10:20+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000402', 'f0a7a000-0000-4000-8000-000000000018', 'REPRESENTATIVE_DOCUMENT',
     '{"idNumber": "079192004523", "dateOfBirth": "1992-02-11", "issueDate": "2021-08-30", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2032-02-11"}',
     '2026-10-13 09:45+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000003', '2026-10-20 15:20+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000403', 'f0a7a000-0000-4000-8000-000000000019', 'BUSINESS_REGISTRATION',
     '{"issuedBy": "Sở Kế hoạch và Đầu tư TP. Cần Thơ", "firstIssueDate": "2019-06-24", "charterCapital": "20.000.000.000"}',
     '2026-12-07 16:20+07', 'ACCEPTED', 'f0a7a000-0000-4000-8000-000000000002', '2026-12-09 11:20+07', NULL),
    ('5eed0d00-0000-4000-8000-000000000404', 'f0a7a000-0000-4000-8000-000000000019', 'REPRESENTATIVE_DOCUMENT',
     '{"idNumber": "092090003318", "dateOfBirth": "1990-08-27", "issueDate": "2022-01-15", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2030-08-27"}',
     '2026-12-07 16:25+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000405', 'f0a7a000-0000-4000-8000-000000000019', 'AUTHORIZATION_DOCUMENT',
     '{"documentNo": "05/2026/GUQ-CLV", "authorizedBy": "Trần Quốc Bảo – Giám đốc", "issueDate": "2026-01-05", "validUntil": "2026-12-31", "scope": "Ký kết hợp đồng mua bán nông sản và thực hiện giao dịch trên nền tảng Farmora thay mặt công ty"}',
     '2026-12-07 16:30+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000406', 'f0a7a000-0000-4000-8000-000000000020', 'BUSINESS_REGISTRATION',
     '{"issuedBy": "Sở Kế hoạch và Đầu tư TP. Hà Nội", "firstIssueDate": "2022-10-04", "charterCapital": "3.000.000.000"}',
     '2026-11-21 08:20+07', 'NEEDS_REPLACEMENT', 'f0a7a000-0000-4000-8000-000000000002', '2026-11-24 15:50+07',
     'Tên trên giấy là "Công ty TNHH Dịch vụ Ẩm thực Bếp Mộc", khác tên khai báo.'),
    ('5eed0d00-0000-4000-8000-000000000407', 'f0a7a000-0000-4000-8000-000000000020', 'REPRESENTATIVE_DOCUMENT',
     '{"idNumber": "001188012457", "dateOfBirth": "1988-05-19", "issueDate": "2021-04-08", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2028-05-19"}',
     '2026-11-21 08:25+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000408', 'f0a7a000-0000-4000-8000-000000000021', 'BUSINESS_REGISTRATION',
     '{"issuedBy": "UBND phường Cái Khế", "firstIssueDate": "2023-02-20"}',
     '2026-12-11 19:50+07', 'PENDING', NULL, NULL, NULL),
    ('5eed0d00-0000-4000-8000-000000000409', 'f0a7a000-0000-4000-8000-000000000021', 'REPRESENTATIVE_DOCUMENT',
     '{"idNumber": "092193005826", "dateOfBirth": "1993-03-08", "issueDate": "2021-10-12", "issuedBy": "Cục Cảnh sát quản lý hành chính về trật tự xã hội", "expiryDate": "2033-03-08"}',
     '2026-12-11 19:55+07', 'PENDING', NULL, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO buyer_verification_record (id, buyer_id, review_round, coordinator_id, review_stage, verification_result,
                                       review_note, requested_document_types, reviewed_at)
VALUES
    ('5eed0e00-0000-4000-8000-000000000501', 'f0a7a000-0000-4000-8000-000000000018', 1, 'f0a7a000-0000-4000-8000-000000000003',
     'BUSINESS', 'PASSED', NULL, NULL, '2026-10-19 10:30+07'),
    ('5eed0e00-0000-4000-8000-000000000502', 'f0a7a000-0000-4000-8000-000000000018', 1, 'f0a7a000-0000-4000-8000-000000000003',
     'REPRESENTATIVE', 'PASSED', NULL, NULL, '2026-10-20 15:30+07'),
    ('5eed0e00-0000-4000-8000-000000000503', 'f0a7a000-0000-4000-8000-000000000019', 1, 'f0a7a000-0000-4000-8000-000000000002',
     'BUSINESS', 'PASSED', NULL, NULL, '2026-12-09 11:30+07'),
    ('5eed0e00-0000-4000-8000-000000000504', 'f0a7a000-0000-4000-8000-000000000020', 1, 'f0a7a000-0000-4000-8000-000000000002',
     'BUSINESS', 'NEEDS_ADDITIONAL_INFORMATION',
     'Tên doanh nghiệp khai báo khác với tên trên Giấy chứng nhận đăng ký doanh nghiệp (trên giấy là "Công ty TNHH Dịch vụ Ẩm thực Bếp Mộc"). Vui lòng sửa tên cho khớp.',
     'BUSINESS_REGISTRATION', '2026-11-24 16:00+07')
ON CONFLICT (id) DO NOTHING;

INSERT INTO buyer_verification_record_document (record_id, document_id)
VALUES
    ('5eed0e00-0000-4000-8000-000000000501', '5eed0d00-0000-4000-8000-000000000401'),
    ('5eed0e00-0000-4000-8000-000000000502', '5eed0d00-0000-4000-8000-000000000402'),
    ('5eed0e00-0000-4000-8000-000000000503', '5eed0d00-0000-4000-8000-000000000403'),
    ('5eed0e00-0000-4000-8000-000000000504', '5eed0d00-0000-4000-8000-000000000406')
ON CONFLICT DO NOTHING;

-- ── History ───────────────────────────────────────────────────────────────
-- Written once: the table is append-only, so the block runs only while no seeded event exists.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM verification_event WHERE subject_id IN
               ('f0a7a000-0000-4000-8000-000000000012', 'f0a7a000-0000-4000-8000-000000000018')) THEN
        RETURN;
    END IF;
    INSERT INTO verification_event (subject_type, subject_id, review_round, event_type, actor_id, actor_role, detail, created_at)
    VALUES
        -- 12 Nguyễn Văn Tám
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000012', 0, 'DOCUMENT_ADDED', 'f0a7a000-0000-4000-8000-000000000012', 'SUPPLIER', 'IDENTITY_CARD', '2026-10-02 20:05+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000012', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000012', 'SUPPLIER', NULL, '2026-10-02 20:15+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000101', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000012', 'SUPPLIER', NULL, '2026-10-02 20:15+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000012', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-10-05 08:30+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000101', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-10-06 10:42+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000101', 1, 'INSPECTION_REQUESTED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-10-06 10:45+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000101', 1, 'INSPECTION_RECORDED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-10-08 09:30+07'),
        -- 13 HKD Vườn xoài Ba Hùng
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000013', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000013', 'SUPPLIER', NULL, '2026-12-09 21:00+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000102', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000013', 'SUPPLIER', NULL, '2026-12-09 21:00+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000013', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-12-10 08:35+07'),
        -- 14 HTX Thanh long Hàm Minh
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000014', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000014', 'SUPPLIER', NULL, '2026-09-15 09:30+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000014', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', NULL, '2026-09-18 08:15+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000103', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000014', 'SUPPLIER', NULL, '2026-09-21 08:10+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000103', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', NULL, '2026-09-23 14:00+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000104', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000014', 'SUPPLIER', NULL, '2026-11-25 09:00+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000104', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', NULL, '2026-11-27 10:20+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000104', 1, 'DOCUMENT_REVIEWED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', 'LAND_USE_PROOF: NEEDS_REPLACEMENT', '2026-11-28 14:05+07'),
        -- 15 Công ty TNHH Nông sản Xanh Krông Pắc
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000015', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000015', 'SUPPLIER', NULL, '2026-12-11 15:35+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000105', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000015', 'SUPPLIER', NULL, '2026-12-11 15:35+07'),
        -- 16 Lê Thị Mỹ Dung
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000016', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000016', 'SUPPLIER', NULL, '2026-11-09 19:10+07'),
        ('PRODUCTION_AREA', '5eed0a00-0000-4000-8000-000000000106', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000016', 'SUPPLIER', NULL, '2026-11-09 19:10+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000016', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', NULL, '2026-11-14 09:00+07'),
        -- 17 Đỗ Đức Thắng
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000017', 0, 'CREATED', 'f0a7a000-0000-4000-8000-000000000017', 'SUPPLIER', NULL, '2026-12-11 21:20+07'),
        ('SUPPLIER_IDENTITY', 'f0a7a000-0000-4000-8000-000000000017', 0, 'DOCUMENT_ADDED', 'f0a7a000-0000-4000-8000-000000000017', 'SUPPLIER', 'IDENTITY_CARD', '2026-12-11 21:36+07'),
        -- Buyers
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000018', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000018', 'BUYER', NULL, '2026-10-13 10:00+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000018', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000003', 'COORDINATOR', NULL, '2026-10-19 09:00+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000019', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000019', 'BUYER', NULL, '2026-12-07 16:40+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000019', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-12-08 09:15+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000020', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000020', 'BUYER', NULL, '2026-11-21 08:30+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000020', 1, 'CLAIMED', 'f0a7a000-0000-4000-8000-000000000002', 'COORDINATOR', NULL, '2026-11-24 14:30+07'),
        ('BUYER', 'f0a7a000-0000-4000-8000-000000000021', 1, 'SUBMITTED', 'f0a7a000-0000-4000-8000-000000000021', 'BUYER', NULL, '2026-12-11 20:00+07');
END
$$;

-- ── Site: one announcement for suppliers ──────────────────────────────────

INSERT INTO announcement (message, tone, audiences, starts_at, ends_at, active, created_at, updated_at, updated_by)
SELECT 'Từ 01/01/2027, chứng nhận VietGAP hết hạn sẽ không còn được dùng để xác minh vùng trồng. Kiểm tra hiệu lực chứng nhận trước khi nộp.',
       'INFO', 'SUPPLIER', '2026-12-01 00:00+07', '2027-01-15 00:00+07', TRUE, '2026-12-01 08:00+07', '2026-12-01 08:00+07', 'admin.quan'
WHERE NOT EXISTS (SELECT 1 FROM announcement WHERE message LIKE 'Từ 01/01/2027, chứng nhận VietGAP%');
