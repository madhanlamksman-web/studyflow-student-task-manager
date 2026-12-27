package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.AccountDeletionService;
import com.studyflow.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Registration, login, logout and "who am I". */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;
    private final AccountDeletionService accountDeletion;

    public AuthController(AuthService auth, AccountDeletionService accountDeletion) {
        this.auth = auth;
        this.accountDeletion = accountDeletion;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.AuthResponse register(@Valid @RequestBody Dtos.RegisterRequest request,
                                      HttpServletRequest http) {
        return auth.register(request, clientIp(http));
    }

    @PostMapping("/login")
    public Dtos.AuthResponse login(@Valid @RequestBody Dtos.LoginRequest request,
                                   HttpServletRequest http) {
        return auth.login(request, clientIp(http));
    }

    @PostMapping("/forgot-password")
    public Dtos.MessageResponse forgotPassword(@Valid @RequestBody Dtos.ForgotPasswordRequest request) {
        return auth.forgotPassword(request.email());
    }

    @PostMapping("/reset-password")
    public Dtos.MessageResponse resetPassword(@Valid @RequestBody Dtos.ResetPasswordRequest request) {
        return auth.resetPassword(request.token(), request.newPassword());
    }

    private String clientIp(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return http.getRemoteAddr();
    }

    /** Delete my own account and personal data (password + DELETE confirmation). */
    @DeleteMapping("/me")
    public Dtos.MessageResponse deleteMe(@Valid @RequestBody Dtos.DeleteAccountRequest request) {
        accountDeletion.deleteMyAccount(JwtAuthFilter.currentStudentId(),
                request.password(), request.confirmation());
        return new Dtos.MessageResponse("Your account and personal data have been deleted.");
    }

    @GetMapping("/me")
    public Dtos.StudentDto me() {
        return Dtos.StudentDto.from(auth.requireStudent(JwtAuthFilter.currentStudentId()));
    }

    /**
     * JWT logout is client-side: the browser deletes its token.
     * This endpoint exists so the frontend has a clean, explicit logout call.
     */
    @PostMapping("/logout")
    public Dtos.MessageResponse logout() {
        return new Dtos.MessageResponse("Logged out. See you soon!");
    }
}
