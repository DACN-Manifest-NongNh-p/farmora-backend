package com.agrisupply.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.agrisupply.platform.dto.VerificationDtos.SupplierProfileRequest;
import com.agrisupply.platform.repository.ReviewSql.Review;

/** M03 supplier rows (the supplier identity). */
@Repository
public class SupplierRepository {

    public record SupplierRow(String userId, String supplierType, String legalName, String address, String contactName,
                              String contactPhone, String contactEmail, String representative, String taxCode,
                              String businessRegNo, String identityDocNo, Review review) {
    }

    private static final String SELECT = "SELECT s.*, " + ReviewSql.name("c") + " AS assignee_name FROM supplier s "
            + "LEFT JOIN app_user c ON c.keycloak_id = s.assigned_coordinator_id WHERE s.user_id = :id";

    private final NamedParameterJdbcTemplate jdbc;

    public SupplierRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SupplierRow> find(String userId) {
        return jdbc.query(SELECT, new MapSqlParameterSource("id", userId), SupplierRepository::row).stream().findFirst();
    }

    /** Locks the row until the end of the transaction, so two decisions or edits cannot interleave. */
    public Optional<SupplierRow> findForUpdate(String userId) {
        return jdbc.query(SELECT + " FOR UPDATE OF s", new MapSqlParameterSource("id", userId), SupplierRepository::row)
                .stream().findFirst();
    }

    public boolean exists(String userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM supplier WHERE user_id = :id)",
                new MapSqlParameterSource("id", userId), Boolean.class));
    }

    public void insertIfMissing(String userId) {
        jdbc.update("INSERT INTO supplier (user_id) VALUES (:id) ON CONFLICT (user_id) DO NOTHING", new MapSqlParameterSource("id", userId));
    }

    public void updateDetails(String userId, SupplierProfileRequest request) {
        jdbc.update("""
                UPDATE supplier SET supplier_type = :type, legal_name = :legalName, address = :address,
                    contact_name = :contactName, contact_phone = :contactPhone, contact_email = :contactEmail,
                    representative = :representative, tax_code = :taxCode, business_reg_no = :regNo,
                    identity_doc_no = :identityNo, updated_at = now()
                WHERE user_id = :id
                """, new MapSqlParameterSource("id", userId)
                .addValue("type", request.supplierType(), Types.VARCHAR)
                .addValue("legalName", request.legalName(), Types.VARCHAR)
                .addValue("address", request.address(), Types.VARCHAR)
                .addValue("contactName", request.contactName(), Types.VARCHAR)
                .addValue("contactPhone", request.contactPhone(), Types.VARCHAR)
                .addValue("contactEmail", request.contactEmail(), Types.VARCHAR)
                .addValue("representative", request.representative(), Types.VARCHAR)
                .addValue("taxCode", request.taxCode(), Types.VARCHAR)
                .addValue("regNo", request.businessRegNo(), Types.VARCHAR)
                .addValue("identityNo", request.identityDocNo(), Types.VARCHAR));
    }

    public void saveReview(String userId, Review review) {
        ReviewSql.save(jdbc, "supplier", "identity_status", "user_id", userId, review);
    }

    private static SupplierRow row(ResultSet rs, int i) throws SQLException {
        return new SupplierRow(rs.getString("user_id"), rs.getString("supplier_type"), rs.getString("legal_name"),
                rs.getString("address"), rs.getString("contact_name"), rs.getString("contact_phone"),
                rs.getString("contact_email"), rs.getString("representative"), rs.getString("tax_code"),
                rs.getString("business_reg_no"), rs.getString("identity_doc_no"), ReviewSql.review(rs, "identity_status"));
    }
}
