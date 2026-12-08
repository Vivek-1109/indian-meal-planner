package com.indianmealplanner.dietary.model;

import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.recipe.model.MealType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Household-wide cooking limits, preferred cuisines, kitchen equipment, and default planning slots.
 */
@Entity
@Table(name = "household_preferences")
public class HouseholdPreferences {

    @Id
    @Column(name = "household_id")
    private Long householdId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "household_id")
    private Household household;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "liked_cuisines", nullable = false, columnDefinition = "text[]")
    private List<String> likedCuisines;

    @Column(name = "max_spice", nullable = false)
    private short maxSpice;

    @Column(name = "max_cook_min")
    private Integer maxCookMin;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "equipment", nullable = false, columnDefinition = "text[]")
    private List<String> equipment;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "planned_slots", nullable = false, columnDefinition = "text[]")
    private List<String> plannedSlots;

    @Column(name = "max_repeats_per_window", nullable = false)
    private short maxRepeatsPerWindow;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected HouseholdPreferences() {
    }

    public HouseholdPreferences(
            Household household,
            List<String> likedCuisines,
            short maxSpice,
            Integer maxCookMin,
            List<String> equipment,
            List<MealType> plannedSlots,
            short maxRepeatsPerWindow) {
        this.household = household;
        this.likedCuisines = cleanList(likedCuisines);
        this.maxSpice = maxSpice;
        this.maxCookMin = maxCookMin;
        this.equipment = cleanList(equipment);
        this.plannedSlots = (plannedSlots == null || plannedSlots.isEmpty())
                ? List.of(MealType.BREAKFAST.name(), MealType.LUNCH.name(), MealType.DINNER.name())
                : plannedSlots.stream().map(Enum::name).distinct().toList();
        this.maxRepeatsPerWindow = maxRepeatsPerWindow;
    }

    public void update(
            List<String> likedCuisines,
            short maxSpice,
            Integer maxCookMin,
            List<String> equipment,
            List<MealType> plannedSlots,
            short maxRepeatsPerWindow) {
        this.likedCuisines = cleanList(likedCuisines);
        this.maxSpice = maxSpice;
        this.maxCookMin = maxCookMin;
        this.equipment = cleanList(equipment);
        this.plannedSlots = (plannedSlots == null || plannedSlots.isEmpty())
                ? List.of(MealType.BREAKFAST.name(), MealType.LUNCH.name(), MealType.DINNER.name())
                : plannedSlots.stream().map(Enum::name).distinct().toList();
        this.maxRepeatsPerWindow = maxRepeatsPerWindow;
    }

    private static List<String> cleanList(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public Long getHouseholdId() {
        return householdId;
    }

    public Household getHousehold() {
        return household;
    }

    public List<String> getLikedCuisines() {
        return likedCuisines;
    }

    public short getMaxSpice() {
        return maxSpice;
    }

    public Integer getMaxCookMin() {
        return maxCookMin;
    }

    public List<String> getEquipment() {
        return equipment;
    }

    public List<MealType> getPlannedSlots() {
        return plannedSlots.stream().map(MealType::valueOf).toList();
    }

    public short getMaxRepeatsPerWindow() {
        return maxRepeatsPerWindow;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}

