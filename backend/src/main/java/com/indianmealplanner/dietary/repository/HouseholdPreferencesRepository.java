package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.HouseholdPreferences;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link HouseholdPreferences}.
 */
public interface HouseholdPreferencesRepository extends JpaRepository<HouseholdPreferences, Long> {
}

