package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.service.DashboardService;
import com.studyflow.service.SubjectService;
import com.studyflow.service.TaskService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One call powers the dashboard + progress pages. */
@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboard;
    private final SubjectService subjects;
    private final TaskService tasks;

    public DashboardController(DashboardService dashboard, SubjectService subjects, TaskService tasks) {
        this.dashboard = dashboard;
        this.subjects = subjects;
        this.tasks = tasks;
    }

    @GetMapping("/dashboard")
    public Dtos.DashboardDto dashboard() {
        return dashboard.dashboard(JwtAuthFilter.currentStudentId());
    }

    /** One request for first load instead of subjects + tasks + dashboard + tasks again. */
    @GetMapping("/bootstrap")
    public Dtos.BootstrapDto bootstrap() {
        Long studentId = JwtAuthFilter.currentStudentId();
        return new Dtos.BootstrapDto(subjects.list(studentId),
                tasks.list(studentId, null, null, null, null, "due"),
                dashboard.dashboard(studentId));
    }
}
