package com.toolcnc.api.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

@Component
@RequiredArgsConstructor
@Slf4j
public class LocationDataSeeder implements ApplicationRunner {

    private static final String PROVINCES_RESOURCE = "data/locations/province-city.json";
    private static final String WARDS_RESOURCE = "data/locations/commune-ward.json";
    private static final int BATCH_SIZE = 500;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        List<ProvinceRecord> provinces = readProvinces();
        List<WardRecord> wards = readWards(provinces);
        validateData(provinces, wards);

        if (databaseMatches(provinces, wards)) {
            log.info("Province and ward data already matches the bundled dataset");
            return;
        }

        jdbcTemplate.update("DELETE FROM wards");
        jdbcTemplate.update("DELETE FROM provinces");

        jdbcTemplate.batchUpdate(
                "INSERT INTO provinces (code, name, full_name, code_name, division_type, phone_code) VALUES (?, ?, ?, ?, ?, ?)",
                provinces,
                BATCH_SIZE,
                (statement, province) -> {
                    statement.setString(1, province.code());
                    statement.setString(2, province.name());
                    statement.setString(3, province.fullName());
                    statement.setString(4, province.codeName());
                    statement.setString(5, province.divisionType());
                    statement.setInt(6, province.phoneCode());
                });

        jdbcTemplate.batchUpdate(
                "INSERT INTO wards (code, name, full_name, code_name, province_code, division_type) VALUES (?, ?, ?, ?, ?, ?)",
                wards,
                BATCH_SIZE,
                (statement, ward) -> {
                    statement.setString(1, ward.code());
                    statement.setString(2, ward.name());
                    statement.setString(3, ward.fullName());
                    statement.setString(4, ward.codeName());
                    statement.setString(5, ward.provinceCode());
                    statement.setString(6, ward.divisionType());
                });

