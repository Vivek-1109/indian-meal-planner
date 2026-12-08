package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.recipe.model.MealType;
import com.indianmealplanner.recipe.model.RecipeRole;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Parameterized native SQL search for published recipes supporting GIN array filters and alias exclusions.
 */
@Repository
public class RecipeSearchRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public RecipeSearchRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public SearchResult searchPublished(SearchCriteria criteria) {
        StringBuilder where = new StringBuilder(" WHERE r.published = TRUE ");
        MapSqlParameterSource params = new MapSqlParameterSource();

        if (criteria.query() != null && !criteria.query().isBlank()) {
            params.addValue("q", "%" + criteria.query().trim().toLowerCase(Locale.ROOT) + "%");
            where.append("""
                     AND (
                         LOWER(r.name) LIKE :q
                         OR LOWER(COALESCE(r.description, '')) LIKE :q
                         OR EXISTS (
                             SELECT 1 FROM recipe_ingredients ri
                             JOIN ingredients i ON i.id = ri.ingredient_id
                             LEFT JOIN ingredient_aliases ia ON ia.ingredient_id = i.id
                             WHERE ri.recipe_id = r.id
                               AND (LOWER(i.name) LIKE :q OR LOWER(ia.alias) LIKE :q)
                         )
                     )
                    """);
        }

        if (criteria.role() != null) {
            params.addValue("role", criteria.role().name());
            where.append(" AND r.role = :role ");
        }

        if (criteria.mealType() != null) {
            params.addValue("mealType", criteria.mealType().name());
            where.append(" AND :mealType = ANY(r.meal_types) ");
        }

        if (criteria.cuisine() != null && !criteria.cuisine().isBlank()) {
            params.addValue("cuisine", criteria.cuisine().trim().toLowerCase(Locale.ROOT));
            where.append(" AND LOWER(r.cuisine) = :cuisine ");
        }

        if (criteria.maxMinutes() != null) {
            params.addValue("maxMinutes", criteria.maxMinutes());
            where.append(" AND (r.prep_min + r.cook_min) <= :maxMinutes ");
        }

        if (criteria.maxSpice() != null) {
            params.addValue("maxSpice", criteria.maxSpice());
            where.append(" AND r.spice_level <= :maxSpice ");
        }

        int includeIdx = 0;
        for (String term : criteria.includeTerms()) {
            String paramName = "incTerm" + includeIdx++;
            params.addValue(paramName, term.trim().toLowerCase(Locale.ROOT));
            where.append("""
                     AND EXISTS (
                         SELECT 1 FROM recipe_ingredients ri
                         JOIN ingredients i ON i.id = ri.ingredient_id
                         LEFT JOIN ingredient_aliases ia ON ia.ingredient_id = i.id
                         WHERE ri.recipe_id = r.id
                           AND (LOWER(i.name) = :%1$s OR LOWER(ia.alias) = :%1$s)
                     )
                    """.formatted(paramName));
        }

        int excludeIdx = 0;
        for (String term : criteria.excludeTerms()) {
            String paramName = "excTerm" + excludeIdx++;
            params.addValue(paramName, term.trim().toLowerCase(Locale.ROOT));
            where.append("""
                     AND NOT EXISTS (
                         SELECT 1 FROM recipe_ingredients ri
                         JOIN ingredients i ON i.id = ri.ingredient_id
                         LEFT JOIN ingredient_aliases ia ON ia.ingredient_id = i.id
                         WHERE ri.recipe_id = r.id
                           AND (LOWER(i.name) = :%1$s OR LOWER(ia.alias) = :%1$s)
                     )
                    """.formatted(paramName));
        }

        String countSql = "SELECT COUNT(*) FROM recipes r " + where;
        Long totalCount = jdbcTemplate.queryForObject(countSql, params, Long.class);
        long total = totalCount != null ? totalCount : 0L;

        if (total == 0L) {
            return new SearchResult(List.of(), 0L);
        }

        params.addValue("limit", criteria.size());
        params.addValue("offset", (long) criteria.page() * criteria.size());

        String selectSql = """
                SELECT r.id, r.slug, r.name, r.description, r.role, r.meal_types, r.cuisine, r.region,
                       r.prep_min, r.cook_min, r.base_servings, r.spice_level, r.is_batch_friendly,
                       r.leftover_ok, r.allergen_data_complete
                FROM recipes r
                """ + where + """
                ORDER BY LOWER(r.name) ASC, r.id ASC
                LIMIT :limit OFFSET :offset
                """;

        List<RecipeSearchRow> rows = jdbcTemplate.query(selectSql, params, (rs, rowNum) -> new RecipeSearchRow(
                rs.getLong("id"),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("description"),
                RecipeRole.valueOf(rs.getString("role")),
                readMealTypes(rs.getArray("meal_types")),
                rs.getString("cuisine"),
                rs.getString("region"),
                rs.getInt("prep_min"),
                rs.getInt("cook_min"),
                rs.getBigDecimal("base_servings"),
                rs.getShort("spice_level"),
                rs.getBoolean("is_batch_friendly"),
                rs.getBoolean("leftover_ok"),
                rs.getBoolean("allergen_data_complete")));

        return new SearchResult(rows, total);
    }

    private static List<MealType> readMealTypes(Array sqlArray) throws SQLException {
        if (sqlArray == null) {
            return List.of();
        }
        Object[] values = (Object[]) sqlArray.getArray();
        return Arrays.stream(values).map(v -> MealType.valueOf(v.toString())).toList();
    }

    public record SearchCriteria(
            String query,
            RecipeRole role,
            MealType mealType,
            String cuisine,
            Integer maxMinutes,
            Integer maxSpice,
            List<String> includeTerms,
            List<String> excludeTerms,
            int page,
            int size) {
    }

    public record SearchResult(List<RecipeSearchRow> rows, long totalElements) {
    }

    public record RecipeSearchRow(
            Long id,
            String slug,
            String name,
            String description,
            RecipeRole role,
            List<MealType> mealTypes,
            String cuisine,
            String region,
            int prepMin,
            int cookMin,
            BigDecimal baseServings,
            short spiceLevel,
            boolean batchFriendly,
            boolean leftoverOk,
            boolean allergenDataComplete) {
    }
}
