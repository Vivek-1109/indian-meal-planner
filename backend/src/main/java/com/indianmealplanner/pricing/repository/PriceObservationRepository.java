package com.indianmealplanner.pricing.repository;

import com.indianmealplanner.ingredient.model.IngredientCategory;
import com.indianmealplanner.pricing.model.PriceObservation;
import com.indianmealplanner.pricing.model.PriceSourceType;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence and analytical queries for {@link PriceObservation} records.
 */
public interface PriceObservationRepository extends JpaRepository<PriceObservation, Long> {

    @Query("""
            SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END
            FROM PriceObservation p
            WHERE p.ingredient.id = :ingredientId
              AND p.sourceType = :sourceType
              AND ((:locationId IS NULL AND p.location IS NULL) OR p.location.id = :locationId)
              AND p.observedAt = :observedAt
              AND p.sourceRef = :sourceRef
            """)
    boolean existsObservation(
            @Param("ingredientId") Long ingredientId,
            @Param("sourceType") PriceSourceType sourceType,
            @Param("locationId") Long locationId,
            @Param("observedAt") LocalDate observedAt,
            @Param("sourceRef") String sourceRef);

    @Query("""
            SELECT p FROM PriceObservation p
            LEFT JOIN FETCH p.location
            WHERE p.ingredient.id = :ingredientId
              AND p.observedAt <= :asOfDate
            ORDER BY p.observedAt DESC, p.id DESC
            """)
    List<PriceObservation> findAllForIngredientUpTo(
            @Param("ingredientId") Long ingredientId,
            @Param("asOfDate") LocalDate asOfDate);

    @Query("""
            SELECT p FROM PriceObservation p
            JOIN FETCH p.ingredient i
            LEFT JOIN FETCH p.location
            WHERE i.category = :category
              AND p.observedAt <= :asOfDate
            """)
    List<PriceObservation> findAllByCategoryUpTo(
            @Param("category") IngredientCategory category,
            @Param("asOfDate") LocalDate asOfDate);

    @Query("SELECT DISTINCT p.ingredient.id FROM PriceObservation p")
    List<Long> findDistinctPricedIngredientIds();

    @Query("SELECT DISTINCT p.ingredient.category FROM PriceObservation p WHERE p.sourceType = com.indianmealplanner.pricing.model.PriceSourceType.MANDI")
    List<IngredientCategory> findCategoriesWithMandiObservations();
}

