package com.indianmealplanner.recipe.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Self-authored component recipe used by meal planning and grocery list generation.
 */
@Entity
@Table(name = "recipes")
public class Recipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 150)
    private String slug;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private RecipeRole role;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "meal_types", nullable = false, columnDefinition = "text[]")
    private List<String> mealTypes;

    @Column(name = "cuisine", nullable = false, length = 80)
    private String cuisine;

    @Column(name = "region", length = 80)
    private String region;

    @Column(name = "prep_min", nullable = false)
    private int prepMin;

    @Column(name = "cook_min", nullable = false)
    private int cookMin;

    @Column(name = "base_servings", nullable = false, precision = 6, scale = 2)
    private BigDecimal baseServings;

    @Column(name = "spice_level", nullable = false)
    private short spiceLevel;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "methods", nullable = false, columnDefinition = "text[]")
    private List<String> methods;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "equipment", nullable = false, columnDefinition = "text[]")
    private List<String> equipment;

    @Column(name = "is_batch_friendly", nullable = false)
    private boolean batchFriendly;

    @Column(name = "leftover_ok", nullable = false)
    private boolean leftoverOk;

    @Column(name = "author_verified", nullable = false)
    private boolean authorVerified;

    @Column(name = "published", nullable = false)
    private boolean published;

    @Column(name = "allergen_data_complete", nullable = false)
    private boolean allergenDataComplete;

    @Column(name = "unpublished_reason", length = 500)
    private String unpublishedReason;

    @Column(name = "source_note", length = 500)
    private String sourceNote;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Recipe() {
    }

    public Recipe(
            String slug,
            String name,
            String description,
            RecipeRole role,
            List<MealType> mealTypes,
            String cuisine,
            String region,
            int prepMin,
            int cookMin,
            BigDecimal baseServings,
            short spiceLevel,
            List<String> methods,
            List<String> equipment,
            boolean batchFriendly,
            boolean leftoverOk,
            boolean authorVerified,
            boolean published,
            boolean allergenDataComplete,
            String unpublishedReason,
            String sourceNote) {
        this.slug = normalizeSlug(slug);
        this.name = name.trim();
        this.description = description;
        this.role = role;
        this.mealTypes = mealTypes.stream().map(Enum::name).distinct().toList();
        this.cuisine = cuisine.trim();
        this.region = region == null || region.isBlank() ? null : region.trim();
        this.prepMin = prepMin;
        this.cookMin = cookMin;
        this.baseServings = baseServings;
        this.spiceLevel = spiceLevel;
        this.methods = methods == null ? List.of() : List.copyOf(methods);
        this.equipment = equipment == null ? List.of() : List.copyOf(equipment);
        this.batchFriendly = batchFriendly;
        this.leftoverOk = leftoverOk;
        this.authorVerified = authorVerified;
        this.published = published;
        this.allergenDataComplete = allergenDataComplete;
        this.unpublishedReason = unpublishedReason;
        this.sourceNote = sourceNote;
    }

    public static String normalizeSlug(String raw) {
        return raw == null ? null : raw.trim().toLowerCase(Locale.ROOT);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public RecipeRole getRole() {
        return role;
    }

    public List<MealType> getMealTypes() {
        return mealTypes.stream().map(MealType::valueOf).toList();
    }

    public String getCuisine() {
        return cuisine;
    }

    public String getRegion() {
        return region;
    }

    public int getPrepMin() {
        return prepMin;
    }

    public int getCookMin() {
        return cookMin;
    }

    public int getTotalMin() {
        return prepMin + cookMin;
    }

    public BigDecimal getBaseServings() {
        return baseServings;
    }

    public short getSpiceLevel() {
        return spiceLevel;
    }

    public List<String> getMethods() {
        return methods;
    }

    public List<String> getEquipment() {
        return equipment;
    }

    public boolean isBatchFriendly() {
        return batchFriendly;
    }

    public boolean isLeftoverOk() {
        return leftoverOk;
    }

    public boolean isAuthorVerified() {
        return authorVerified;
    }

    public boolean isPublished() {
        return published;
    }

    public boolean isAllergenDataComplete() {
        return allergenDataComplete;
    }

    public String getUnpublishedReason() {
        return unpublishedReason;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

