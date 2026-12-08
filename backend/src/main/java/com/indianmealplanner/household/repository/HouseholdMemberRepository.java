package com.indianmealplanner.household.repository;

import com.indianmealplanner.household.model.HouseholdMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence access for {@link HouseholdMember} entities.
 */
public interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, Long> {

    List<HouseholdMember> findAllByHouseholdIdOrderByIdAsc(Long householdId);

    Optional<HouseholdMember> findByIdAndHouseholdId(Long id, Long householdId);

    boolean existsByHouseholdIdAndUserId(Long householdId, Long userId);

    boolean existsByHouseholdIdAndDisplayNameIgnoreCase(Long householdId, String displayName);
}

