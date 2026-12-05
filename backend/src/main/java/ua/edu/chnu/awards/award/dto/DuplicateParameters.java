package ua.edu.chnu.awards.award.dto;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The parameters of the duplicate model (story 3.4.6, AC-6.2): the latent classes, duplicate first, their weights
 * and, per comparison field, the probability of each level within each class.
 *
 * @param classes the class names, {@code D} first
 * @param weights the class weights, in the order of the classes
 * @param theta   per field, one row of level probabilities per class
 */
public record DuplicateParameters(List<String> classes, List<Double> weights,
                                  Map<String, List<List<Double>>> theta) {

    /**
     * Copies the lists.
     */
    public DuplicateParameters {
        classes = List.copyOf(classes);
        weights = List.copyOf(weights);
        theta = copy(theta);
    }

    @Override
    public List<String> classes() {
        return List.copyOf(classes);
    }

    @Override
    public List<Double> weights() {
        return List.copyOf(weights);
    }

    @Override
    public Map<String, List<List<Double>>> theta() {
        return Map.copyOf(theta);
    }

    private static Map<String, List<List<Double>>> copy(Map<String, List<List<Double>>> theta) {
        return Map.copyOf(theta.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
            entry -> entry.getValue().stream().map(List::copyOf).toList())));
    }
}
