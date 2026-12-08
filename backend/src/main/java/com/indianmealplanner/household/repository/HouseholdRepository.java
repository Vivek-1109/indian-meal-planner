package com.indianmealplanner.household.repository;

import com.indianmealplanner.household.model.Household;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link Household} entities with ownership and membership queries.
 */
public interface HouseholdRepository extends JpaRepository<Household, Long> {

    @Query("""
            SELECT h FROM Household h
            WHERE h.owner.id = :userId
               OR EXISTS (
                   SELECT 1 FROM HouseholdMember m
                   WHERE m.household = h AND m.user.id = :userId
               )
            ORDER BY h.id ASC
            """)
    List<Household> findAllAccessibleByUserId(@Param("userId") Long userId);

    boolean existsByOwnerIdAndNameIgnoreCase(Long ownerId, String name);
}

