package com.studyflow.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * Sends password-reset email through Gmail SMTP.
 *
 * Credentials come only from environment variables (MAIL_USERNAME /
 * MAIL_PASSWORD — a Google App Password, never the normal Gmail password).
 * If they are not configured, or sending fails, this logs a warning that
 * never contains the reset token and returns false; the caller still
 * returns the same generic anti-enumeration response.
 */
@Service
public class PasswordResetMailService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final String mailUsername;
    private final String mailPassword;
    private final String mailFrom;
    private final String baseUrl;

    public PasswordResetMailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                                    @Value("${spring.mail.username:}") String mailUsername,
                                    @Value("${spring.mail.password:}") String mailPassword,
                                    @Value("${app.mail.from:}") String mailFrom,
                                    @Value("${app.base-url:https://studyflow-student-task-manager-1.onrender.com}")
                                    String baseUrl) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailUsername = mailUsername == null ? "" : mailUsername.trim();
        this.mailPassword = mailPassword == null ? "" : mailPassword;
        this.mailFrom = mailFrom == null ? "" : mailFrom.trim();
        String url = baseUrl == null ? "" : baseUrl.trim();
        this.baseUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** True only when Gmail SMTP credentials are configured. */
    public boolean isConfigured() {
        return !mailUsername.isBlank() && !mailPassword.isBlank();
    }

    /**
     * Sends the reset link to the account email. Returns true if the mail
     * was handed to Gmail SMTP. Never logs the token or the link.
     */
    public boolean sendPasswordResetEmail(String toEmail, String rawToken) {
        if (!isConfigured()) {
            log.warn("Password reset email not sent: MAIL_USERNAME/MAIL_PASSWORD are not configured.");
            return false;
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("Password reset email not sent: no mail sender is available.");
            return false;
        }
        String resetLink = baseUrl + "/?resetToken=" + rawToken;
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(mailFrom.isBlank() ? mailUsername : mailFrom);
        message.setTo(toEmail);
        message.setSubject("Reset your StudyFlow password");
        message.setText("""
                Hello,

                We received a request to reset your StudyFlow password.

                Open this link to set a new password:
                %s

                This link works only once and expires in 1 hour.

                If you did not ask for this, you can ignore this email.
                Your password will not change.

                - StudyFlow
                """.formatted(resetLink));
        try {
            mailSender.send(message);
            log.info("Password reset email sent.");
            return true;
        } catch (Exception e) {
            // Warning only, without the token/link or recipient details
            // beyond the failure type, so logs never leak a usable link.
            log.warn("Password reset email could not be sent ({}).",
                    e.getClass().getSimpleName());
            return false;
        }
    }
}
