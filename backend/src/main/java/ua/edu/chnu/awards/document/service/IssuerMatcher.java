package ua.edu.chnu.awards.document.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.organization.entity.Organization;
import ua.edu.chnu.awards.organization.service.OrganizationLookup;

/**
 * Finds the canonical name of an issuer in a recognised line: the active units of the university and the bodies of
 * {@code ocr/issuers.txt}, each in the nominative and, for listed bodies, the genitive (AC-3.3).
 */
@Component
public final class IssuerMatcher {

    /** Similarity from which a line names a known issuer. */
    public static final double MATCH_SIMILARITY = 0.85;
    /** Longest line compared with the issuers; longer lines are body text. */
    public static final int MAX_LINE = 300;

    private static final String LIST = "ocr/issuers.txt";
    private static final String SEPARATOR = "\\|";

    private final OrganizationLookup organizations;
    private final List<Issuer> listed;

    /**
     * Creates the matcher and reads the issuer list.
     *
     * @param organizations the units of the university
     */
    public IssuerMatcher(OrganizationLookup organizations) {
        this.organizations = organizations;
        this.listed = List.copyOf(read());
    }

    /**
     * The known issuers: the listed bodies and the active units of the university.
     *
     * @return the issuers, read once per document
     */
    public List<Issuer> issuers() {
        List<Issuer> candidates = new ArrayList<>(listed);
        organizations.findByActiveTrue().stream()
            .map(Organization::getNameUk)
            .filter(Objects::nonNull)
            .map(name -> new Issuer(name, null))
            .forEach(candidates::add);
        return candidates;
    }

    /**
     * Whether a learned alias may stand for a recognised issuer: it names a known issuer, and an owner's own alias
     * names the one the recognised text names, so an owner's vote cannot turn a different issuer into a match.
     *
     * @param alias the alias learned for the recognised text
     * @param recognised the issuer as read from the document
     * @return true when the alias may count as equal to the recognised issuer
     */
    public boolean standsFor(IssuerAliases.Alias alias, String recognised) {
        List<Issuer> issuers = issuers();
        Optional<Issuer> named = match(alias.value(), issuers).map(Match::issuer);
        if (named.isEmpty() || !alias.own()) {
            return named.isPresent();
        }
        return match(recognised, issuers).map(Match::issuer).equals(named);
    }

    /**
     * The known issuer a line names best, at {@link #MATCH_SIMILARITY} or more.
     *
     * @param issuers the known issuers
     * @param line the recognised line
     * @return the issuer and the similarity, empty when none is close enough
     */
    public static Optional<Match> match(String line, List<Issuer> issuers) {
        if (line == null || line.isBlank() || line.length() > MAX_LINE) {
            return Optional.empty();
        }
        return issuers.stream()
            .map(issuer -> new Match(issuer, issuer.similarity(line)))
            .filter(match -> match.similarity() >= MATCH_SIMILARITY)
            .max(Comparator.comparingDouble(Match::similarity));
    }

    /**
     * The similarity of a line to the nearest known issuer, without a floor.
     *
     * @param line    the recognised line
     * @param issuers the known issuers
     * @return 0 to 1, 0 without issuers or for a blank line or one longer than a name can be
     */
    public static double nearest(String line, List<Issuer> issuers) {
        if (line == null || line.isBlank() || line.length() > MAX_LINE) {
            return 0;
        }
        return issuers.stream()
            .mapToDouble(issuer -> issuer.genitive() == null ? SimilarityUtils.similarity(line, issuer.nominative())
                : Math.max(SimilarityUtils.similarity(line, issuer.nominative()),
                    SimilarityUtils.similarity(line, issuer.genitive())))
            .max()
            .orElse(0);
    }

    private static List<Issuer> read() {
        List<Issuer> issuers = new ArrayList<>();
        ClassPathResource resource = new ClassPathResource(LIST);
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String entry = line.strip();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    String[] forms = entry.split(SEPARATOR, 2);
                    issuers.add(new Issuer(forms[0].strip(), forms.length > 1 ? forms[1].strip() : null));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The issuer list " + LIST + " cannot be read", e);
        }
        return issuers;
    }

    /**
     * A known issuer.
     *
     * @param nominative the canonical name
     * @param genitive   the name in the genitive, null when not listed
     */
    public record Issuer(String nominative, String genitive) {

        /**
         * How alike a line is to either form of the name.
         *
         * @param line the recognised line
         * @return the higher similarity of the two forms
         */
        public double similarity(String line) {
            double nominal = SimilarityUtils.similarity(line, nominative, MATCH_SIMILARITY);
            return genitive == null ? nominal
                : Math.max(nominal, SimilarityUtils.similarity(line, genitive, MATCH_SIMILARITY));
        }
    }

    /**
     * A line matched to an issuer.
     *
     * @param issuer     the issuer
     * @param similarity 0.85 to 1
     */
    public record Match(Issuer issuer, double similarity) {
    }
}
