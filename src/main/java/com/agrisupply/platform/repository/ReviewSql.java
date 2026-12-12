package com.agrisupply.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Review columns shared by supplier, production_area and buyer, and small JDBC helpers. */
public final class ReviewSql {

    private ReviewSql() {
    }

    /** The review state of one request. assigneeName is read only. */
    public record Review(String status, int round, Instant submittedAt, String assigneeId, String assigneeName,
                         Instant assignedAt, Instant verifiedAt, String note) {
    }

    /** Display name of the app_user row behind alias: "first last", or the username. */
    static String name(String alias) {
        return "COALESCE(NULLIF(TRIM(CONCAT_WS(' ', %1$s.first_name, %1$s.last_name)), ''), %1$s.username)".formatted(alias);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    static MapSqlParameterSource timestamp(MapSqlParameterSource params, String name, Instant value) {
        return params.addValue(name, value == null ? null : Timestamp.from(value), Types.TIMESTAMP);
    }

    /** Reads the review columns; the query names the assignee's display name assignee_name. */
    static Review review(ResultSet rs, String statusColumn) throws SQLException {
        return new Review(rs.getString(statusColumn), rs.getInt("review_round"), instant(rs, "submitted_at"),
                rs.getString("assigned_coordinator_id"), rs.getString("assignee_name"), instant(rs, "assigned_at"),
                instant(rs, "verified_at"), rs.getString("verification_note"));
    }

    static void save(NamedParameterJdbcTemplate jdbc, String table, String statusColumn, String keyColumn, Object key, Review review) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("key", key)
                .addValue("status", review.status())
                .addValue("round", review.round())
                .addValue("assignee", review.assigneeId(), Types.VARCHAR)
                .addValue("note", review.note(), Types.VARCHAR);
        timestamp(params, "submittedAt", review.submittedAt());
        timestamp(params, "assignedAt", review.assignedAt());
        timestamp(params, "verifiedAt", review.verifiedAt());
        jdbc.update("UPDATE " + table + " SET " + statusColumn + " = :status, review_round = :round, submitted_at = :submittedAt, "
                + "assigned_coordinator_id = :assignee, assigned_at = :assignedAt, verified_at = :verifiedAt, "
                + "verification_note = :note, updated_at = now() WHERE " + keyColumn + " = :key", params);
    }
}
