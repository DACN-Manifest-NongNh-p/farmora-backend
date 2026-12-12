package com.agrisupply.platform.repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.agrisupply.platform.dto.VerificationDtos.AreaRequest;
import com.agrisupply.platform.dto.VerificationDtos.CropRequest;
import com.agrisupply.platform.dto.VerificationDtos.CropView;
import com.agrisupply.platform.repository.ReviewSql.Review;

/** M03 production areas and their declared crops. */
@Repository
public class ProductionAreaRepository {

    public record AreaRow(UUID id, String areaCode, String supplierId, String areaName, String province, String ward,
                          String detailAddress, String locationSource, String placeRef, java.math.BigDecimal latitude,
                          java.math.BigDecimal longitude, java.math.BigDecimal totalAreaHa, String ownershipType, String puc,
                          boolean pucVerified, boolean locationConfirmed, boolean inspectionRequested,
                          Instant inspectionRequestedAt, String inspectionResult, Instant inspectionRecordedAt, Review review) {
    }

    private static final String SELECT = "SELECT a.*, " + ReviewSql.name("c") + " AS assignee_name FROM production_area a "
            + "LEFT JOIN app_user c ON c.keycloak_id = a.assigned_coordinator_id ";

    private final NamedParameterJdbcTemplate jdbc;

    public ProductionAreaRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AreaRow> find(UUID id) {
        return jdbc.query(SELECT + "WHERE a.id = :id", new MapSqlParameterSource("id", id), ProductionAreaRepository::row)
                .stream().findFirst();
    }

    public Optional<AreaRow> findForUpdate(UUID id) {
        return jdbc.query(SELECT + "WHERE a.id = :id FOR UPDATE OF a", new MapSqlParameterSource("id", id),
                ProductionAreaRepository::row).stream().findFirst();
    }

    public List<AreaRow> bySupplier(String supplierId) {
        return jdbc.query(SELECT + "WHERE a.supplier_id = :supplier ORDER BY a.created_at",
                new MapSqlParameterSource("supplier", supplierId), ProductionAreaRepository::row);
    }

    public UUID insert(String supplierId) {
        return jdbc.queryForObject("INSERT INTO production_area (supplier_id) VALUES (:supplier) RETURNING id",
                new MapSqlParameterSource("supplier", supplierId), UUID.class);
    }

    public void updateDetails(UUID id, AreaRequest request) {
        jdbc.update("""
                UPDATE production_area SET area_name = :name, province = :province, ward = :ward,
                    detail_address = :address, location_source = :source, place_ref = :placeRef, latitude = :lat,
                    longitude = :lng, total_area_ha = :total, ownership_type = :ownership, puc = :puc, updated_at = now()
                WHERE id = :id
                """, new MapSqlParameterSource("id", id)
                .addValue("name", request.areaName(), Types.VARCHAR)
                .addValue("province", request.province(), Types.VARCHAR)
                .addValue("ward", request.ward(), Types.VARCHAR)
                .addValue("address", request.detailAddress(), Types.VARCHAR)
                .addValue("source", request.locationSource(), Types.VARCHAR)
                .addValue("placeRef", request.placeRef(), Types.VARCHAR)
                .addValue("lat", request.latitude(), Types.NUMERIC)
                .addValue("lng", request.longitude(), Types.NUMERIC)
                .addValue("total", request.totalAreaHa(), Types.NUMERIC)
                .addValue("ownership", request.ownershipType(), Types.VARCHAR)
                .addValue("puc", request.puc(), Types.VARCHAR));
    }

    /** The declared crops are replaced as a whole, numbered in the order given. */
    public void replaceCrops(UUID id, List<CropRequest> crops) {
        jdbc.update("DELETE FROM production_area_crop WHERE production_area_id = :id", new MapSqlParameterSource("id", id));
        int no = 1;
        for (CropRequest crop : crops) {
            jdbc.update("""
                    INSERT INTO production_area_crop (production_area_id, crop_no, variety_id, cultivation_area_ha,
                        cultivation_method, season, planting_date, harvest_date, expected_yield_kg)
                    VALUES (:id, :no, :variety, :area, :method, :season, :planting, :harvest, :yield)
                    """, new MapSqlParameterSource("id", id)
                    .addValue("no", no++)
                    .addValue("variety", crop.varietyId())
                    .addValue("area", crop.cultivationAreaHa())
                    .addValue("method", crop.cultivationMethod())
                    .addValue("season", crop.season(), Types.VARCHAR)
                    .addValue("planting", crop.plantingDate() == null ? null : Date.valueOf(crop.plantingDate()), Types.DATE)
                    .addValue("harvest", crop.harvestDate() == null ? null : Date.valueOf(crop.harvestDate()), Types.DATE)
                    .addValue("yield", crop.expectedYieldKg(), Types.NUMERIC));
        }
    }

