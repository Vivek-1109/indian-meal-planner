package com.indianmealplanner.recipe.repository;

import com.indianmealplanner.recipe.model.RecipePairing;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link RecipePairing} links.
 */
public interface RecipePairingRepository extends JpaRepository<RecipePairing, Long> {

    boolean existsByRecipeIdAndPairsWithRecipeId(Long recipeId, Long pairsWithRecipeId);

    @Query("""
            SELECT rp FROM RecipePairing rp
            JOIN FETCH rp.pairsWithRecipe pw
            WHERE rp.recipe.id = :recipeId
              AND pw.published = TRUE
            ORDER BY rp.score DESC, pw.id ASC
            """)
    List<RecipePairing> findPublishedPairingsForRecipe(@Param("recipeId") Long recipeId);

    @Query("""
            SELECT rp.recipe.id, COUNT(rp)
            FROM RecipePairing rp
            JOIN rp.pairsWithRecipe pw
            WHERE pw.published = TRUE
            GROUP BY rp.recipe.id
            """)
    List<Object[]> countPublishedPairingsPerRecipe();
}

