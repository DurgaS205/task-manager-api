package com.example.taskmanager.controller;

import com.example.taskmanager.dto.TaskRequest;
import com.example.taskmanager.dto.TaskResponse;
import com.example.taskmanager.entity.Task;
import com.example.taskmanager.entity.User;
import com.example.taskmanager.repository.UserRepository;
import com.example.taskmanager.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {

    private final TaskService taskService;
    private final UserRepository userRepository;

    public TaskController(TaskService taskService, UserRepository userRepository) {
        this.taskService = taskService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public Page<TaskResponse> getTasks(
            @RequestParam(required = false) Task.TaskStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            Authentication authentication) {

        User owner = resolveUser(authentication);
        Pageable pageable = PageRequest.of(page, size);
        return taskService.getTasks(owner, status, pageable);
    }

    @GetMapping("/{id}")
    public TaskResponse getTaskById(@PathVariable Long id, Authentication authentication) {
        User owner = resolveUser(authentication);
        return taskService.getTaskById(id, owner);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse createTask(@Valid @RequestBody TaskRequest request, Authentication authentication) {
        User owner = resolveUser(authentication);
        return taskService.createTask(request, owner);
    }

    @PutMapping("/{id}")
    public TaskResponse replaceTask(@PathVariable Long id,
                                     @Valid @RequestBody TaskRequest request,
                                     Authentication authentication) {
        User owner = resolveUser(authentication);
        return taskService.replaceTask(id, request, owner);
    }

    @PatchMapping("/{id}")
    public TaskResponse partialUpdateTask(@PathVariable Long id,
                                           @RequestBody TaskRequest request,
                                           Authentication authentication) {
        User owner = resolveUser(authentication);
        return taskService.partialUpdateTask(id, request, owner);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTask(@PathVariable Long id, Authentication authentication) {
        User owner = resolveUser(authentication);
        taskService.deleteTask(id, owner);
    }

    // Resolves the Spring Security principal (username) to our actual User entity.
    private User resolveUser(Authentication authentication) {
        String username = authentication.getName();
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("Authenticated user not found: " + username));
    }
}
