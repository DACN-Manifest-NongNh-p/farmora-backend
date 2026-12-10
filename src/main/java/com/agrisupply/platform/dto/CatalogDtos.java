package com.agrisupply.platform.dto;

import java.math.BigDecimal;
import java.util.List;

/** The shared catalogs of M02 (data specification §5), as the frontend reads them. */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record Category(String code, String name, String storageType) {
    }

    public record Unit(String code, String name, String symbol, String category, BigDecimal conversionFactor,
                       int decimalPrecision, boolean baseUnit) {
    }

    public record Variety(long id, String crop, String name, String originRegion, Integer typicalGrowthDays) {
    }

    public record Grade(String crop, String code, String name, int rank, BigDecimal defectTolerancePercent) {
    }

    public record QualityAttribute(String crop, String name, String valueType, String unit, BigDecimal min, BigDecimal max,
                                   boolean required, String evaluationMethod) {
    }

    public record Standard(String code, String name, String issuingAuthority, String scope, boolean requiresCertificate,
                           Integer validityMonths, List<String> crops) {
    }

    public record Zone(String code, String name, String regionGroup, String provinces, List<String> allowedDestinations,
                       Integer transitLeadTimeHours, List<String> crops) {
    }

    public record Catalog(List<Category> categories, List<Unit> units, List<Variety> varieties, List<Grade> grades,
                          List<QualityAttribute> qualityAttributes, List<Standard> standards, List<Zone> zones) {
    }
}
