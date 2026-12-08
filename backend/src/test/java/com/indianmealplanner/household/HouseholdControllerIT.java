package com.indianmealplanner.household;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.indianmealplanner.auth.dto.RegisterRequest;
import com.indianmealplanner.household.dto.AddHouseholdMemberRequest;
import com.indianmealplanner.household.dto.CreateHouseholdRequest;
import com.indianmealplanner.household.model.MemberAgeGroup;
import com.indianmealplanner.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class HouseholdControllerIT extends IntegrationTestBase {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void enforcesHouseholdLevelIsolationAcrossUsers() throws Exception {
        String ownerToken = registerAndGetToken("kabir.pg@example.com", "Kabir Mehta");
        String outsiderToken = registerAndGetToken("outsider@example.com", "Outsider User");

        MvcResult createResult = mockMvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateHouseholdRequest("HSR Bachelor Pad", "Bengaluru"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("HSR Bachelor Pad"))
                .andExpect(jsonPath("$.location").value("Bengaluru"))
                .andExpect(jsonPath("$.members", hasSize(1)))
                .andExpect(jsonPath("$.members[0].displayName").value("Kabir Mehta"))
                .andExpect(jsonPath("$.members[0].primary").value(true))
                .andReturn();

        JsonNode createdHousehold = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long householdId = createdHousehold.get("id").asLong();

        // Owner is already linked as the primary member; linking the same owner again returns 409 Conflict
        mockMvc.perform(post("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AddHouseholdMemberRequest("Kabir Duplicate", MemberAgeGroup.ADULT, false, true))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));

        mockMvc.perform(post("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AddHouseholdMemberRequest("Vikram", MemberAgeGroup.ADULT, false, false))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("Vikram"));

        mockMvc.perform(get("/api/v1/households/{id}", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members", hasSize(2)));

        // Outsider sees no households in their list and gets 403 on every direct access attempt
        mockMvc.perform(get("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/households/{id}", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AddHouseholdMemberRequest("Intruder", MemberAgeGroup.ADULT, false, false))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        // Non-existent household ID returns 404 Not Found
        mockMvc.perform(get("/api/v1/households/{id}", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void rejectsDuplicateMemberNameWithinSameHousehold() throws Exception {
        String token = registerAndGetToken("member.dup@example.com", "Priya Nair");

        MvcResult createResult = mockMvc.perform(post("/api/v1/households")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateHouseholdRequest("Indiranagar Studio", "Bengaluru"))))
                .andExpect(status().isCreated())
                .andReturn();

        long householdId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id")
                .asLong();

        AddHouseholdMemberRequest member = new AddHouseholdMemberRequest(
                "Ankit", MemberAgeGroup.ADULT, false, false);

        mockMvc.perform(post("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(member)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/households/{id}/members", householdId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AddHouseholdMemberRequest("ankit", MemberAgeGroup.ADULT, false, false))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    private String registerAndGetToken(String email, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(email, "StrongPass123", fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}

