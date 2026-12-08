package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.MemberDietAssignment;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MemberDietAssignment}s.
 */
public interface MemberDietAssignmentRepository extends JpaRepository<MemberDietAssignment, Long> {

    @Query("""
            SELECT mda FROM MemberDietAssignment mda
            JOIN FETCH mda.dietProfile
            WHERE mda.member.id IN :memberIds
            ORDER BY mda.id ASC
            """)
    List<MemberDietAssignment> findAllByMemberIdInWithProfile(@Param("memberIds") Collection<Long> memberIds);

    @Modifying
    @Query("DELETE FROM MemberDietAssignment mda WHERE mda.member.id IN :memberIds")
    void deleteAllByMemberIdIn(@Param("memberIds") Collection<Long> memberIds);
}

