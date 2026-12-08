package ua.edu.chnu.awards.document.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.UnitBin;

/**
 * Fits the share of documents with a wrong field as a non-increasing function of the lowest field probability by
 * pool-adjacent-violators over the calibration bins (story 9.7.20). The fit is the weighted least-squares and
 * maximum-likelihood estimate under that order. Neighbouring bins whose shares rise or stay equal are pooled, so
 * the steps fall strictly and documents of one step have the same estimated error.
 */
public final class IsotonicErrorUtils {

    private IsotonicErrorUtils() {
    }

    /**
     * Fits the steps.
     *
     * @param bins the calibration documents by lowest field probability, in any order; empty bins are skipped
     * @return the steps, lowest probability and highest error first; empty without documents
     */
    public static List<ErrorStep> fit(List<UnitBin> bins) {
        Deque<ErrorStep> stack = new ArrayDeque<>();
        bins.stream().filter(bin -> bin.units() > 0).sorted(Comparator.comparing(UnitBin::lowest)).forEach(bin -> {
            ErrorStep step = new ErrorStep(bin.lowest(), bin.units(), bin.wrong());
            while (!stack.isEmpty() && notBelow(step, stack.peek())) {
                ErrorStep before = stack.pop();
                step = new ErrorStep(before.from(), before.units() + step.units(), before.wrong() + step.wrong());
            }
            stack.push(step);
        });
        List<ErrorStep> steps = new ArrayList<>(stack);
        return steps.reversed();
    }

    private static boolean notBelow(ErrorStep later, ErrorStep earlier) {
        return (long) later.wrong() * earlier.units() >= (long) earlier.wrong() * later.units();
    }
}
