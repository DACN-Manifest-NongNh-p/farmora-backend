# Test accounts

`test-users.json` adds twenty-one local test accounts to the `agri-platform` realm, on top of the three demo accounts
of the realm import. Every account has a phone number. Each holds one Farmora role (one account, one role). Password
for all of them: `Test@1234`.

| Username | Role | Case |
| --- | --- | --- |
| `admin.quan` | ADMIN | Administrator |
| `coord.ha`, `coord.khoa` | COORDINATOR | Two coordinators, to try taking requests from the shared queue |
| `supplier.hoaphat`, `supplier.thuannam`, `coop.mientay` | SUPPLIER | Suppliers with no profile yet |
| `supplier.lamha` | SUPPLIER | Email not verified |
| `buyer.greenbasket`, `buyer.bepviet` | BUYER | Buyers with no profile yet |
| `buyer.locked` | BUYER | Disabled account |
| `pending.norole` | none | Registered as a buyer but holds no role |

Accounts with sample profiles (rows in `src/main/resources/db/seed/R__demo_data.sql`, loaded by Flyway):

| Username | Role | Profile | Verification |
| --- | --- | --- | --- |
| `ncc.nguyenvantam` | SUPPLIER | Nông dân cá thể, sầu riêng Ri6, Đồng Tháp | Identity and area verified: can sell |
| `ncc.xoaibahung` | SUPPLIER | Hộ kinh doanh, xoài Cát Chu, Đồng Tháp | Under review (coord.ha) |
| `ncc.htxhamminh` | SUPPLIER | Hợp tác xã, thanh long, Lâm Đồng | Verified; one area verified, one asked for a new lease |
| `ncc.xanhkrongpac` | SUPPLIER | Công ty TNHH, bơ Booth, Đắk Lắk | Waiting in the queue |
| `ncc.lethimydung` | SUPPLIER | Nông dân cá thể, bưởi da xanh, Vĩnh Long | Rejected (citizen ID details do not match) |
| `ncc.vuonlongkhanh` | SUPPLIER | Nông dân cá thể, Đồng Nai | Draft, not submitted |
| `mua.phuongnamviet` | BUYER | Distributor, TP. Hồ Chí Minh | Verified |
| `mua.cuulongvang` | BUYER | Exporter, Cần Thơ, authorized representative | Business check passed, representative check open (coord.ha) |
| `mua.bepmoc` | BUYER | Restaurant group, Hà Nội | Sent back: name differs from the registration |
| `mua.minhchau` | BUYER | Household shop, Cần Thơ | Waiting in the queue |

Load them once the realm exists, from the repository root:

```powershell
docker compose cp keycloak/seed/test-users.json keycloak:/tmp/test-users.json
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create partialImport -r agri-platform -s ifResourceExists=SKIP -o -f /tmp/test-users.json
```

Then copy them into the app database with Admin → Users → Sync from Keycloak (or `POST /api/admin/users/sync`).
They have fixed ids (`f0a7a000-0000-4000-8000-0000000000NN`), so seed data in `db/seed/` can refer to them.
