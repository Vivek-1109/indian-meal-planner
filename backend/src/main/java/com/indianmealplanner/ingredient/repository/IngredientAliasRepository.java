package com.indianmealplanner.ingredient.repository;

import com.indianmealplanner.ingredient.model.IngredientAlias;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence and alias resolution queries for {@link IngredientAlias} entities.
 */
public interface IngredientAliasRepository extends JpaRepository<IngredientAlias, Long> {

    Optional<IngredientAlias> findByAliasAndLanguage(String alias, String language);

    @Query("""
            SELECT a FROM IngredientAlias a
            JOIN FETCH a.ingredient
            WHERE a.alias = :alias
            ORDER BY a.id ASC
            """)
    List<IngredientAlias> findAllByAliasWithIngredient(@Param("alias") String alias);

    List<IngredientAlias> findAllByIngredientIdInOrderByLanguageAscAliasAsc(Collection<Long> ingredientIds);
}
