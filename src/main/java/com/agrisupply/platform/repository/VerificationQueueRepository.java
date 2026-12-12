package com.agrisupply.platform.repository;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The coordinator queue: submitted supplier identities, production areas and buyer profiles in one list (SRD01-FR-27). */
@Repository
public class VerificationQueueRepository {

    public record QueueRow(String subjectType, String subjectId, String title, String kind, String ownerId, String ownerName,
                           String status, int reviewRound, java.time.Instant submittedAt, String assigneeId,
                           String assigneeName) {
    }

    private static final String QUEUE = """
            SELECT 'SUPPLIER_IDENTITY' AS subject_type, s.user_id AS subject_id, COALESCE(s.legal_name, %1$s) AS title,
                   s.supplier_type AS kind, s.user_id AS owner_id, %1$s AS owner_name, s.identity_status AS status,
                   s.review_round, s.submitted_at, s.assigned_coordinator_id, %2$s AS assignee_name
            FROM supplier s JOIN app_user u ON u.keycloak_id = s.user_id
                 LEFT JOIN app_user c ON c.keycloak_id = s.assigned_coordinator_id
            WHERE s.identity_status <> 'NOT_SUBMITTED'
            UNION ALL
            SELECT 'PRODUCTION_AREA', a.id::text, COALESCE(a.area_name, a.area_code), a.area_code, a.supplier_id,
                   COALESCE(s.legal_name, %1$s), a.area_status, a.review_round, a.submitted_at,
                   a.assigned_coordinator_id, %2$s
            FROM production_area a JOIN supplier s ON s.user_id = a.supplier_id JOIN app_user u ON u.keycloak_id = a.supplier_id
                 LEFT JOIN app_user c ON c.keycloak_id = a.assigned_coordinator_id
            WHERE a.area_status <> 'NOT_SUBMITTED'
            UNION ALL
            SELECT 'BUYER', b.user_id, COALESCE(b.business_name, %1$s), b.business_type, b.user_id, %1$s,
                   b.verification_status, b.review_round, b.submitted_at, b.assigned_coordinator_id, %2$s
            FROM buyer b JOIN app_user u ON u.keycloak_id = b.user_id
                 LEFT JOIN app_user c ON c.keycloak_id = b.assigned_coordinator_id
            WHERE b.verification_status <> 'NOT_SUBMITTED'
            """.formatted(ReviewSql.name("u"), ReviewSql.name("c"));

    private final NamedParameterJdbcTemplate jdbc;

    public VerificationQueueRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Oldest submission first. Each filter is skipped when null. */
    public List<QueueRow> find(String subjectType, List<String> statuses, String assigneeId) {
        List<String> where = new ArrayList<>();
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (subjectType != null) {
            where.add("subject_type = :type");
            params.addValue("type", subjectType);
        }
        if (statuses != null && !statuses.isEmpty()) {
            where.add("status IN (:statuses)");
            params.addValue("statuses", statuses);
        }
        if (assigneeId != null) {
            where.add("assigned_coordinator_id = :assignee");
            params.addValue("assignee", assigneeId);
        }
        String sql = "SELECT * FROM (" + QUEUE + ") q" + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where))
                + " ORDER BY submitted_at NULLS LAST, subject_id";
        return jdbc.query(sql, params, (rs, i) -> new QueueRow(rs.getString("subject_type"), rs.getString("subject_id"),
                rs.getString("title"), rs.getString("kind"), rs.getString("owner_id"), rs.getString("owner_name"),
                rs.getString("status"), rs.getInt("review_round"), ReviewSql.instant(rs, "submitted_at"),
                rs.getString("assigned_coordinator_id"), rs.getString("assignee_name")));
    }
}
