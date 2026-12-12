package com.agrisupply.platform.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Evidence of a supplier identity, a production area or a buyer. A document is either a stored file (DocumentStorage) or its declared details. */
@Repository
public class VerificationDocumentRepository {

    /** Which documents: the table and the column that names their owner. */
    public enum Scope {
        SUPPLIER("verification_document", "supplier_id"),
        AREA("verification_document", "production_area_id"),
        BUYER("buyer_verification_document", "buyer_id");

        final String table;
        final String ownerColumn;

        Scope(String table, String ownerColumn) {
            this.table = table;
            this.ownerColumn = ownerColumn;
        }

        boolean hasDescription() {
            return this == BUYER;
        }
    }

    /** owner is the supplier or buyer user id, or the area id as text. */
    public record DocumentRow(UUID id, String owner, String documentType, String fileName, String fileUrl,
                              String contentType, long sizeBytes, String description, Instant uploadedAt,
                              Instant removedAt, String status, String reviewedBy, Instant reviewedAt, String reviewNote,
                              Map<String, String> details) {

        public boolean hasFile() {
            return fileUrl != null;
        }

        /** How the document is named in the history: its file name, or its type when it was declared. */
        public String label() {
            return fileName != null ? documentType + ": " + fileName : documentType;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final NamedParameterJdbcTemplate jdbc;

    public VerificationDocumentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** owner is a String user id, or the area's UUID. */
    public UUID insert(Scope scope, Object owner, String documentType, String fileName, String fileUrl, String contentType,
                       long sizeBytes, String description) {
        String columns = scope.ownerColumn + ", document_type, file_name, file_url, content_type, size_bytes"
                + (scope.hasDescription() ? ", description" : "");
        String values = ":owner, :type, :name, :url, :contentType, :size" + (scope.hasDescription() ? ", :description" : "");
        return jdbc.queryForObject("INSERT INTO " + scope.table + " (" + columns + ") VALUES (" + values + ") RETURNING id",
                new MapSqlParameterSource("owner", owner).addValue("type", documentType).addValue("name", fileName)
                        .addValue("url", fileUrl).addValue("contentType", contentType).addValue("size", sizeBytes)
                        .addValue("description", description, Types.VARCHAR), UUID.class);
    }

    /** A document declared as typed fields, not a file. */
    public UUID insertDeclared(Scope scope, Object owner, String documentType, Map<String, String> details) {
        String json;
        try {
            json = JSON.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return jdbc.queryForObject("INSERT INTO " + scope.table + " (" + scope.ownerColumn + ", document_type, details) "
                        + "VALUES (:owner, :type, CAST(:details AS jsonb)) RETURNING id",
                new MapSqlParameterSource("owner", owner).addValue("type", documentType).addValue("details", json), UUID.class);
    }

    /** The documents in use (not removed), oldest first. */
    public List<DocumentRow> active(Scope scope, Object owner) {
        return jdbc.query(select(scope) + " WHERE " + scope.ownerColumn + " = :owner AND removed_at IS NULL ORDER BY uploaded_at",
                new MapSqlParameterSource("owner", owner), (rs, i) -> row(rs, scope));
    }

    public Optional<DocumentRow> find(Scope scope, UUID id) {
        return jdbc.query(select(scope) + " WHERE id = :id", new MapSqlParameterSource("id", id), (rs, i) -> row(rs, scope))
                .stream().findFirst();
    }

    /** Documents stay in the database once uploaded; removing one only takes it out of use (DR-G06). */
    public void markRemoved(Scope scope, UUID id) {
        jdbc.update("UPDATE " + scope.table + " SET removed_at = now() WHERE id = :id AND removed_at IS NULL",
                new MapSqlParameterSource("id", id));
    }

    public void review(Scope scope, UUID id, String status, String coordinatorId, String note) {
        jdbc.update("UPDATE " + scope.table + " SET doc_status = :status, reviewed_by = :coordinator, reviewed_at = now(), "
                        + "review_note = :note WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("status", status).addValue("coordinator", coordinatorId)
                        .addValue("note", note, Types.VARCHAR));
    }

    private static String select(Scope scope) {
        return "SELECT *, " + scope.ownerColumn + "::text AS owner_key" + (scope.hasDescription() ? "" : ", NULL AS description")
                + " FROM " + scope.table;
    }

    private static DocumentRow row(ResultSet rs, Scope scope) throws SQLException {
        return new DocumentRow(rs.getObject("id", UUID.class), rs.getString("owner_key"), rs.getString("document_type"),
                rs.getString("file_name"), rs.getString("file_url"), rs.getString("content_type"), rs.getLong("size_bytes"),
                rs.getString("description"), ReviewSql.instant(rs, "uploaded_at"), ReviewSql.instant(rs, "removed_at"),
                rs.getString("doc_status"), rs.getString("reviewed_by"), ReviewSql.instant(rs, "reviewed_at"),
                rs.getString("review_note"), details(rs.getString("details")));
    }

    private static Map<String, String> details(String json) {
        if (json == null) {
            return null;
        }
        try {
            return JSON.readValue(json, new TypeReference<LinkedHashMap<String, String>>() { });
        } catch (JsonProcessingException e) {
            return Map.of();
        }
    }
}
