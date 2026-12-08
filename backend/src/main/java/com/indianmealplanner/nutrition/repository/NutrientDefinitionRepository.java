package com.indianmealplanner.nutrition.repository;

import com.indianmealplanner.nutrition.model.NutrientDefinition;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for canonical {@link NutrientDefinition} entries.
 */
public interface NutrientDefinitionRepository extends JpaRepository<NutrientDefinition, Long> {

    Optional<NutrientDefinition> findByCode(String code);
}
