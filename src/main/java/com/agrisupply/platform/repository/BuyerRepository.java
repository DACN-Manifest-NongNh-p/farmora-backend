package com.agrisupply.platform.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.agrisupply.platform.dto.VerificationDtos.BuyerProfileRequest;
import com.agrisupply.platform.repository.ReviewSql.Review;

/** M04 buyer profiles, with their procurement categories and preferred regions. */
@Repository
public class BuyerRepository {

    public record BuyerRow(String userId, String businessName, String businessType, String businessRegNo, String taxCode,
                           String industry, String businessDescription, String website, String businessEmail,
                           String businessPhone, String country, String province, String ward, String streetAddress,
                           String addressPlaceRef, String repName, String repPosition, String repEmail, String repPhone,
                           String repType, LocalDate authorizationExpiryDate, String expectedPurchaseVolume,
                           String procurementFrequency, Review review) {
    }

    private static final String SELECT = "SELECT b.*, " + ReviewSql.name("c") + " AS assignee_name FROM buyer b "
            + "LEFT JOIN app_user c ON c.keycloak_id = b.assigned_coordinator_id WHERE b.user_id = :id";

    private final NamedParameterJdbcTemplate jdbc;

    public BuyerRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<BuyerRow> find(String userId) {
        return jdbc.query(SELECT, new MapSqlParameterSource("id", userId), BuyerRepository::row).stream().findFirst();
    }

    public Optional<BuyerRow> findForUpdate(String userId) {
        return jdbc.query(SELECT + " FOR UPDATE OF b", new MapSqlParameterSource("id", userId), BuyerRepository::row)
                .stream().findFirst();
    }

    public boolean exists(String userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM buyer WHERE user_id = :id)",
                new MapSqlParameterSource("id", userId), Boolean.class));
    }

    public void insertIfMissing(String userId) {
        jdbc.update("INSERT INTO buyer (user_id) VALUES (:id) ON CONFLICT (user_id) DO NOTHING", new MapSqlParameterSource("id", userId));
    }

    public void updateDetails(String userId, BuyerProfileRequest r) {
        jdbc.update("""
                UPDATE buyer SET business_name = :name, business_type = :type, business_reg_no = :regNo,
                    tax_code = :taxCode, industry = :industry, business_description = :description, website = :website,
                    business_email = :email, business_phone = :phone, country = :country, province = :province,
                    ward = :ward, street_address = :street, address_place_ref = :placeRef, rep_name = :repName,
                    rep_position = :repPosition, rep_email = :repEmail, rep_phone = :repPhone, rep_type = :repType,
                    expected_purchase_volume = :volume, procurement_frequency = :frequency, updated_at = now()
                WHERE user_id = :id
                """, new MapSqlParameterSource("id", userId)
                .addValue("name", r.businessName(), Types.VARCHAR)
                .addValue("type", r.businessType(), Types.VARCHAR)
                .addValue("regNo", r.businessRegNo(), Types.VARCHAR)
                .addValue("taxCode", r.taxCode(), Types.VARCHAR)
                .addValue("industry", r.industry(), Types.VARCHAR)
                .addValue("description", r.businessDescription(), Types.VARCHAR)
                .addValue("website", r.website(), Types.VARCHAR)
                .addValue("email", r.businessEmail(), Types.VARCHAR)
                .addValue("phone", r.businessPhone(), Types.VARCHAR)
                .addValue("country", r.country() == null || r.country().isBlank() ? "VN" : r.country())
                .addValue("province", r.province(), Types.VARCHAR)
                .addValue("ward", r.ward(), Types.VARCHAR)
                .addValue("street", r.streetAddress(), Types.VARCHAR)
                .addValue("placeRef", r.addressPlaceRef(), Types.VARCHAR)
                .addValue("repName", r.repName(), Types.VARCHAR)
                .addValue("repPosition", r.repPosition(), Types.VARCHAR)
                .addValue("repEmail", r.repEmail(), Types.VARCHAR)
                .addValue("repPhone", r.repPhone(), Types.VARCHAR)
                .addValue("repType", r.repType(), Types.VARCHAR)
                .addValue("volume", r.expectedPurchaseVolume(), Types.VARCHAR)
                .addValue("frequency", r.procurementFrequency(), Types.VARCHAR));

        MapSqlParameterSource id = new MapSqlParameterSource("id", userId);
        jdbc.update("DELETE FROM buyer_procurement_category WHERE buyer_id = :id", id);
        for (Long productId : r.procurementProductIds() == null ? List.<Long>of() : r.procurementProductIds().stream().distinct().toList()) {
            jdbc.update("INSERT INTO buyer_procurement_category (buyer_id, product_id) VALUES (:id, :product)",
                    new MapSqlParameterSource("id", userId).addValue("product", productId));
        }
        jdbc.update("DELETE FROM buyer_preferred_region WHERE buyer_id = :id", id);
        for (String province : r.preferredProvinces() == null ? List.<String>of()
                : r.preferredProvinces().stream().map(String::trim).filter(p -> !p.isEmpty()).distinct().toList()) {
            jdbc.update("INSERT INTO buyer_preferred_region (buyer_id, province) VALUES (:id, :province)",
                    new MapSqlParameterSource("id", userId).addValue("province", province));
        }
    }

    public List<Long> procurementProducts(String userId) {
        return jdbc.queryForList("SELECT product_id FROM buyer_procurement_category WHERE buyer_id = :id ORDER BY product_id",
                new MapSqlParameterSource("id", userId), Long.class);
    }

    public List<String> preferredProvinces(String userId) {
        return jdbc.queryForList("SELECT province FROM buyer_preferred_region WHERE buyer_id = :id ORDER BY province",
                new MapSqlParameterSource("id", userId), String.class);
    }

    /** Ids among productIds that are in the active product catalog. */
    public List<Long> activeProducts(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("SELECT id FROM product WHERE id IN (:ids) AND active",
                new MapSqlParameterSource("ids", productIds), Long.class);
    }

    public void setAuthorizationExpiry(String userId, LocalDate date) {
        jdbc.update("UPDATE buyer SET authorization_expiry_date = :date, updated_at = now() WHERE user_id = :id",
                new MapSqlParameterSource("id", userId).addValue("date", date == null ? null : Date.valueOf(date), Types.DATE));
    }

    public void saveReview(String userId, Review review) {
        ReviewSql.save(jdbc, "buyer", "verification_status", "user_id", userId, review);
    }

    private static BuyerRow row(ResultSet rs, int i) throws SQLException {
        Date expiry = rs.getDate("authorization_expiry_date");
        return new BuyerRow(rs.getString("user_id"), rs.getString("business_name"), rs.getString("business_type"),
                rs.getString("business_reg_no"), rs.getString("tax_code"), rs.getString("industry"),
                rs.getString("business_description"), rs.getString("website"), rs.getString("business_email"),
                rs.getString("business_phone"), rs.getString("country"), rs.getString("province"), rs.getString("ward"),
                rs.getString("street_address"), rs.getString("address_place_ref"), rs.getString("rep_name"),
                rs.getString("rep_position"), rs.getString("rep_email"), rs.getString("rep_phone"), rs.getString("rep_type"),
                expiry == null ? null : expiry.toLocalDate(), rs.getString("expected_purchase_volume"),
                rs.getString("procurement_frequency"), ReviewSql.review(rs, "verification_status"));
    }
}
