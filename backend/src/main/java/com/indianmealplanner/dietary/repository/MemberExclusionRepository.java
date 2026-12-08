package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.MemberExclusion;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MemberExclusion}s.
 */
public interface MemberExclusionRepository extends JpaRepository<MemberExclusion, Long> {

    @Query("""
            SELECT me FROM MemberExclusion me
            JOIN FETCH me.ingredient
            WHERE me.member.id IN :memberIds
            ORDER BY me.id ASC
            """)
    List<MemberExclusion> findAllByMemberIdInWithIngredient(@Param("memberIds") Collection<Long> memberIds);

    @Modifying
    @Query("DELETE FROM MemberExclusion me WHERE me.member.id IN :memberIds")
    void deleteAllByMemberIdIn(@Param("memberIds") Collection<Long> memberIds);
}

