package com.example.taskmanager.service;

import com.example.taskmanager.dto.TaskRequest;
import com.example.taskmanager.dto.TaskResponse;
import com.example.taskmanager.entity.Task;
import com.example.taskmanager.entity.User;
import com.example.taskmanager.exception.ResourceNotFoundException;
import com.example.taskmanager.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;

    @InjectMocks
    private TaskService taskService;

    private User owner;
    private User otherUser;
    private Task existingTask;

    @BeforeEach
    void setUp() {
        owner = new User();
        owner.setId(1L);
        owner.setUsername("alice");
        owner.setEmail("alice@example.com");
        owner.setPassword("hashed");

        otherUser = new User();
        otherUser.setId(2L);
        otherUser.setUsername("bob");
        otherUser.setEmail("bob@example.com");
        otherUser.setPassword("hashed");

        existingTask = new Task();
        existingTask.setId(100L);
        existingTask.setTitle("Original title");
        existingTask.setDescription("Original description");
        existingTask.setStatus(Task.TaskStatus.TODO);
        existingTask.setPriority(Task.TaskPriority.MEDIUM);
        existingTask.setOwner(owner);
    }

    @Test
    void createTask_savesTaskWithCorrectOwner() {
        TaskRequest request = new TaskRequest();
        request.setTitle("New Task");
        request.setDescription("Do something");
        request.setPriority(Task.TaskPriority.HIGH);

        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task t = invocation.getArgument(0);
            t.setId(200L);
            return t;
        });

        TaskResponse response = taskService.createTask(request, owner);

        assertThat(response.getId()).isEqualTo(200L);
        assertThat(response.getTitle()).isEqualTo("New Task");
        assertThat(response.getPriority()).isEqualTo(Task.TaskPriority.HIGH);
        assertThat(response.getStatus()).isEqualTo(Task.TaskStatus.TODO); // default

        verify(taskRepository, times(1)).save(any(Task.class));
    }

    @Test
    void getTaskById_returnsTask_whenOwnedByUser() {
        when(taskRepository.findByIdAndOwner(100L, owner)).thenReturn(Optional.of(existingTask));

        TaskResponse response = taskService.getTaskById(100L, owner);

        assertThat(response.getId()).isEqualTo(100L);
        assertThat(response.getTitle()).isEqualTo("Original title");
    }

    @Test
    void getTaskById_throwsNotFound_whenTaskBelongsToAnotherUser() {
        // Repository is scoped by owner, so a task owned by someone else
        // is indistinguishable from a non-existent task to this query.
        when(taskRepository.findByIdAndOwner(100L, otherUser)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.getTaskById(100L, otherUser))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("100");
    }

    @Test
    void getTaskById_throwsNotFound_whenTaskDoesNotExist() {
        when(taskRepository.findByIdAndOwner(999L, owner)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.getTaskById(999L, owner))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void replaceTask_fullyOverwritesFields() {
        when(taskRepository.findByIdAndOwner(100L, owner)).thenReturn(Optional.of(existingTask));
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        TaskRequest request = new TaskRequest();
        request.setTitle("Replaced title");
        request.setDescription(null); // explicitly null on a PUT should clear it
        request.setStatus(Task.TaskStatus.DONE);
        request.setPriority(Task.TaskPriority.LOW);

        TaskResponse response = taskService.replaceTask(100L, request, owner);

        assertThat(response.getTitle()).isEqualTo("Replaced title");
        assertThat(response.getDescription()).isNull();
        assertThat(response.getStatus()).isEqualTo(Task.TaskStatus.DONE);
        assertThat(response.getPriority()).isEqualTo(Task.TaskPriority.LOW);
    }

    @Test
    void partialUpdateTask_onlyChangesProvidedFields() {
        when(taskRepository.findByIdAndOwner(100L, owner)).thenReturn(Optional.of(existingTask));
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        TaskRequest patch = new TaskRequest();
        patch.setStatus(Task.TaskStatus.IN_PROGRESS); // only changing status

        TaskResponse response = taskService.partialUpdateTask(100L, patch, owner);

        // Status changed...
        assertThat(response.getStatus()).isEqualTo(Task.TaskStatus.IN_PROGRESS);
        // ...but everything else untouched
        assertThat(response.getTitle()).isEqualTo("Original title");
        assertThat(response.getDescription()).isEqualTo("Original description");
        assertThat(response.getPriority()).isEqualTo(Task.TaskPriority.MEDIUM);
    }

    @Test
    void partialUpdateTask_throwsNotFound_whenTaskMissing() {
        when(taskRepository.findByIdAndOwner(999L, owner)).thenReturn(Optional.empty());

        TaskRequest patch = new TaskRequest();
        patch.setStatus(Task.TaskStatus.DONE);

        assertThatThrownBy(() -> taskService.partialUpdateTask(999L, patch, owner))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deleteTask_deletesWhenOwned() {
        when(taskRepository.findByIdAndOwner(100L, owner)).thenReturn(Optional.of(existingTask));

        taskService.deleteTask(100L, owner);

        verify(taskRepository, times(1)).delete(existingTask);
    }

    @Test
    void deleteTask_throwsNotFound_whenNotOwned() {
        when(taskRepository.findByIdAndOwner(100L, otherUser)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> taskService.deleteTask(100L, otherUser))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(taskRepository, never()).delete(any());
    }

    @Test
    void getTasks_filtersByStatus_whenProvided() {
        Pageable pageable = PageRequest.of(0, 10);
        Page<Task> page = new PageImpl<>(List.of(existingTask));
        when(taskRepository.findByOwnerAndStatus(owner, Task.TaskStatus.TODO, pageable)).thenReturn(page);

        Page<TaskResponse> result = taskService.getTasks(owner, Task.TaskStatus.TODO, pageable);

        assertThat(result.getContent()).hasSize(1);
        verify(taskRepository, times(1)).findByOwnerAndStatus(owner, Task.TaskStatus.TODO, pageable);
        verify(taskRepository, never()).findByOwner(any(), any());
    }

    @Test
    void getTasks_returnsAll_whenNoStatusFilter() {
        Pageable pageable = PageRequest.of(0, 10);
        Page<Task> page = new PageImpl<>(List.of(existingTask));
        when(taskRepository.findByOwner(owner, pageable)).thenReturn(page);

        Page<TaskResponse> result = taskService.getTasks(owner, null, pageable);

        assertThat(result.getContent()).hasSize(1);
        verify(taskRepository, times(1)).findByOwner(owner, pageable);
    }
}
