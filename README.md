# Task Manager API

A REST API for managing personal tasks, with user accounts and JWT authentication.
Built with Spring Boot, Spring Security, Spring Data JPA, and MySQL.

## Features

- User registration & login with JWT tokens
- Passwords hashed with BCrypt (never stored in plain text)
- Full CRUD on tasks (create, read, update, delete)
- **Ownership isolation**: every user can only see/edit/delete their own tasks
- Filtering tasks by status (`TODO`, `IN_PROGRESS`, `DONE`)
- Pagination on the task list endpoint
- Consistent JSON error responses with correct HTTP status codes
- Full test suite: unit tests (Mockito) + integration tests (MockMvc + H2)

## Tech stack

- Java 17
- Spring Boot 3.3
- Spring Security + JWT (jjwt library)
- Spring Data JPA + MySQL
- Lombok (reduces boilerplate)
- JUnit 5 + Mockito + AssertJ (tests)
- H2 in-memory database (used only for tests, so tests never touch your real MySQL data)

## Project structure

```
src/main/java/com/example/taskmanager/
├── config/          Security configuration
├── controller/       REST endpoints
├── dto/               Request/response objects (never expose entities directly)
├── entity/            JPA entities (User, Task)
├── exception/         Custom exceptions + global error handler
├── repository/        Spring Data JPA repositories
├── security/          JWT generation/validation, auth filter
└── service/           Business logic
```

## Setup

### 1. Prerequisites
- JDK 17+
- Maven (or use an IDE like IntelliJ that bundles it)
- MySQL Server running locally

### 2. Create the database
```sql
CREATE DATABASE taskmanager;
```
(Or skip this — `application.properties` has `createDatabaseIfNotExist=true`, so it will create it automatically on first run if your MySQL user has permission.)

### 3. Configure your database credentials
Open `src/main/resources/application.properties` and update:
```properties
spring.datasource.username=root
spring.datasource.password=yourpassword
```
to match your actual local MySQL username/password.

### 4. (Important) Change the JWT secret
In the same file, replace the placeholder:
```properties
app.jwt.secret=ChangeThisToALongRandomSecretKeyAtLeast256BitsForHmacSha256Algorithm
```
with your own random string. It just needs to be long (32+ characters) and not committed to a public repo with real meaning attached to it — for a portfolio project the placeholder is fine to leave as-is, but it's worth knowing this is the kind of thing you'd never hardcode in a real production system (you'd use an environment variable or secrets manager instead).

### 5. Build and run
```bash
mvn clean install
mvn spring-boot:run
```
The API will start on `http://localhost:8080`.

## Running the tests

```bash
mvn test
```

This runs:
- `TaskServiceTest` — unit tests for business logic, using mocked repositories
- `AuthControllerIntegrationTest` — full HTTP-level tests for register/login
- `TaskControllerIntegrationTest` — full HTTP-level tests for task CRUD, including the ownership-isolation tests (two different users, confirming neither can see/edit/delete the other's tasks)

Tests run against an in-memory H2 database (configured in `src/test/resources/application.properties`), so they never touch your real MySQL data and can run in CI without any database setup.

## API Reference

### Auth

| Method | Endpoint | Auth required | Body |
|--------|----------|---------------|------|
| POST | `/api/auth/register` | No | `{"username", "email", "password"}` |
| POST | `/api/auth/login` | No | `{"username", "password"}` |

Both return: `{"token": "...", "username": "..."}`

### Tasks
All task endpoints require header: `Authorization: Bearer <token>`

| Method | Endpoint | Body | Description |
|--------|----------|------|--------------|
| GET | `/api/tasks?status=TODO&page=0&size=10` | — | List your tasks (status filter and pagination optional) |
| GET | `/api/tasks/{id}` | — | Get one task |
| POST | `/api/tasks` | `{"title", "description", "status", "priority", "dueDate"}` | Create a task |
| PUT | `/api/tasks/{id}` | same as POST | Full replace |
| PATCH | `/api/tasks/{id}` | any subset of fields | Partial update |
| DELETE | `/api/tasks/{id}` | — | Delete |

`status` is one of `TODO`, `IN_PROGRESS`, `DONE`.
`priority` is one of `LOW`, `MEDIUM`, `HIGH`.
`dueDate` format: `"2026-12-31"`.

## Example flow (Postman or curl)

**1. Register**
```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"alice","email":"alice@example.com","password":"password123"}'
```
Copy the `token` from the response.

**2. Create a task**
```bash
curl -X POST http://localhost:8080/api/tasks \
  -H "Authorization: Bearer YOUR_TOKEN_HERE" \
  -H "Content-Type: application/json" \
  -d '{"title":"Finish resume project","priority":"HIGH"}'
```

**3. List your tasks**
```bash
curl http://localhost:8080/api/tasks \
  -H "Authorization: Bearer YOUR_TOKEN_HERE"
```

**4. Try without a token (should fail with 401)**
```bash
curl http://localhost:8080/api/tasks
```

## Design notes (useful for interview discussion)

- **DTOs instead of exposing entities directly**: requests/responses use dedicated `TaskRequest`/`TaskResponse` classes rather than the JPA `Task` entity, so the API contract is decoupled from the database schema and never accidentally leaks internal fields (like the owner's password hash via a lazy-loaded relationship).
- **Ownership enforced at the data layer**: `TaskRepository` methods like `findByIdAndOwner` scope every query to the requesting user, so there's no separate manual permission check that could be forgotten — a task that isn't yours is indistinguishable from a task that doesn't exist (and correctly returns 404, not 403, which avoids leaking whether the resource exists at all).
- **Stateless JWT auth**: no server-side session storage, which makes this horizontally scalable. The token is verified on every request by `JwtAuthenticationFilter`.
- **PUT vs PATCH semantics implemented correctly**: PUT replaces the whole resource (omitted fields reset to defaults/null), PATCH only changes fields that are explicitly present in the request body — a common point of confusion that this project gets right and tests for.
- **Centralized error handling**: `GlobalExceptionHandler` ensures every error — validation failures, not-found, duplicate registration, bad credentials — returns the same consistent JSON shape with the correct status code.
- **Bidirectional relationship safety**: `User.tasks` and `Task.owner` reference each other. Lombok's `@Data` would normally generate `toString()`/`equals()`/`hashCode()` that recurse into both sides infinitely (logging a `User` would try to print every `Task`, each of which tries to print its `owner`, forever). Both entities use `@EqualsAndHashCode(onlyExplicitlyIncluded = true)` with only `id` included, plus `@ToString.Exclude` on the relationship fields, to prevent this.
- **401 vs 403**: unauthenticated requests (no/invalid token) return 401; authenticated-but-forbidden would return 403. Spring Security's default entry point actually returns 403 for both cases unless you configure it explicitly — this project wires up an explicit `HttpStatusEntryPoint(UNAUTHORIZED)` so unauthenticated requests get the semantically correct 401.

## Known limitations / good "next steps" to mention in an interview

- `spring.jpa.hibernate.ddl-auto=update` auto-manages the schema, which is convenient for a small project but not how you'd do it in production (you'd use Flyway or Liquibase migrations instead).
- No refresh tokens — JWTs simply expire after 24 hours and the user has to log in again.
- No role-based access control yet (e.g. an "admin" role that can see everyone's tasks) — straightforward to add on top of the existing `ROLE_USER` authority.
