package com.indianmealplanner.dietary.repository;

import com.indianmealplanner.dietary.model.MemberAllergenTag;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Persistence access for {@link MemberAllergenTag}s.
 */
public interface MemberAllergenTagRepository extends JpaRepository<MemberAllergenTag, Long> {

    List<MemberAllergenTag> findAllByMemberIdInOrderByIdAsc(Collection<Long> memberIds);

    @Modifying
    @Query("DELETE FROM MemberAllergenTag mat WHERE mat.member.id IN :memberIds")
    void deleteAllByMemberIdIn(@Param("memberIds") Collection<Long> memberIds);
}

