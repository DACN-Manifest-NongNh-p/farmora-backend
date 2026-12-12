package com.agrisupply.platform.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.agrisupply.platform.domain.VerificationTypes.SubjectType;
import com.agrisupply.platform.dto.VerificationDtos.DecisionView;
import com.agrisupply.platform.dto.VerificationDtos.EventView;

/** Decision records and the event log of verification. Both are append-only (SRD01-NFR-04). */
@Repository
public class VerificationHistoryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public VerificationHistoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A coordinator row is created the first time a coordinator takes a request. */
    public void ensureCoordinator(String userId) {
        jdbc.update("INSERT INTO coordinator (user_id) VALUES (:id) ON CONFLICT (user_id) DO NOTHING",
                new MapSqlParameterSource("id", userId));
    }

    // ── Supplier identity and production area decisions ─────────────────────

    /**
     * Records a decision on a supplier identity (areaId null) or a production area (supplierId null), with the
     * documents in use at that moment as its evidence.
     */
    public UUID insertDecision(String supplierId, UUID areaId, int round, String coordinatorId, String decision,
                               String reason, List<String> requestedTypes, boolean fieldInspected, String inspectionResult,
                               boolean pucChecked, boolean locationConfirmed) {
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("supplier", supplierId, Types.VARCHAR);
        if (areaId == null) {
            params.addValue("area", null, Types.OTHER);
        } else {
            params.addValue("area", areaId);
        }
        UUID id = jdbc.queryForObject("""
                INSERT INTO verification_record (supplier_id, production_area_id, review_round, coordinator_id, decision,
                    reason_or_request, requested_document_types, field_inspected, inspection_result, puc_checked,
                    location_confirmed)
                VALUES (:supplier, :area, :round, :coordinator, :decision, :reason, :requested, :inspected, :inspection,
                    :puc, :location)
                RETURNING id
                """, params
                .addValue("round", round)
                .addValue("coordinator", coordinatorId)
                .addValue("decision", decision)
                .addValue("reason", reason, Types.VARCHAR)
                .addValue("requested", join(requestedTypes), Types.VARCHAR)
                .addValue("inspected", fieldInspected)
                .addValue("inspection", inspectionResult, Types.VARCHAR)
                .addValue("puc", pucChecked)
                .addValue("location", locationConfirmed), UUID.class);
        String ownerColumn = supplierId != null ? "supplier_id" : "production_area_id";
        jdbc.update("INSERT INTO verification_record_document (record_id, document_id) SELECT :record, id FROM verification_document "
                        + "WHERE " + ownerColumn + " = :owner AND removed_at IS NULL",
                new MapSqlParameterSource("record", id).addValue("owner", supplierId != null ? supplierId : areaId));
        return id;
    }

    public List<DecisionView> decisions(String supplierId, UUID areaId) {
        String where = supplierId != null ? "r.supplier_id = :owner" : "r.production_area_id = :owner";
        String stage = supplierId != null ? "IDENTITY" : "AREA";
        return jdbc.query("SELECT r.*, " + ReviewSql.name("u") + " AS coordinator_name, "
                        + "ARRAY(SELECT d.document_id::text FROM verification_record_document d WHERE d.record_id = r.id) AS document_ids "
                        + "FROM verification_record r JOIN app_user u ON u.keycloak_id = r.coordinator_id WHERE " + where
                        + " ORDER BY r.decided_at DESC",
                new MapSqlParameterSource("owner", supplierId != null ? supplierId : areaId),
                (rs, i) -> new DecisionView(rs.getObject("id", UUID.class), rs.getInt("review_round"), stage,
                        rs.getString("decision"), rs.getString("reason_or_request"), split(rs.getString("requested_document_types")),
                        rs.getString("coordinator_id"), rs.getString("coordinator_name"), ReviewSql.instant(rs, "decided_at"),
                        rs.getBoolean("field_inspected"), rs.getString("inspection_result"), rs.getBoolean("puc_checked"),
                        rs.getBoolean("location_confirmed"), uuids(rs.getArray("document_ids"))));
    }

    /** When the latest rejection of a supplier identity or area was recorded; null if never rejected. */
    public Instant lastRejection(String supplierId, UUID areaId) {
        String where = supplierId != null ? "supplier_id = :owner" : "production_area_id = :owner";
        return jdbc.query("SELECT max(decided_at) AS at FROM verification_record WHERE decision = 'REJECTED' AND " + where,
                new MapSqlParameterSource("owner", supplierId != null ? supplierId : areaId),
                rs -> rs.next() ? ReviewSql.instant(rs, "at") : null);
    }

    // ── Buyer checks ───────────────────────────────────────────────────────

    public UUID insertBuyerCheck(String buyerId, int round, String coordinatorId, String stage, String result, String note,
                                 List<String> requestedTypes) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO buyer_verification_record (buyer_id, review_round, coordinator_id, review_stage,
                    verification_result, review_note, requested_document_types)
                VALUES (:buyer, :round, :coordinator, :stage, :result, :note, :requested)
                RETURNING id
                """, new MapSqlParameterSource("buyer", buyerId).addValue("round", round)
                .addValue("coordinator", coordinatorId).addValue("stage", stage).addValue("result", result)
                .addValue("note", note, Types.VARCHAR).addValue("requested", join(requestedTypes), Types.VARCHAR), UUID.class);
        jdbc.update("INSERT INTO buyer_verification_record_document (record_id, document_id) SELECT :record, id "
                        + "FROM buyer_verification_document WHERE buyer_id = :buyer AND removed_at IS NULL",
                new MapSqlParameterSource("record", id).addValue("buyer", buyerId));
        return id;
    }

    public List<DecisionView> buyerChecks(String buyerId) {
        return jdbc.query("SELECT r.*, " + ReviewSql.name("u") + " AS coordinator_name, "
                        + "ARRAY(SELECT d.document_id::text FROM buyer_verification_record_document d WHERE d.record_id = r.id) AS document_ids "
                        + "FROM buyer_verification_record r JOIN app_user u ON u.keycloak_id = r.coordinator_id "
                        + "WHERE r.buyer_id = :buyer ORDER BY r.reviewed_at DESC",
                new MapSqlParameterSource("buyer", buyerId),
                (rs, i) -> new DecisionView(rs.getObject("id", UUID.class), rs.getInt("review_round"),
                        rs.getString("review_stage"), rs.getString("verification_result"), rs.getString("review_note"),
                        split(rs.getString("requested_document_types")), rs.getString("coordinator_id"),
                        rs.getString("coordinator_name"), ReviewSql.instant(rs, "reviewed_at"), false, null, false, false,
                        uuids(rs.getArray("document_ids"))));
    }

    public Instant lastBuyerRejection(String buyerId) {
        return jdbc.query("SELECT max(reviewed_at) AS at FROM buyer_verification_record "
                        + "WHERE buyer_id = :buyer AND verification_result = 'REJECTED'",
                new MapSqlParameterSource("buyer", buyerId), rs -> rs.next() ? ReviewSql.instant(rs, "at") : null);
    }

    /**
     * The business check of this round passed and still stands: its latest result is PASSED and the business
     * details have not changed since (event BUSINESS_DETAILS_CHANGED).
     */
    public boolean businessCheckPassed(String buyerId, int round) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT COALESCE((
                    SELECT r.verification_result = 'PASSED' AND NOT EXISTS (
                        SELECT 1 FROM verification_event e
                        WHERE e.subject_type = 'BUYER' AND e.subject_id = :buyer AND e.review_round = :round
                          AND e.event_type = 'BUSINESS_DETAILS_CHANGED' AND e.created_at > r.reviewed_at)
                    FROM buyer_verification_record r
                    WHERE r.buyer_id = :buyer AND r.review_round = :round AND r.review_stage = 'BUSINESS'
                    ORDER BY r.reviewed_at DESC LIMIT 1), FALSE)
                """, new MapSqlParameterSource("buyer", buyerId).addValue("round", round), Boolean.class));
    }

    // ── Events ─────────────────────────────────────────────────────────────

    public void event(SubjectType subject, String subjectId, int round, String eventType, String actorId, String actorRole,
                      String detail) {
        jdbc.update("""
                INSERT INTO verification_event (subject_type, subject_id, review_round, event_type, actor_id, actor_role, detail)
                VALUES (:subject, :subjectId, :round, :type, :actor, :role, :detail)
                """, new MapSqlParameterSource("subject", subject.name()).addValue("subjectId", subjectId)
                .addValue("round", round).addValue("type", eventType).addValue("actor", actorId, Types.VARCHAR)
                .addValue("role", actorRole).addValue("detail", detail, Types.VARCHAR));
    }

    public List<EventView> events(SubjectType subject, String subjectId) {
        return jdbc.query("SELECT e.*, " + ReviewSql.name("u") + " AS actor_name FROM verification_event e "
                        + "LEFT JOIN app_user u ON u.keycloak_id = e.actor_id "
                        + "WHERE e.subject_type = :subject AND e.subject_id = :subjectId ORDER BY e.created_at DESC, e.id DESC",
                new MapSqlParameterSource("subject", subject.name()).addValue("subjectId", subjectId),
                (rs, i) -> new EventView(rs.getString("event_type"), rs.getInt("review_round"), rs.getString("actor_role"),
                        rs.getString("actor_name"), rs.getString("detail"), ReviewSql.instant(rs, "created_at")));
    }

    private static String join(List<String> values) {
        return values == null || values.isEmpty() ? null : String.join(",", values);
    }

    private static List<String> split(String value) {
        return value == null || value.isBlank() ? List.of() : Arrays.asList(value.split(","));
    }

    private static List<UUID> uuids(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) array.getArray()).map(value -> UUID.fromString(value.toString())).toList();
    }

}
