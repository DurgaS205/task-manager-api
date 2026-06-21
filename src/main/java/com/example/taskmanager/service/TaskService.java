package com.example.taskmanager.service;

import com.example.taskmanager.dto.TaskRequest;
import com.example.taskmanager.dto.TaskResponse;
import com.example.taskmanager.entity.Task;
import com.example.taskmanager.entity.User;
import com.example.taskmanager.exception.ResourceNotFoundException;
import com.example.taskmanager.repository.TaskRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class TaskService {

    private final TaskRepository taskRepository;

    public TaskService(TaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    public Page<TaskResponse> getTasks(User owner, Task.TaskStatus statusFilter, Pageable pageable) {
        Page<Task> page = (statusFilter == null)
                ? taskRepository.findByOwner(owner, pageable)
                : taskRepository.findByOwnerAndStatus(owner, statusFilter, pageable);
        return page.map(TaskResponse::fromEntity);
    }

    public TaskResponse getTaskById(Long id, User owner) {
        Task task = findOwnedTaskOrThrow(id, owner);
        return TaskResponse.fromEntity(task);
    }

    public TaskResponse createTask(TaskRequest request, User owner) {
        Task task = new Task();
        applyRequestToTask(task, request, true);
        task.setOwner(owner);
        Task saved = taskRepository.save(task);
        return TaskResponse.fromEntity(saved);
    }

    public TaskResponse replaceTask(Long id, TaskRequest request, User owner) {
        Task task = findOwnedTaskOrThrow(id, owner);
        applyRequestToTask(task, request, true);
        task.setUpdatedAt(Instant.now());
        Task saved = taskRepository.save(task);
        return TaskResponse.fromEntity(saved);
    }

    public TaskResponse partialUpdateTask(Long id, TaskRequest request, User owner) {
        Task task = findOwnedTaskOrThrow(id, owner);
        applyRequestToTask(task, request, false);
        task.setUpdatedAt(Instant.now());
        Task saved = taskRepository.save(task);
        return TaskResponse.fromEntity(saved);
    }

    public void deleteTask(Long id, User owner) {
        Task task = findOwnedTaskOrThrow(id, owner);
        taskRepository.delete(task);
    }

    // ---------- Helpers ----------

    private Task findOwnedTaskOrThrow(Long id, User owner) {
        return taskRepository.findByIdAndOwner(id, owner)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + id));
    }

    /**
     * Applies fields from the request onto the task.
     * If fullReplace is true (PUT semantics), missing optional fields reset to defaults.
     * If fullReplace is false (PATCH semantics), only non-null fields in the request are applied.
     */
    private void applyRequestToTask(Task task, TaskRequest request, boolean fullReplace) {
        if (fullReplace || request.getTitle() != null) {
            task.setTitle(request.getTitle());
        }
        if (fullReplace || request.getDescription() != null) {
            task.setDescription(request.getDescription());
        }
        if (fullReplace || request.getStatus() != null) {
            task.setStatus(request.getStatus() != null ? request.getStatus() : Task.TaskStatus.TODO);
        }
        if (fullReplace || request.getPriority() != null) {
            task.setPriority(request.getPriority() != null ? request.getPriority() : Task.TaskPriority.MEDIUM);
        }
        if (fullReplace || request.getDueDate() != null) {
            task.setDueDate(request.getDueDate());
        }
    }
}
