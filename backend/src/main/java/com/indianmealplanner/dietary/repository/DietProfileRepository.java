package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.DietProfile;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link DietProfile}s.
 */
public interface DietProfileRepository extends JpaRepository<DietProfile, Long> {

    Optional<DietProfile> findByCode(String code);

    List<DietProfile> findAllByOrderByCodeAsc();
}

