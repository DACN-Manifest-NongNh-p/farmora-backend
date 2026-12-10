package com.agrisupply.platform.service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.agrisupply.platform.dto.CatalogDtos.Catalog;
import com.agrisupply.platform.dto.CatalogDtos.Category;
import com.agrisupply.platform.dto.CatalogDtos.Grade;
import com.agrisupply.platform.dto.CatalogDtos.QualityAttribute;
import com.agrisupply.platform.dto.CatalogDtos.Standard;
import com.agrisupply.platform.dto.CatalogDtos.Unit;
import com.agrisupply.platform.dto.CatalogDtos.Variety;
import com.agrisupply.platform.dto.CatalogDtos.Zone;

/**
 * Reads the active entries of the M02 catalogs (crop categories, units, varieties, quality grades,
 * attributes and standards, delivery zones). Crop types are the product catalog ({@link ProductService}).
 */
@Service
public class CatalogService {

    private final JdbcTemplate jdbc;

    public CatalogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Catalog catalog() {
        List<Category> categories = jdbc.query(
                "SELECT category_code, category_name, default_storage_type FROM crop_category WHERE is_active ORDER BY id",
                (rs, i) -> new Category(rs.getString(1), rs.getString(2), rs.getString(3)));

        List<Unit> units = jdbc.query(
                "SELECT unit_code, unit_name, symbol, unit_category, conversion_factor, decimal_precision, is_base_unit "
                        + "FROM measurement_unit WHERE is_active ORDER BY unit_category, conversion_factor",
                (rs, i) -> new Unit(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                        rs.getInt(6), rs.getBoolean(7)));

        List<Variety> varieties = jdbc.query(
                "SELECT v.id, p.name, v.variety_name, v.origin_region, v.typical_growth_days FROM variety v "
                        + "JOIN product p ON p.id = v.product_id WHERE v.is_active AND p.active ORDER BY p.sort_order, v.variety_name",
                (rs, i) -> new Variety(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        (Integer) rs.getObject(5)));

        List<Grade> grades = jdbc.query(
                "SELECT p.name, g.grade_code, g.grade_name, g.grade_rank, g.defect_tolerance_percent FROM quality_grade g "
                        + "JOIN product p ON p.id = g.product_id WHERE g.is_active AND p.active ORDER BY p.sort_order, g.grade_rank",
                (rs, i) -> new Grade(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getBigDecimal(5)));

        List<QualityAttribute> attributes = jdbc.query(
                "SELECT p.name, a.attribute_name, a.value_type, u.symbol, a.min_allowed_value, a.max_allowed_value, a.is_required, "
                        + "a.evaluation_method FROM quality_attribute a JOIN product p ON p.id = a.product_id "
                        + "LEFT JOIN measurement_unit u ON u.id = a.unit_id WHERE p.active ORDER BY p.sort_order, a.id",
                (rs, i) -> new QualityAttribute(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBoolean(7), rs.getString(8)));

        Map<Long, List<String>> standardCrops = pairs(
                "SELECT ps.standard_id, p.name FROM product_standard ps JOIN product p ON p.id = ps.product_id WHERE p.active");
        List<Standard> standards = jdbc.query(
                "SELECT id, standard_code, standard_name, issuing_authority, standard_scope, requires_certificate_doc, validity_months "
                        + "FROM quality_standard WHERE is_active ORDER BY id",
                (rs, i) -> new Standard(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6),
                        (Integer) rs.getObject(7), standardCrops.getOrDefault(rs.getLong(1), List.of())));

        Map<Long, List<String>> zoneCrops = pairs(
                "SELECT pz.zone_id, p.name FROM product_zone pz JOIN product p ON p.id = pz.product_id WHERE p.active");
        List<Zone> zones = jdbc.query(
                "SELECT id, zone_code, zone_name, region_group, provinces, allowed_destination_zones, transit_lead_time_hours "
                        + "FROM delivery_zone WHERE is_active ORDER BY id",
                (rs, i) -> new Zone(rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), split(rs.getString(6)),
                        (Integer) rs.getObject(7), zoneCrops.getOrDefault(rs.getLong(1), List.of())));

        return new Catalog(categories, units, varieties, grades, attributes, standards, zones);
    }

    private Map<Long, List<String>> pairs(String sql) {
        return jdbc.query(sql, (rs, i) -> Map.entry(rs.getLong(1), rs.getString(2))).stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    private static List<String> split(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(",")).map(String::strip).filter(value -> !value.isEmpty()).toList();
    }
}
