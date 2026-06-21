package com.example.taskmanager.controller;

import com.example.taskmanager.dto.RegisterRequest;
import com.example.taskmanager.dto.TaskRequest;
import com.example.taskmanager.entity.Task;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class TaskControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        long uniqueSuffix = System.nanoTime();
        aliceToken = registerAndGetToken("alice_" + uniqueSuffix, "alice_" + uniqueSuffix + "@example.com");
        bobToken = registerAndGetToken("bob_" + uniqueSuffix, "bob_" + uniqueSuffix + "@example.com");
    }

    private String registerAndGetToken(String username, String email) throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setUsername(username);
        request.setEmail(email);
        request.setPassword("password123");

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    private Long createTaskAs(String token, String title) throws Exception {
        TaskRequest taskRequest = new TaskRequest();
        taskRequest.setTitle(title);
        taskRequest.setDescription("Description for " + title);
        taskRequest.setPriority(Task.TaskPriority.MEDIUM);

        MvcResult result = mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(taskRequest)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("id").asLong();
    }

    // ---------- Authentication requirement ----------

    @Test
    void getTasks_rejectsRequestWithoutToken() throws Exception {
        mockMvc.perform(get("/api/tasks"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getTasks_rejectsInvalidToken() throws Exception {
        mockMvc.perform(get("/api/tasks")
                        .header("Authorization", "Bearer invalid.token.here"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- Create ----------

    @Test
    void createTask_succeedsWithValidData() throws Exception {
        TaskRequest request = new TaskRequest();
        request.setTitle("Write report");
        request.setDescription("Quarterly report");
        request.setPriority(Task.TaskPriority.HIGH);

        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Write report"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.status").value("TODO")); // default
    }

    @Test
    void createTask_rejectsBlankTitle() throws Exception {
        TaskRequest request = new TaskRequest();
        request.setTitle("");

        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    // ---------- Ownership isolation (the critical test) ----------

    @Test
    void user_cannotReadAnotherUsersTask() throws Exception {
        Long aliceTaskId = createTaskAs(aliceToken, "Alice's private task");

        mockMvc.perform(get("/api/tasks/" + aliceTaskId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void user_cannotUpdateAnotherUsersTask() throws Exception {
        Long aliceTaskId = createTaskAs(aliceToken, "Alice's task");

        TaskRequest update = new TaskRequest();
        update.setTitle("Bob trying to hijack this");

        mockMvc.perform(put("/api/tasks/" + aliceTaskId)
                        .header("Authorization", "Bearer " + bobToken)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNotFound());
    }

    @Test
    void user_cannotDeleteAnotherUsersTask() throws Exception {
        Long aliceTaskId = createTaskAs(aliceToken, "Alice's task to protect");

        mockMvc.perform(delete("/api/tasks/" + aliceTaskId)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isNotFound());

        // Confirm it's still there for alice
        mockMvc.perform(get("/api/tasks/" + aliceTaskId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk());
    }

    @Test
    void getAllTasks_onlyReturnsOwnTasks() throws Exception {
        createTaskAs(aliceToken, "Alice task 1");
        createTaskAs(aliceToken, "Alice task 2");
        createTaskAs(bobToken, "Bob task 1");

        mockMvc.perform(get("/api/tasks")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)));

        mockMvc.perform(get("/api/tasks")
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)));
    }

    // ---------- Update semantics (PUT vs PATCH) ----------

    @Test
    void putReplacesAllFields() throws Exception {
        Long taskId = createTaskAs(aliceToken, "Original title");

        TaskRequest replacement = new TaskRequest();
        replacement.setTitle("Completely new title");
        replacement.setStatus(Task.TaskStatus.DONE);
        replacement.setPriority(Task.TaskPriority.LOW);
        // description intentionally omitted -> should become null on PUT

        mockMvc.perform(put("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(replacement)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Completely new title"))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void patchOnlyChangesProvidedFields() throws Exception {
        Long taskId = createTaskAs(aliceToken, "Keep this title");

        String patchBody = "{\"status\":\"IN_PROGRESS\"}";

        mockMvc.perform(patch("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType("application/json")
                        .content(patchBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.title").value("Keep this title")); // unchanged
    }

    // ---------- Delete ----------

    @Test
    void deleteTask_removesItPermanently() throws Exception {
        Long taskId = createTaskAs(aliceToken, "Temporary task");

        mockMvc.perform(delete("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/tasks/" + taskId)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }

    // ---------- Filtering ----------

    @Test
    void getTasks_filtersByStatus() throws Exception {
        Long t1 = createTaskAs(aliceToken, "Task to finish");
        createTaskAs(aliceToken, "Task still pending");

        // Mark t1 as DONE
        String patchBody = "{\"status\":\"DONE\"}";
        mockMvc.perform(patch("/api/tasks/" + t1)
                .header("Authorization", "Bearer " + aliceToken)
                .contentType("application/json")
                .content(patchBody));

        mockMvc.perform(get("/api/tasks?status=DONE")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].status").value("DONE"));

        mockMvc.perform(get("/api/tasks?status=TODO")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].status").value("TODO"));
    }

    @Test
    void getNonExistentTask_returns404() throws Exception {
        mockMvc.perform(get("/api/tasks/999999")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isNotFound());
    }
}
