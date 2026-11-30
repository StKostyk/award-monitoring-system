package ua.edu.chnu.awards.document.service;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * Compares the submitted award with what the readings of its documents suggested (AC-5.1): each suggested field is
 * {@code ACCEPTED}, {@code CORRECTED} or {@code CLEARED}, recorded once per document; a corrected awarding
 * organisation becomes the owner's alias vote (AC-5.2).
 */
@Component
@RequiredArgsConstructor
public class CorrectionRecorder {

    /** Key of the outcome in {@code parsed_metadata}. */
    public static final String OUTCOME = "outcome";
    /** Key of the suggestion a learned alias replaced, inside a stored field. */
    public static final String RECOGNISED = "recognised";

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final DocumentRepository documents;
    private final IssuerAliases aliases;

    /**
     * Records the outcome for every read document of the award that has none yet. Runs inside the submission.
     *
     * @param award the award being submitted
     */
    public void record(Award award) {
        Map<String, String> submitted = submitted(award);
        boolean voterFound = false;
        for (Document document : documents.findByAwardIdOrderByUploadedAtAscIdAsc(award.getId())) {
            Map<String, Object> metadata = document.getParsedMetadata();
            if (metadata.get("fields") instanceof Map<?, ?> fields && !fields.isEmpty()) {
                boolean voter = !voterFound && fields.containsKey(FieldExtractor.ISSUER);
                voterFound |= voter;
                if (!metadata.containsKey(OUTCOME)) {
                    Long voterId = voter ? award.getOwner().getId() : null;
                    document.addToMetadata(OUTCOME, outcome(fields, submitted, voterId));
                }
            }
        }
    }

    private Map<String, String> outcome(Map<?, ?> fields, Map<String, String> submitted, Long voterId) {
        Map<String, String> outcome = new LinkedHashMap<>();
        fields.forEach((key, field) -> {
            if (submitted.containsKey(key) && field instanceof Map<?, ?> suggestion
                && suggestion.get("value") instanceof String value) {
                String name = key.toString();
                FieldOutcome result = compare(value, submitted.get(name));
                outcome.put(name, result.name());
                if (result == FieldOutcome.CORRECTED && FieldExtractor.ISSUER.equals(name) && voterId != null) {
                    String recognised = suggestion.get(RECOGNISED) instanceof String text ? text : value;
                    aliases.vote(voterId, SimilarityUtils.normalise(recognised), comparable(submitted.get(name)));
                }
            }
        });
        return outcome;
    }

    private static Map<String, String> submitted(Award award) {
        Map<String, String> submitted = new HashMap<>();
        submitted.put(FieldExtractor.TITLE, award.getTitleUk());
        submitted.put(FieldExtractor.DESCRIPTION, award.getDescriptionUk());
        submitted.put(FieldExtractor.ISSUER, award.getAwardingOrganization());
        submitted.put(FieldExtractor.DATE, Objects.toString(award.getAwardDate(), null));
        return submitted;
    }

    private static FieldOutcome compare(String suggested, String submitted) {
        String value = comparable(submitted);
        if (value.isEmpty()) {
            return FieldOutcome.CLEARED;
        }
        return value.equals(comparable(suggested)) ? FieldOutcome.ACCEPTED : FieldOutcome.CORRECTED;
    }

    private static String comparable(String text) {
        return text == null ? ""
            : SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC)).replaceAll(" ").strip();
    }

    /**
     * What the owner did with one suggested field.
     */
    public enum FieldOutcome {
        /** Submitted as suggested. */
        ACCEPTED,
        /** Submitted with another value. */
        CORRECTED,
        /** Submitted empty. */
        CLEARED
    }
}
