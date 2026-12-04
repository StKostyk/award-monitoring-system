package ua.edu.chnu.awards.award.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.dto.DuplicateParameters;

/**
 * The duplicate model in force (story 3.4.6): the latest stored fit, the parameters shipped in
 * {@code duplicates/duplicate-model.json} before the first one.
 */
@Component
public final class DuplicateModel {

    static final String RESOURCE = "duplicates/duplicate-model.json";
    private static final int SHARE_SCALE = 5;

    private final DuplicateModelStore store;
    private final DuplicateFit shipped;
    private final AtomicReference<DuplicateParameters> current;

    /**
     * Reads the shipped parameters.
     *
     * @param store  the stored fits
     * @param mapper the JSON mapper
     */
    public DuplicateModel(DuplicateModelStore store, ObjectMapper mapper) {
        this.store = store;
        this.shipped = read(mapper);
        this.current = new AtomicReference<>(shipped.parameters());
    }

    /**
     * Uses the latest stored fit once the application is ready.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void atStart() {
        store.latest().ifPresent(current::set);
    }

    /**
     * Puts new parameters in force.
     *
     * @param parameters the parameters
     */
    public void use(DuplicateParameters parameters) {
        current.set(parameters);
    }

    /**
     * The probability that a pair is a duplicate (AC-6.2).
     *
     * @param levels the comparison vector
     * @return P(D | levels)
     */
    public double probability(List<Integer> levels) {
        return DuplicateModelUtils.probability(current.get(), levels);
    }

    /**
     * The shipped fit, used while the database has too few candidate pairs (AC-6.3).
     *
     * @return the shipped fit
     */
    public DuplicateFit shipped() {
        return shipped;
    }

    private static DuplicateFit read(ObjectMapper mapper) {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            JsonNode root = mapper.readTree(in);
            DuplicateParameters parameters = mapper.treeToValue(root.path("parameters"), DuplicateParameters.class);
            if (!parameters.classes().equals(DuplicateModelUtils.CLASSES)
                || !parameters.theta().keySet().containsAll(DuplicateModelUtils.FIELDS)) {
                throw new IllegalStateException("Shipped duplicate model has other classes or fields");
            }
            return new DuplicateFit(DuplicateFit.SHIPPED, root.path("pairs").asLong(),
                BigDecimal.valueOf(parameters.weights().get(0)).setScale(SHARE_SCALE, RoundingMode.HALF_UP),
                parameters, 0, null);
        } catch (IOException e) {
            throw new IllegalStateException("Shipped duplicate model is not readable", e);
        }
    }
}
