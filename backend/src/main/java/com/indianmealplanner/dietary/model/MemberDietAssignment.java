package com.indianmealplanner.dietary.model;

import com.indianmealplanner.household.model.HouseholdMember;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Links a {@link HouseholdMember} to one or more {@link DietProfile}s.
 */
@Entity
@Table(name = "member_diet_assignments")
public class MemberDietAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private HouseholdMember member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "diet_profile_id", nullable = false)
    private DietProfile dietProfile;

    protected MemberDietAssignment() {
    }

    public MemberDietAssignment(HouseholdMember member, DietProfile dietProfile) {
        this.member = member;
        this.dietProfile = dietProfile;
    }

    public Long getId() {
        return id;
    }

    public HouseholdMember getMember() {
        return member;
    }

    public DietProfile getDietProfile() {
        return dietProfile;
    }
}

