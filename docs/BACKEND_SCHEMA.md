# StudyFlow Backend Schema

Main tables:
- students: account, email, BCrypt password hash, role, verified flag.
- subjects, tasks, activity_logs: student study planning.
- school_classes, class_memberships, roster_students: teacher classes.
- attendance_records, class_assignments, assignment_submissions, announcements, notifications.
- mark_records, grading_configs, student_documents.
- question_papers, bank_questions, quiz_attempts, generated_papers.
- paper_bookmarks, paper_view_history, paper_reports, staged_papers.
- password_reset_tokens, backup_logs.
- ai_content_reports: reported AI question/answer, reason, reporter and review status.

Rules:
- Every personal record belongs to one student/teacher account.
- Papers are shared study material; uploader is recorded for moderation.
- Account deletion removes personal data and AI reports; shared papers stay unlinked from the deleted user.
- See database/schema.sql for the SQL mirror and JPA model classes for production entities.
