package ua.edu.chnu.awards.user.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.user.dto.DashboardLayout;
import ua.edu.chnu.awards.user.dto.DashboardPreferences;

import lombok.RequiredArgsConstructor;

/**
 * Reads, stores and deletes the colour scheme and the dashboard layouts of a person.
 */
@Repository
@RequiredArgsConstructor
public class DashboardPreferenceQueries {

    private static final TypeReference<Map<String, DashboardLayout>> LAYOUTS = new TypeReference<>() {
    };

    private static final String FIND = """
        select color_scheme, layouts::text as layouts from dashboard_preferences where user_id = :userId
        """;

    private static final String UPSERT = """
        insert into dashboard_preferences (user_id, color_scheme, layouts, updated_at)
        values (:userId, :colorScheme, cast(:layouts as jsonb), now())
        on conflict (user_id)
        do update set color_scheme = excluded.color_scheme, layouts = excluded.layouts,
                      updated_at = excluded.updated_at
        """;

    private static final String MERGE = """
        insert into dashboard_preferences (user_id, color_scheme, layouts, updated_at)
        values (:userId, coalesce(:colorScheme, 'SYSTEM'), cast(:layouts as jsonb), now())
        on conflict (user_id)
        do update set color_scheme = coalesce(:colorScheme, dashboard_preferences.color_scheme),
                      layouts = (dashboard_preferences.layouts - cast(:reset as text[])) || excluded.layouts,
                      updated_at = excluded.updated_at
        returning color_scheme, layouts::text as layouts
        """;

    private static final String USER_ID = "userId";

    private static final String DELETE = "delete from dashboard_preferences where user_id = :userId";

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    /**
     * The stored choice of a person.
     *
     * @param userId the person
     * @return the scheme and the layouts, if the person ever saved a choice
     */
    public Optional<DashboardPreferences> find(long userId) {
        return jdbc.query(FIND, Map.of(USER_ID, userId), (row, index) -> preferences(row)).stream().findFirst();
    }

    /**
     * Stores the whole choice, inserting the row or replacing it.
     *
     * @param userId      the person
     * @param preferences a validated scheme and layouts
     */
    public void save(long userId, DashboardPreferences preferences) {
        jdbc.update(UPSERT, Map.of(USER_ID, userId, "colorScheme", preferences.colorScheme(),
            "layouts", write(preferences.layouts())));
    }

    /**
     * Changes the named fields in one statement and keeps the others, so a change from a stale page touches nothing
     * it does not name.
     *
     * @param userId      the person
     * @param colorScheme the new scheme, or null to keep the stored one ({@code SYSTEM} for a new row)
     * @param layouts     validated layouts that replace the stored layout of their dashboard
     * @param reset       dashboard names whose stored layout is removed, so they show their default
     * @return the stored choice after the change
     */
    public DashboardPreferences merge(long userId, String colorScheme, Map<String, DashboardLayout> layouts,
            Collection<String> reset) {
        MapSqlParameterSource parameters = new MapSqlParameterSource(USER_ID, userId)
            .addValue("colorScheme", colorScheme, Types.VARCHAR)
            .addValue("layouts", write(layouts))
            .addValue("reset", "{" + String.join(",", reset) + "}");
        return Objects.requireNonNull(jdbc.queryForObject(MERGE, parameters, (row, index) -> preferences(row)));
    }

    /**
     * Deletes the choice of a person.
     *
     * @param userId the person
     * @return the number of rows deleted
     */
    public int delete(long userId) {
        return jdbc.update(DELETE, Map.of(USER_ID, userId));
    }

    private DashboardPreferences preferences(ResultSet row) throws SQLException {
        try {
            return new DashboardPreferences(row.getString("color_scheme"),
                mapper.readValue(row.getString("layouts"), LAYOUTS));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Dashboard layouts cannot be read", e);
        }
    }

    private String write(Map<String, DashboardLayout> layouts) {
        try {
            return mapper.writeValueAsString(layouts);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Dashboard layouts cannot be written", e);
        }
    }
}
