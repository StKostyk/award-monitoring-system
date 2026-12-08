package ua.edu.chnu.awards.document.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The (field, rule) lookup of a field model file (family {@code lookup}, 9.7.22): the training share of wrong
 * readings per cell, the overall share for a cell it has not seen. A field or rule outside the one-hot categories
 * of the file falls into the empty category, as in the study.
 */
final class FieldLookup implements FieldModelDefinition.RawModel {

    private static final String FIELD = "field";
    private static final String RULE = "rule";

    private final Set<String> fields = new HashSet<>();
    private final Set<String> rules = new HashSet<>();
    private final Map<String, Double> cells = new HashMap<>();
    private final double overall;

    private FieldLookup(JsonNode parameters, List<FieldModelDefinition.Feature> features) {
        for (FieldModelDefinition.Feature feature : features) {
            if (FIELD.equals(feature.column())) {
                fields.add(feature.value());
            } else if (RULE.equals(feature.column())) {
                rules.add(feature.value());
            }
        }
        this.overall = share(parameters.path("overall"), "overall");
        readCells(parameters.path("cells"));
    }

    /**
     * Reads the parameters of a lookup file.
     *
     * @param parameters the parameters node
     * @param features   the one-hot features naming the field and rule categories
     * @return the lookup
     * @throws IllegalArgumentException when a share is missing or outside 0 to 1, or a cell is incomplete
     */
    static FieldLookup of(JsonNode parameters, List<FieldModelDefinition.Feature> features) {
        return new FieldLookup(parameters, features);
    }

    @Override
    public double wrong(String field, double confidence, Map<String, ?> values) {
        String fieldKey = fields.contains(field) ? field : "";
        Object rule = values.get(RULE);
        String ruleKey = rule instanceof String text && rules.contains(text) ? text : "";
        return cells.getOrDefault(key(fieldKey, ruleKey), overall);
    }

    private void readCells(JsonNode node) {
        if (!node.isArray()) {
            throw new IllegalArgumentException("cells are missing");
        }
        for (JsonNode cell : node) {
            if (!cell.path(FIELD).isTextual() || !cell.path(RULE).isTextual()) {
                throw new IllegalArgumentException("a cell needs a field and a rule");
            }
            cells.put(key(cell.path(FIELD).asText(), cell.path(RULE).asText()), share(cell.path("wrong"), "wrong"));
        }
    }

    private static String key(String field, String rule) {
        return field + '\u0000' + rule;
    }

    private static double share(JsonNode node, String name) {
        if (!node.isNumber() || node.doubleValue() < 0 || node.doubleValue() > 1) {
            throw new IllegalArgumentException(name + " must be a share from 0 to 1");
        }
        return node.doubleValue();
    }
}
