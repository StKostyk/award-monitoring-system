package ua.edu.chnu.awards.award.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.stream.IntStream;

import ua.edu.chnu.awards.award.dto.DuplicateParameters;

/**
 * The Fellegi-Sunter duplicate model with latent classes (story 3.4.6, AC-6.2): the duplicate probability of a
 * comparison vector and the EM fit of the class weights and level probabilities on unlabelled pairs.
 */
public final class DuplicateModelUtils {

    /**
     * The comparison fields, in the order of a comparison vector.
     */
    public static final List<String> FIELDS = List.of("title", "date", "issuer", "category", "file");
    static final List<Integer> LEVELS = List.of(4, 4, 4, 2, 2);
    static final List<String> CLASSES = List.of("D", "S", "U");
    static final double TOLERANCE = 1e-6;
    static final int MAX_ITERATIONS = 300;
    static final int STARTS = 20;
    static final long START_SEED = 42L;
    private static final int SHARE_SCALE = 5;

    private static final int TITLE = 0;
    private static final int DATE = 1;
    private static final int TOP = 0;
    private static final int NEAR = 1;
    private static final double SEED = 0.1;
    private static final double MAX_SHARE = 0.5;

    private DuplicateModelUtils() {
    }

    /**
     * The probability that a pair is a duplicate: the duplicate class weight times its level probabilities over the
     * same sum for every class.
     *
     * @param parameters the model
     * @param levels     the comparison vector, one level per field
     * @return P(D | levels)
     */
    public static double probability(DuplicateParameters parameters, List<Integer> levels) {
        double[] joint = joint(parameters, levels);
        double total = 0;
        for (double value : joint) {
            total += value;
        }
        return total > 0 ? joint[0] / total : 0;
    }

    /**
     * Fits the model by EM from the heuristic start and 20 random starts drawn with a fixed seed.
     *
     * @param patterns the distinct comparison vectors with their pair counts
     * @return the fit
     */
    public static Fit fit(List<Pattern> patterns) {
        return fit(patterns, STARTS, START_SEED);
    }

    /**
     * Fits the model by EM with add-one smoothing from the heuristic start and from random responsibilities; each
     * run stops when the log-likelihood gains less than 1e-6 or after 300 iterations. The duplicate class is the one
     * with the most pairs at the top title level and a date within 7 days, so swapped classes come back in order and
     * a nearly empty class is never taken for it. The fit with the highest log-likelihood among those that pass
     * {@link #plausible(DuplicateParameters)} is kept, the heuristic start's fit when none passes.
     *
     * @param patterns the distinct comparison vectors with their pair counts
     * @param starts   the random starts next to the heuristic one
     * @param seed     the seed of the random starts
     * @return the fit
     */
    public static Fit fit(List<Pattern> patterns, int starts, long seed) {
        Fit heuristic = run(patterns, start(patterns, CLASSES.size()));
        Fit best = plausible(heuristic.parameters()) ? heuristic : null;
        SplittableRandom random = new SplittableRandom(seed);
        for (int s = 0; s < starts; s++) {
            Fit candidate = run(patterns, randomStart(patterns.size(), random));
            if (plausible(candidate.parameters())
                && (best == null || candidate.logLikelihood() > best.logLikelihood())) {
                best = candidate;
            }
        }
        return best == null ? heuristic : best;
    }

    private static Fit run(List<Pattern> patterns, double[]... responsibilities) {
        int classes = CLASSES.size();
        DuplicateParameters model = maximise(patterns, responsibilities);
        double previous = Double.NEGATIVE_INFINITY;
        int iterations = 0;
        while (iterations < MAX_ITERATIONS) {
            iterations++;
            double logLikelihood = 0;
            for (int p = 0; p < patterns.size(); p++) {
                double[] joint = joint(model, patterns.get(p).levels());
                double total = 0;
                for (double value : joint) {
                    total += value;
                }
                logLikelihood += patterns.get(p).pairs() * Math.log(total);
                for (int c = 0; c < classes; c++) {
                    responsibilities[p][c] = joint[c] / total;
                }
            }
            model = maximise(patterns, responsibilities);
            if (logLikelihood - previous < TOLERANCE) {
                break;
            }
            previous = logLikelihood;
        }
        long pairs = patterns.stream().mapToLong(Pattern::pairs).sum();
        return new Fit(ordered(model), pairs, iterations, logLikelihood(model, patterns));
    }

