package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.DietRule;
import com.indianmealplanner.dietary.model.DietRuleType;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link DietRule}s.
 */
public interface DietRuleRepository extends JpaRepository<DietRule, Long> {

    boolean existsByDietProfileIdAndRuleTypeAndTargetValueIgnoreCase(
            Long dietProfileId, DietRuleType ruleType, String targetValue);

    List<DietRule> findAllByDietProfileIdOrderByIdAsc(Long dietProfileId);

    @Query("""
            SELECT r FROM DietRule r
            JOIN FETCH r.dietProfile
            WHERE r.dietProfile.id IN :profileIds
            ORDER BY r.id ASC
            """)
    List<DietRule> findAllByDietProfileIdInWithProfile(@Param("profileIds") Collection<Long> profileIds);
}

