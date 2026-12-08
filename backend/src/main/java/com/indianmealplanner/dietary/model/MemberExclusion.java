package com.indianmealplanner.dietary.model;

import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.ingredient.model.Ingredient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Member-specific allergy, intolerance, or ingredient dislike.
 */
@Entity
@Table(name = "member_exclusions")
public class MemberExclusion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private HouseholdMember member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private Ingredient ingredient;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 24)
    private ExclusionKind kind;

    @Column(name = "strict_dislike", nullable = false)
    private boolean strictDislike;

    protected MemberExclusion() {
    }

    public MemberExclusion(
            HouseholdMember member,
            Ingredient ingredient,
            ExclusionKind kind,
            boolean strictDislike) {
        this.member = member;
        this.ingredient = ingredient;
        this.kind = kind;
        this.strictDislike = kind == ExclusionKind.DISLIKE && strictDislike;
    }

    public Long getId() {
        return id;
    }

    public HouseholdMember getMember() {
        return member;
    }

    public Ingredient getIngredient() {
        return ingredient;
    }

    public ExclusionKind getKind() {
        return kind;
    }

    public boolean isStrictDislike() {
        return strictDislike;
    }
}