        log.info("Imported {} provinces and {} wards", provinces.size(), wards.size());
    }

    private List<ProvinceRecord> readProvinces() throws IOException {
        JsonNode root = readArray(PROVINCES_RESOURCE);
        List<ProvinceRecord> provinces = new ArrayList<>();
        for (JsonNode node : root) {
            String name = requiredText(node, "name");
            provinces.add(new ProvinceRecord(
                    requiredText(node, "code"),
                    name,
                    name,
                    requiredText(node, "codename"),
                    requiredText(node, "division_type"),
                    requiredInteger(node, "phone_code")));
        }
        return provinces;
    }

    private List<WardRecord> readWards(List<ProvinceRecord> provinces) throws IOException {
        Map<String, ProvinceRecord> provincesByCode = indexByCode(provinces, ProvinceRecord::code);
        JsonNode root = readArray(WARDS_RESOURCE);
        List<WardRecord> wards = new ArrayList<>();
        Set<String> seenProvinceCodes = new HashSet<>();

        for (JsonNode provinceNode : root) {
            String provinceCode = requiredText(provinceNode, "code");
            if (!seenProvinceCodes.add(provinceCode)) {
                throw new IllegalStateException("Duplicate province group in ward dataset: " + provinceCode);
            }
            ProvinceRecord province = provincesByCode.get(provinceCode);
            if (province == null) {
                throw new IllegalStateException("Ward dataset contains unknown province code: " + provinceCode);
            }
            if (!province.name().equals(requiredText(provinceNode, "name"))) {
                throw new IllegalStateException("Province name differs between source files for code: " + provinceCode);
            }
            if (!province.codeName().equals(requiredText(provinceNode, "codename"))
                    || !province.divisionType().equals(requiredText(provinceNode, "division_type"))
                    || !province.phoneCode().equals(requiredInteger(provinceNode, "phone_code"))) {
                throw new IllegalStateException("Province metadata differs between source files for code: " + provinceCode);
            }

            JsonNode wardNodes = provinceNode.path("wards");
            if (!wardNodes.isArray()) {
                throw new IllegalStateException("Expected wards array for province code: " + provinceCode);
            }

            for (JsonNode wardNode : wardNodes) {
                String wardProvinceCode = requiredText(wardNode, "province_code");
                if (!provinceCode.equals(wardProvinceCode)) {
                    throw new IllegalStateException("Ward has an inconsistent province_code: " + requiredText(wardNode, "code"));
                }

                String name = requiredText(wardNode, "name");
                wards.add(new WardRecord(
                        requiredText(wardNode, "code"),
                        name,
                        name,
                        requiredText(wardNode, "codename"),
                        provinceCode,
                        requiredText(wardNode, "division_type")));
            }
        }

        if (seenProvinceCodes.size() != provincesByCode.size()) {
            throw new IllegalStateException("Province codes do not match between the source files");
        }
        return wards;
    }

    private JsonNode readArray(String resourcePath) throws IOException {
        JsonNode root;
        try (var input = new ClassPathResource(resourcePath).getInputStream()) {
            root = objectMapper.readTree(input);
        }
        if (root == null || !root.isArray()) {
            throw new IllegalStateException("Expected a JSON array in " + resourcePath);
        }
        return root;
    }

    private String requiredText(JsonNode node, String fieldName) {
        JsonNode value = node.get(fieldName);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new IllegalStateException("Missing required field '" + fieldName + "' in location dataset");
        }
        return value.asText();
    }

    private Integer requiredInteger(JsonNode node, String fieldName) {
        JsonNode value = node.get(fieldName);
        if (value == null || !value.canConvertToInt()) {
            throw new IllegalStateException("Missing or invalid integer field '" + fieldName + "' in location dataset");
        }
        return value.intValue();
    }

    private void validateData(List<ProvinceRecord> provinces, List<WardRecord> wards) {
        if (provinces.isEmpty() || wards.isEmpty()) {
            throw new IllegalStateException("Province and ward datasets must not be empty");
        }
        ensureUniqueCodes(provinces, ProvinceRecord::code, "province");
        ensureUniqueCodes(wards, WardRecord::code, "ward");
    }

    private <T> void ensureUniqueCodes(List<T> records, Function<T, String> code, String label) {
        Set<String> codes = new HashSet<>();
        for (T record : records) {
            if (!codes.add(code.apply(record))) {
                throw new IllegalStateException("Duplicate " + label + " code: " + code.apply(record));
            }
        }
    }

    private boolean databaseMatches(List<ProvinceRecord> provinces, List<WardRecord> wards) {
        List<ProvinceRecord> savedProvinces = jdbcTemplate.query(
                "SELECT code, name, full_name, code_name, division_type, phone_code FROM provinces",
                (resultSet, rowNum) -> new ProvinceRecord(
                        resultSet.getString("code"),
                        resultSet.getString("name"),
                        resultSet.getString("full_name"),
                        resultSet.getString("code_name"),
                        resultSet.getString("division_type"),
                        resultSet.getInt("phone_code")));
        List<WardRecord> savedWards = jdbcTemplate.query(
                "SELECT code, name, full_name, code_name, province_code, division_type FROM wards",
                (resultSet, rowNum) -> new WardRecord(
                        resultSet.getString("code"),
                        resultSet.getString("name"),
                        resultSet.getString("full_name"),
                        resultSet.getString("code_name"),
                        resultSet.getString("province_code"),
                        resultSet.getString("division_type")));

        return indexByCode(provinces, ProvinceRecord::code)
                .equals(indexByCode(savedProvinces, ProvinceRecord::code))
                && indexByCode(wards, WardRecord::code)
                .equals(indexByCode(savedWards, WardRecord::code));
    }

    private <T> Map<String, T> indexByCode(List<T> records, Function<T, String> code) {
        Map<String, T> indexed = new HashMap<>();
        for (T record : records) {
            indexed.put(code.apply(record), record);
        }
        return indexed;
    }

    private record ProvinceRecord(
            String code,
            String name,
            String fullName,
            String codeName,
            String divisionType,
            Integer phoneCode) {
    }

    private record WardRecord(
            String code,
            String name,
            String fullName,
            String codeName,
            String provinceCode,
            String divisionType) {
    }
}
