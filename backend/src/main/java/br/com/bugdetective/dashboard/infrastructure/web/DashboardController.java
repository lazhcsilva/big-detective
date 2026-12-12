package br.com.bugdetective.dashboard.infrastructure.web;

import br.com.bugdetective.dashboard.application.DashboardQuery;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DashboardController {
    private final DashboardQuery query;

    public DashboardController(DashboardQuery query) {
        this.query = query;
    }

    @GetMapping("/api/v1/dashboard")
    public DashboardQuery.Overview overview() {
        return query.overview();
    }
}
