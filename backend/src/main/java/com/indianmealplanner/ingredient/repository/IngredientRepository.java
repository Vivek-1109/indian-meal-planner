package com.indianmealplanner.ingredient.repository;

import com.indianmealplanner.ingredient.model.Ingredient;
import com.indianmealplanner.ingredient.model.IngredientCategory;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence and search queries for {@link Ingredient} entities.
 */
public interface IngredientRepository extends JpaRepository<Ingredient, Long> {

    Optional<Ingredient> findByName(String name);

    List<Ingredient> findAllByOrderByNameAsc(Pageable pageable);

    @Query("""
            SELECT DISTINCT i FROM Ingredient i
            LEFT JOIN IngredientAlias a ON a.ingredient = i
            WHERE LOWER(i.name) LIKE LOWER(CONCAT('%', :query, '%'))
               OR LOWER(a.alias) LIKE LOWER(CONCAT('%', :query, '%'))
            ORDER BY i.name ASC
            """)
    List<Ingredient> searchByNameOrAlias(@Param("query") String query, Pageable pageable);

    @Query("""
            SELECT i FROM Ingredient i
            WHERE NOT EXISTS (
                SELECT 1 FROM IngredientAlias a WHERE a.ingredient = i
            )
            ORDER BY i.name ASC
            """)
    List<Ingredient> findAllWithoutAliases();

    List<Ingredient> findAllByAllergenDataCompleteFalseOrderByNameAsc();

    List<Ingredient> findAllByStapleTrueOrCategoryOrderByNameAsc(IngredientCategory category);

    List<Ingredient> findAllByOrderByNameAsc();
}

