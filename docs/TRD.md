# StudyFlow Technical Requirements Document (TRD)

## Stack
- Java 21, Spring Boot 3.4.5, Spring Security, Spring Data JPA.
- HTML, CSS and JavaScript frontend served by the same Spring Boot app.
- MySQL-compatible TiDB Cloud database.
- Render Docker hosting.
- Google Gemini for AI answers, photo explanation and OCR.

## Authentication and authorization
- BCrypt password hashing.
- JWT Bearer token, 7-day lifetime.
- Roles: STUDENT, TEACHER, ADMIN.
- Admin is created only through the configured ADMIN_EMAIL.
- Ownership checks prevent cross-user access.

## Important limits
- Paper upload maximum 10 MB.
- AI photo maximum 5 MB.
- Register, forgot-password and AI rate limits protect the free services.
- Secrets come only from environment variables.
- Production migrations are additive; never reset production data.

## Deployment
- GitHub: madhanlamksman-web/studyflow-student-task-manager
- Render builds the Dockerfile from main.
- Health endpoint: /actuator/health
