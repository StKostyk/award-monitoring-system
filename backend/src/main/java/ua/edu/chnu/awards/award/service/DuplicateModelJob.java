package ua.edu.chnu.awards.award.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.award.config.DuplicateProperties;
import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.service.DuplicateModelUtils.Fit;
import ua.edu.chnu.awards.award.service.DuplicateModelUtils.Pattern;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * The weekly fit of the duplicate model (AC-6.3): EM on the candidate pairs of the database when there are enough
 * of them and the fit is plausible, the shipped parameters otherwise; one stored row per run, put in force at once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DuplicateModelJob {

    private static final int SHARE_SCALE = 5;

    private final DuplicateModelStore store;
    private final DuplicateModel model;
    private final DuplicateProperties properties;
    private final TransactionTemplate transactions;

    /**
     * Runs the fit at the configured time.
     */
    @Scheduled(cron = "${app.duplicates.fit-cron:0 30 5 * * MON}", zone = "Europe/Kyiv")
    public void scheduled() {
        run();
    }

    /**
     * Fits, stores and uses the parameters.
     *
     * @return the stored fit
     */
    public DuplicateFit run() {
        DuplicateFit fit = Objects.requireNonNull(transactions.execute(status -> fit()));
        model.use(fit.parameters());
        log.info("Duplicate model {} on {} pairs, duplicate share {}", fit.source(), fit.pairs(), fit.matchShare());
        return fit;
    }

    private DuplicateFit fit() {
        store.lock();
        List<Pattern> patterns = store.patterns();
        long pairs = patterns.stream().mapToLong(Pattern::pairs).sum();
        DuplicateFit result = model.shipped();
        if (pairs >= properties.minPairs()) {
            Fit fitted = DuplicateModelUtils.fit(patterns);
            if (DuplicateModelUtils.plausible(fitted.parameters())) {
                result = new DuplicateFit(DuplicateFit.EM, pairs, BigDecimal.valueOf(fitted.parameters().weights()
                    .get(0)).setScale(SHARE_SCALE, RoundingMode.HALF_UP), fitted.parameters(), fitted.iterations(),
                    fitted.logLikelihood());
            } else {
                log.warn("Duplicate model fit on {} pairs refused: duplicate share {}, shipped parameters kept",
                    pairs, fitted.parameters().weights().get(0));
            }
        }
        store.insert(result);
        return result;
    }
}
