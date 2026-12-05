package ua.edu.chnu.awards.award.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/**
 * The SQL of the comparison vector of two awards of one block (story 3.4.6, AC-6.1), shared by the duplicate check
 * and the weekly fit.
 */
final class DuplicateSqlUtils {

    private static final String PAIRS = """
        select :columns,
               case when t.similarity >= 0.9 then 0 when t.similarity >= 0.7 then 1
                    when t.similarity >= 0.5 then 2 else 3 end as title_level,
               case when a.award_date = b.award_date then 0 when abs(a.award_date - b.award_date) <= 7 then 1
                    when abs(a.award_date - b.award_date) <= 366 then 2 else 3 end as date_level,
               case when coalesce(btrim(a.awarding_organization), '') = ''
                         or coalesce(btrim(b.awarding_organization), '') = '' then 3
                    when lower(regexp_replace(btrim(a.awarding_organization), '\\s+', ' ', 'g'))
                       = lower(regexp_replace(btrim(b.awarding_organization), '\\s+', ' ', 'g')) then 0
                    when similarity(lower(a.awarding_organization), lower(b.awarding_organization)) >= 0.8 then 1
                    else 2 end as issuer_level,
               case when a.category_id = b.category_id then 0 else 1 end as category_level,
               case when exists (select 1 from documents da
                                   join documents db on db.checksum_sha256 = da.checksum_sha256
                                  where da.award_id = a.award_id and db.award_id = b.award_id) then 0
                    else 1 end as file_level
          from awards a
          join awards b on b.award_id <> a.award_id
                       and (a.recipient_org_id is null and b.recipient_org_id is null and b.user_id = a.user_id
                         or b.recipient_org_id = a.recipient_org_id)
                       and (lower(b.title) % lower(a.title) or lower(b.title_uk) % lower(a.title_uk))
         cross join lateral (select greatest(coalesce(similarity(lower(a.title), lower(b.title)), 0),
                                             coalesce(similarity(lower(a.title_uk), lower(b.title_uk)), 0))
                                    as similarity) t
         where t.similarity >= 0.3 and :where
        """;

    private DuplicateSqlUtils() {
    }

    /**
     * The candidate pairs of one block with a title similarity of at least 0.3 and their comparison levels
     * ({@code title_level}, {@code date_level}, {@code issuer_level}, {@code category_level}, {@code file_level}).
     *
     * @param columns the other columns to select, of {@code a} (the award checked) and {@code b} (the other one)
     * @param where   the further condition on the pair
     * @return the query
     */
    static String pairs(String columns, String where) {
        return PAIRS.replace(":columns", columns).replace(":where", where);
    }

    /**
     * The comparison vector of the current row, one level per field in the order of the model fields.
     *
     * @param row the row of a query with the level columns
     * @return the levels
     * @throws SQLException when a column cannot be read
     */
    static List<Integer> levels(ResultSet row) throws SQLException {
        return List.of(row.getInt("title_level"), row.getInt("date_level"), row.getInt("issuer_level"),
            row.getInt("category_level"), row.getInt("file_level"));
    }
}
