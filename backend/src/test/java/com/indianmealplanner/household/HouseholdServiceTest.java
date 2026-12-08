package com.indianmealplanner.household;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.indianmealplanner.common.error.ConflictException;
import com.indianmealplanner.common.error.ForbiddenAccessException;
import com.indianmealplanner.common.error.ResourceNotFoundException;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.dto.HouseholdMemberResponse;
import com.indianmealplanner.household.dto.HouseholdResponse;
import com.indianmealplanner.household.model.Household;
import com.indianmealplanner.household.model.HouseholdMember;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.household.repository.HouseholdMemberRepository;
import com.indianmealplanner.household.repository.HouseholdRepository;
import com.indianmealplanner.household.service.HouseholdService;
import com.indianmealplanner.user.model.User;
import com.indianmealplanner.user.service.UserService;
import java.lang.reflect.Field;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HouseholdServiceTest {

    @Mock
    private HouseholdRepository householdRepository;

    @Mock
    private HouseholdMemberRepository memberRepository;

    @Mock
    private UserService userService;

    private HouseholdService householdService;

    @BeforeEach
    void setUp() {
        householdService = new HouseholdService(householdRepository, memberRepository, userService);
    }

    @Test
    void createHouseholdTrimsFieldsAutoAddsOwnerAsPrimaryMemberAndRejectsDuplicateName() throws Exception {
        User owner = createUser(10L, "owner@example.com", "Owner");
        when(userService.getRequiredUser(10L)).thenReturn(owner);
        when(householdRepository.existsByOwnerIdAndNameIgnoreCase(10L, "Koramangala Flat")).thenReturn(false);
        when(householdRepository.save(any(Household.class))).thenAnswer(inv -> {
            Household h = inv.getArgument(0);
            setField(h, "id", 100L);
            return h;
        });
        when(memberRepository.save(any(HouseholdMember.class))).thenAnswer(inv -> {
            HouseholdMember m = inv.getArgument(0);
            setField(m, "id", 1L);
            return m;
        });

        HouseholdResponse response = householdService.createHousehold(
                10L, new CreateHouseholdRequest("  Koramangala Flat  ", "  Bengaluru  "));

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.name()).isEqualTo("Koramangala Flat");
        assertThat(response.location()).isEqualTo("Bengaluru");
        assertThat(response.ownerUserId()).isEqualTo(10L);
        assertThat(response.members()).hasSize(1);
        HouseholdMemberResponse primaryMember = response.members().get(0);
        assertThat(primaryMember.linkedUserId()).isEqualTo(10L);
        assertThat(primaryMember.displayName()).isEqualTo("Owner");
        assertThat(primaryMember.ageGroup()).isEqualTo(MemberAgeGroup.ADULT);
        assertThat(primaryMember.primary()).isTrue();

        when(householdRepository.existsByOwnerIdAndNameIgnoreCase(10L, "Koramangala Flat")).thenReturn(true);
        assertThatThrownBy(() -> householdService.createHousehold(
                10L, new CreateHouseholdRequest("Koramangala Flat", "Bengaluru")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void requireAccessibleHouseholdBlocksOutsiderAndAllowsLinkedMember() throws Exception {
        User owner = createUser(10L, "owner@example.com", "Owner");
        Household household = createHousehold(50L, "Hostel Room", owner);

        when(householdRepository.findById(50L)).thenReturn(Optional.of(household));
        when(memberRepository.existsByHouseholdIdAndUserId(50L, 99L)).thenReturn(false);
        when(memberRepository.existsByHouseholdIdAndUserId(50L, 20L)).thenReturn(true);

        assertThatThrownBy(() -> householdService.requireAccessibleHousehold(50L, 99L))
                .isInstanceOf(ForbiddenAccessException.class);

        Household accessedByLinked = householdService.requireAccessibleHousehold(50L, 20L);
        assertThat(accessedByLinked.getId()).isEqualTo(50L);
    }

    @Test
    void requireAccessibleHouseholdThrowsNotFoundForMissingId() {
        when(householdRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> householdService.requireAccessibleHousehold(404L, 10L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void addMemberEnforcesOwnershipAndAddsMember() throws Exception {
        User owner = createUser(10L, "owner@example.com", "Owner");
        Household household = createHousehold(50L, "Flat 302", owner);

        when(householdRepository.findById(50L)).thenReturn(Optional.of(household));

        assertThatThrownBy(() -> householdService.addMember(
                99L, 50L, new AddHouseholdMemberRequest("Rohan", MemberAgeGroup.ADULT, false, false)))
                .isInstanceOf(ForbiddenAccessException.class);

        when(memberRepository.existsByHouseholdIdAndDisplayNameIgnoreCase(50L, "Rohan")).thenReturn(false);
        when(memberRepository.save(any(HouseholdMember.class))).thenAnswer(inv -> {
            HouseholdMember m = inv.getArgument(0);
            setField(m, "id", 7L);
            return m;
        });

        HouseholdMemberResponse member = householdService.addMember(
                10L, 50L, new AddHouseholdMemberRequest("Rohan", null, true, false));

        assertThat(member.id()).isEqualTo(7L);
        assertThat(member.displayName()).isEqualTo("Rohan");
        assertThat(member.ageGroup()).isEqualTo(MemberAgeGroup.ADULT);
        assertThat(member.primary()).isTrue();
        assertThat(member.linkedUserId()).isNull();
    }

    private static User createUser(Long id, String email, String name) throws Exception {
        User user = new User(email, "hash", name);
        setField(user, "id", id);
        return user;
    }

    private static Household createHousehold(Long id, String name, User owner) throws Exception {
        Household household = new Household(name, owner, "Pune");
        setField(household, "id", id);
        return household;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}

