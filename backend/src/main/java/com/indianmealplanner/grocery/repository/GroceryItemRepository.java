package com.indianmealplanner.grocery.repository;

import com.indianmealplanner.grocery.model.GroceryItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link GroceryItem} rows.
 */
public interface GroceryItemRepository extends JpaRepository<GroceryItem, Long> {

    @Query("""
            SELECT g FROM GroceryItem g
            JOIN FETCH g.ingredient
            WHERE g.plan.id = :planId
            ORDER BY g.staple ASC, g.ingredient.name ASC
            """)
    List<GroceryItem> findAllByPlanIdWithIngredient(@Param("planId") Long planId);

    @Modifying
    @Query("DELETE FROM GroceryItem g WHERE g.plan.id = :planId")
    void deleteAllByPlanId(@Param("planId") Long planId);
}

