package com.studyflow.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads "Authorization: Bearer <token>" on every request.
 * If the token is valid, the logged-in student id becomes the principal,
 * and controllers/services use it to load only that student's data.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final com.studyflow.repository.StudentRepository students;
    // Short cache avoids one far-away database round trip on every API call.
    // Deleted accounts are evicted by AccountDeletionService; max stale time is 2 minutes.
    private static final Map<Long, Long> EXISTS_CACHE = new ConcurrentHashMap<>();
    private static final long EXISTS_TTL_MS = 120_000;

    public JwtAuthFilter(JwtService jwtService,
                         com.studyflow.repository.StudentRepository students) {
        this.jwtService = jwtService;
        this.students = students;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            // A valid signature is not enough: the account must still exist,
            // so tokens of deleted/nonexistent users are rejected (401).
            jwtService.verify(header.substring(7))
                    .filter(this::accountExists)
                    .ifPresent(studentId -> {
                var auth = new UsernamePasswordAuthenticationToken(
                        studentId, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }
        chain.doFilter(request, response);
    }

    private boolean accountExists(Long studentId) {
        long now = System.currentTimeMillis();
        Long until = EXISTS_CACHE.get(studentId);
        if (until != null && until > now) return true;
        boolean exists = students.existsById(studentId);
        if (exists) {
            if (EXISTS_CACHE.size() > 1000) EXISTS_CACHE.clear();
            EXISTS_CACHE.put(studentId, now + EXISTS_TTL_MS);
        } else {
            EXISTS_CACHE.remove(studentId);
        }
        return exists;
    }

    public static void evictAccount(Long studentId) {
        EXISTS_CACHE.remove(studentId);
    }

    /** The logged-in student's id. Only call from authenticated endpoints. */
    public static Long currentStudentId() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (principal instanceof Long id) return id;
        throw new IllegalStateException("No authenticated student in context");
    }
}