    /**
     * The duplicate class weight of fitted parameters as the stored share.
     *
     * @param parameters the parameters
     * @return the share, rounded half up to 5 places
     */
    public static BigDecimal matchShare(DuplicateParameters parameters) {
        return BigDecimal.valueOf(parameters.weights().get(0)).setScale(SHARE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Whether fitted parameters describe duplicates: the duplicate class has the top title level more often than the
     * unrelated class, a date within 7 days more often than the series and the unrelated classes, and a weight of
     * at most one half. A fit that fails is not put in force.
     *
     * @param parameters the fitted parameters, duplicate class first
     * @return true when the duplicate class is plausible
     */
    public static boolean plausible(DuplicateParameters parameters) {
        List<List<Double>> title = parameters.theta().get(FIELDS.get(TITLE));
        List<List<Double>> date = parameters.theta().get(FIELDS.get(DATE));
        int unrelated = parameters.weights().size() - 1;
        double near = date.get(0).get(TOP) + date.get(0).get(NEAR);
        return parameters.weights().get(0) <= MAX_SHARE && title.get(0).get(TOP) > title.get(unrelated).get(TOP)
            && IntStream.range(1, parameters.weights().size())
                .allMatch(c -> near > date.get(c).get(TOP) + date.get(c).get(NEAR));
    }

    private static double[] joint(DuplicateParameters parameters, List<Integer> levels) {
        int classes = parameters.weights().size();
        double[] joint = new double[classes];
        for (int c = 0; c < classes; c++) {
            double value = parameters.weights().get(c);
            for (int j = 0; j < FIELDS.size(); j++) {
                value *= parameters.theta().get(FIELDS.get(j)).get(c).get(levels.get(j));
            }
            joint[c] = value;
        }
        return joint;
    }

    private static double[][] start(List<Pattern> patterns, int classes) {
        double[][] responsibilities = new double[patterns.size()][classes];
        for (int p = 0; p < patterns.size(); p++) {
            List<Integer> levels = patterns.get(p).levels();
            boolean duplicate = levels.get(TITLE) == TOP && levels.get(DATE) <= NEAR;
            boolean series = levels.get(TITLE) <= NEAR && levels.get(DATE) > NEAR;
            int chosen = duplicate ? 0 : series ? 1 : 2;
            double total = SEED * (classes - 1) + 1;
            for (int c = 0; c < classes; c++) {
                responsibilities[p][c] = (c == chosen ? 1 : SEED) / total;
            }
        }
        return responsibilities;
    }

    private static double logLikelihood(DuplicateParameters model, List<Pattern> patterns) {
        double result = 0;
        for (Pattern pattern : patterns) {
            double total = 0;
            for (double value : joint(model, pattern.levels())) {
                total += value;
            }
            result += pattern.pairs() * Math.log(total);
        }
        return result;
    }

    private static double[][] randomStart(int patterns, SplittableRandom random) {
        int classes = CLASSES.size();
        double[][] responsibilities = new double[patterns][classes];
        for (int p = 0; p < patterns; p++) {
            double total = 0;
            for (int c = 0; c < classes; c++) {
                responsibilities[p][c] = -Math.log(1 - random.nextDouble());
                total += responsibilities[p][c];
            }
            for (int c = 0; c < classes; c++) {
                responsibilities[p][c] /= total;
            }
        }
        return responsibilities;
    }

    private static DuplicateParameters maximise(List<Pattern> patterns, double[]... responsibilities) {
        int classes = CLASSES.size();
        double[] mass = new double[classes];
        for (int p = 0; p < patterns.size(); p++) {
            for (int c = 0; c < classes; c++) {
                mass[c] += patterns.get(p).pairs() * responsibilities[p][c];
            }
        }
        double all = 0;
        for (double value : mass) {
            all += value;
        }
        Map<String, List<List<Double>>> theta = new LinkedHashMap<>();
        for (int j = 0; j < FIELDS.size(); j++) {
            int levels = LEVELS.get(j);
            double[][] counts = new double[classes][levels];
            for (int p = 0; p < patterns.size(); p++) {
                int level = patterns.get(p).levels().get(j);
                for (int c = 0; c < classes; c++) {
                    counts[c][level] += patterns.get(p).pairs() * responsibilities[p][c];
                }
            }
            List<List<Double>> rows = new ArrayList<>();
            for (int c = 0; c < classes; c++) {
                rows.add(smoothed(counts[c], mass[c]));
            }
            theta.put(FIELDS.get(j), rows);
        }
        double total = all;
        List<Double> weights = IntStream.range(0, classes).mapToObj(c -> total > 0 ? mass[c] / total : 0.0).toList();
        return new DuplicateParameters(CLASSES, weights, theta);
    }

    private static List<Double> smoothed(double[] counts, double mass) {
        List<Double> row = new ArrayList<>(counts.length);
        for (double count : counts) {
            row.add((count + 1) / (mass + counts.length));
        }
        return row;
    }

    private static DuplicateParameters ordered(DuplicateParameters model) {
        Map<String, List<List<Double>>> theta = model.theta();
        int classes = model.weights().size();
        int first = IntStream.range(0, classes).boxed()
            .max(Comparator.comparingDouble(c -> theta.get(FIELDS.get(TITLE)).get(c).get(TOP)
                * (theta.get(FIELDS.get(DATE)).get(c).get(TOP) + theta.get(FIELDS.get(DATE)).get(c).get(NEAR))
                * model.weights().get(c)))
            .orElse(0);
        List<Integer> order = new ArrayList<>(List.of(first));
        IntStream.range(0, classes).filter(c -> c != first).boxed()
            .sorted(Comparator.comparingDouble((Integer c) -> theta.get(FIELDS.get(TITLE)).get(c).get(TOP)).reversed())
            .forEach(order::add);
        Map<String, List<List<Double>>> sorted = new LinkedHashMap<>();
        theta.forEach((field, rows) -> sorted.put(field, order.stream().map(rows::get).toList()));
        return new DuplicateParameters(model.classes(), order.stream().map(model.weights()::get).toList(), sorted);
    }

    /**
     * A distinct comparison vector and the number of pairs that have it.
     *
     * @param levels one level per field
     * @param pairs  the pairs
     */
    public record Pattern(List<Integer> levels, long pairs) {

        /**
         * Copies the levels.
         */
        public Pattern {
            levels = List.copyOf(levels);
        }
    }

    /**
     * The result of an EM fit.
     *
     * @param parameters    the fitted model, duplicate class first
     * @param pairs         the pairs it was fitted on
     * @param iterations    the EM iterations
     * @param logLikelihood the final log-likelihood
     */
    public record Fit(DuplicateParameters parameters, long pairs, int iterations, double logLikelihood) {
    }
}
