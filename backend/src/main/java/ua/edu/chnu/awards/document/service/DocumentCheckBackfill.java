package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import ua.edu.chnu.awards.award.entity.Award;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Computes, once at start, the document check of the pending awards with a certificate or diploma that have none
 * yet (the awards submitted before the check existed, PRD 3.3, migration V059) or whose check was computed with
 * another field model version or switch (AC-4.3, migration V061).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentCheckBackfill {

    private static final String UNCHECKED = """
        select a.award_id from awards a
         where a.status = 'PENDING'
           and (a.document_check is null or a.document_check_model is distinct from :model)
           and exists (select 1 from documents d where d.award_id = a.award_id
                        and d.document_type in ('CERTIFICATE', 'DIPLOMA'))
         order by a.award_id
        """;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final EntityManager entityManager;
    private final DocumentCheck check;
    private final FieldModel model;

    /**
     * Runs the backfill once the application is ready.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void atStart() {
        int checked = backfill();
        if (checked > 0) {
            log.info("Document check computed for {} pending awards (field model {})", checked, model.version());
        }
    }

    /**
     * Computes the check of every pending award with a certificate or diploma and no check or a check of another
     * field model version, each in its own transaction.
     *
     * @return the number of awards checked
     */
    public int backfill() {
        List<Long> awardIds = jdbc.queryForList(UNCHECKED, Map.of("model", model.version()), Long.class);
        awardIds.forEach(awardId -> transactions.executeWithoutResult(status -> {
            Award award = entityManager.find(Award.class, awardId);
            if (award != null) {
                check.refresh(award);
            }
        }));
        return awardIds.size();
    }
}
