package com.studyflow.service;

import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.Student;
import com.studyflow.repository.StudentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Self-service account deletion (Google Play requirement).
 *
 * Deletes the account and everything personal that belongs to it, in
 * foreign-key-safe order, inside one transaction. Shared question papers /
 * practice questions uploaded by a teacher or admin are study material for
 * all students, so they are kept but unlinked from the person: ownership
 * moves to a non-login "deleted user" placeholder with no personal data.
 * The sole ADMIN account cannot delete itself, so the paper library can
 * never be left without an owner.
 */
@Service
public class AccountDeletionService {

    static final String DELETED_USER_EMAIL = "deleted-user@studyflow.invalid";

    private final StudentRepository students;
    private final PasswordEncoder passwordEncoder;

    @PersistenceContext
    private EntityManager em;

    public AccountDeletionService(StudentRepository students, PasswordEncoder passwordEncoder) {
        this.students = students;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void deleteMyAccount(Long accountId, String password, String confirmation) {
        Student me = students.findById(accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Student account not found."));
        if (confirmation == null || !"DELETE".equals(confirmation.trim())) {
            throw new ApiExceptions.BadRequest("Please type DELETE to confirm account deletion.");
        }
        if (password == null || !passwordEncoder.matches(password, me.getPasswordHash())) {
            // 400 (not 401) so the browser keeps the session and shows the error.
            throw new ApiExceptions.BadRequest("Password is incorrect. Your account was not deleted.");
        }
        if (me.getRole() == Student.Role.ADMIN
                && students.countByRole(Student.Role.ADMIN) <= 1) {
            throw new ApiExceptions.Conflict(
                    "The only admin account cannot be deleted. Add another admin first.");
        }

        Long id = me.getId();
        String email = me.getEmail();

        // 1) Records that reference both this account and other people's data.
        //    Submissions / attendance / marks where I am the student (roster
        //    email match) or the teacher who owns the roster/assignment.
        delete("delete from AssignmentSubmission s where s.assignment.teacher.id = :id "
                + "or s.rosterStudent.teacher.id = :id or lower(s.rosterStudent.email) = lower(:email)", id, email);
        delete("delete from AttendanceRecord a where a.teacher.id = :id "
                + "or a.rosterStudent.teacher.id = :id or lower(a.rosterStudent.email) = lower(:email)", id, email);
        delete("delete from ResultEntry r where r.owner.id = :id", id, email);
        delete("delete from MarkRecord m where m.owner.id = :id "
                + "or m.rosterStudent.teacher.id = :id or lower(m.rosterStudent.email) = lower(:email)", id, email);
        delete("delete from ClassMembership c where c.student.id = :id "
                + "or c.schoolClass.teacher.id = :id or c.rosterStudent.teacher.id = :id", id, email);

        // 2) Teacher-owned structures.
        delete("delete from Announcement a where a.teacher.id = :id", id, email);
        delete("delete from ClassAssignment a where a.teacher.id = :id", id, email);
        delete("delete from RosterStudent r where r.teacher.id = :id", id, email);
        delete("delete from SchoolClass c where c.teacher.id = :id", id, email);

        // 3) Anonymise my roster entries in other teachers' classes: the
        //    class structure stays, my name/email do not.
        em.createQuery("update RosterStudent r set r.name = 'Deleted student', "
                        + "r.email = concat('deleted-', r.id, '@studyflow.invalid') "
                        + "where lower(r.email) = lower(:email)")
                .setParameter("email", email)
                .executeUpdate();

        // 4) Shared study material: keep papers/questions, unlink the person.
        Student placeholder = deletedUserPlaceholder();
        em.createQuery("update QuestionPaper p set p.uploadedBy = :placeholder where p.uploadedBy.id = :id")
                .setParameter("placeholder", placeholder).setParameter("id", id).executeUpdate();
        em.createQuery("update BankQuestion q set q.createdBy = :placeholder where q.createdBy.id = :id")
                .setParameter("placeholder", placeholder).setParameter("id", id).executeUpdate();

        // 5) Everything personal that belongs only to this account.
        delete("delete from PaperReport r where r.reportedBy.id = :id", id, email);
        delete("delete from AiContentReport r where r.reportedBy.id = :id", id, email);
        delete("delete from PaperBookmark b where b.user.id = :id", id, email);
        delete("delete from PaperViewHistory h where h.user.id = :id", id, email);
        delete("delete from QuizAttempt q where q.user.id = :id", id, email);
        delete("delete from GeneratedPaper g where g.owner.id = :id", id, email);
        delete("delete from StudentDocument d where d.owner.id = :id", id, email);
        delete("delete from GradingConfig g where g.user.id = :id", id, email);
        delete("delete from AppNotification n where n.user.id = :id", id, email);
        delete("delete from PasswordResetToken t where t.student.id = :id", id, email);
        delete("delete from Task t where t.student.id = :id", id, email);
        delete("delete from Subject s where s.student.id = :id", id, email);
        delete("delete from ActivityLog a where a.student.id = :id", id, email);

        // 6) The account itself. Flush first so bulk deletes above are
        //    visible before the final row removal.
        em.flush();
        em.clear();
        students.deleteById(id);
        com.studyflow.security.JwtAuthFilter.evictAccount(id);
    }

    private void delete(String jpql, Long id, String email) {
        var query = em.createQuery(jpql).setParameter("id", id);
        if (jpql.contains(":email")) query.setParameter("email", email);
        query.executeUpdate();
    }

    /** Non-login owner for shared papers after their uploader deletes their account. */
    private Student deletedUserPlaceholder() {
        return students.findByEmailIgnoreCase(DELETED_USER_EMAIL).orElseGet(() -> {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            Student placeholder = new Student("Deleted user", DELETED_USER_EMAIL,
                    passwordEncoder.encode(Base64.getEncoder().encodeToString(raw)));
            placeholder.setRole(Student.Role.STUDENT);
            placeholder.setVerified(true);
            return students.save(placeholder);
        });
    }
}