    public List<CropView> crops(UUID id) {
        return jdbc.query("""
                SELECT c.*, p.name AS product_name, p.name_vi AS product_name_vi, v.variety_name
                FROM production_area_crop c JOIN variety v ON v.id = c.variety_id JOIN product p ON p.id = v.product_id
                WHERE c.production_area_id = :id ORDER BY c.crop_no
                """, new MapSqlParameterSource("id", id), (rs, i) -> new CropView(rs.getInt("crop_no"),
                rs.getLong("variety_id"), rs.getString("product_name"), rs.getString("product_name_vi"),
                rs.getString("variety_name"), rs.getBigDecimal("cultivation_area_ha"), rs.getString("cultivation_method"),
                rs.getString("season"), localDate(rs.getDate("planting_date")), localDate(rs.getDate("harvest_date")),
                rs.getBigDecimal("expected_yield_kg")));
    }

    /** Ids among varietyIds that are in the active catalog. */
    public List<Long> activeVarieties(List<Long> varietyIds) {
        if (varietyIds.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("SELECT v.id FROM variety v JOIN product p ON p.id = v.product_id "
                        + "WHERE v.id IN (:ids) AND v.is_active AND p.active",
                new MapSqlParameterSource("ids", varietyIds), Long.class);
    }

    public void saveReview(UUID id, Review review) {
        ReviewSql.save(jdbc, "production_area", "area_status", "id", id, review);
    }

    /** What the coordinator confirmed with a VERIFIED decision; cleared whenever the area leaves VERIFIED. */
    public void setConfirmations(UUID id, boolean pucVerified, boolean locationConfirmed) {
        jdbc.update("UPDATE production_area SET puc_verified = :puc, location_confirmed = :location, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("puc", pucVerified).addValue("location", locationConfirmed));
    }

    /** A new review round starts without a field inspection. */
    public void clearInspection(UUID id) {
        jdbc.update("""
                UPDATE production_area SET inspection_requested = FALSE, inspection_requested_at = NULL,
                    inspection_result = NULL, inspection_recorded_at = NULL, updated_at = now() WHERE id = :id
                """, new MapSqlParameterSource("id", id));
    }

    public void requestInspection(UUID id) {
        jdbc.update("UPDATE production_area SET inspection_requested = TRUE, inspection_requested_at = now(), "
                + "inspection_result = NULL, inspection_recorded_at = NULL, updated_at = now() WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

    public void recordInspection(UUID id, String result) {
        jdbc.update("UPDATE production_area SET inspection_result = :result, inspection_recorded_at = now(), updated_at = now() "
                + "WHERE id = :id", new MapSqlParameterSource("id", id).addValue("result", result));
    }

    private static AreaRow row(ResultSet rs, int i) throws SQLException {
        return new AreaRow(rs.getObject("id", UUID.class), rs.getString("area_code"), rs.getString("supplier_id"),
                rs.getString("area_name"), rs.getString("province"), rs.getString("ward"), rs.getString("detail_address"),
                rs.getString("location_source"), rs.getString("place_ref"), rs.getBigDecimal("latitude"),
                rs.getBigDecimal("longitude"), rs.getBigDecimal("total_area_ha"), rs.getString("ownership_type"),
                rs.getString("puc"), rs.getBoolean("puc_verified"), rs.getBoolean("location_confirmed"),
                rs.getBoolean("inspection_requested"), ReviewSql.instant(rs, "inspection_requested_at"),
                rs.getString("inspection_result"), ReviewSql.instant(rs, "inspection_recorded_at"),
                ReviewSql.review(rs, "area_status"));
    }

    private static java.time.LocalDate localDate(Date date) {
        return date == null ? null : date.toLocalDate();
    }
}
