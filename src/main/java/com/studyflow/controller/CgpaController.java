package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.CgpaService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Anna University result-sheet CGPA. Login required (SecurityConfig);
 * every row belongs to the logged-in account only.
 */
@RestController
@RequestMapping("/api/student/result-sheet")
public class CgpaController {

    private final CgpaService cgpa;

    public CgpaController(CgpaService cgpa) {
        this.cgpa = cgpa;
    }

    /** Saved rows + semester GPA + overall CGPA. */
    @GetMapping
    public Dtos.ResultSummary summary() {
        return cgpa.summary(JwtAuthFilter.currentStudentId());
    }

    /** AI-read a result sheet photo/PDF into editable rows. Saves nothing. */
    @PostMapping(value = "/extract", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Dtos.ResultExtractResponse extract(@RequestParam("file") MultipartFile file)
            throws IOException {
        return cgpa.extract(JwtAuthFilter.currentStudentId(),
                file == null ? null : file.getBytes(),
                file == null ? null : file.getContentType());
    }

    /** Save the rows after the student checked and corrected them. */
    @PostMapping("/save")
    public Dtos.ResultSummary save(@RequestBody Dtos.ResultSaveRequest request) {
        return cgpa.save(JwtAuthFilter.currentStudentId(), request);
    }

    @DeleteMapping("/{id}")
    public Dtos.ResultSummary delete(@PathVariable Long id) {
        return cgpa.delete(JwtAuthFilter.currentStudentId(), id);
    }
}
