package com.indianmealplanner.dietary.model;

import com.indianmealplanner.household.model.HouseholdMember;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Locale;

/**
 * Allergen tag (e.g., peanut, dairy, soy) declared for a household member.
 */
@Entity
@Table(name = "member_allergen_tags")
public class MemberAllergenTag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private HouseholdMember member;

    @Column(name = "allergen_tag", nullable = false, length = 64)
    private String allergenTag;

    protected MemberAllergenTag() {
    }

    public MemberAllergenTag(HouseholdMember member, String allergenTag) {
        this.member = member;
        this.allergenTag = normalizeTag(allergenTag);
    }

    public static String normalizeTag(String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT);
    }

    public Long getId() {
        return id;
    }

    public HouseholdMember getMember() {
        return member;
    }

    public String getAllergenTag() {
        return allergenTag;
    }
}

