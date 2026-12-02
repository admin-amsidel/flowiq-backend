/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.controller;

import com.ianel.flowiq.dto.ItemDtos.ItemFilter;
import com.ianel.flowiq.dto.ReportDtos.Dashboard;
import com.ianel.flowiq.dto.ReportDtos.Summary;
import com.ianel.flowiq.security.AuthUser;
import com.ianel.flowiq.security.Checkpoint;
import com.ianel.flowiq.security.Menus;
import com.ianel.flowiq.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reports;

    @GetMapping("/dashboard")
    @Checkpoint(Menus.DASHBOARD)
    public Dashboard dashboard(@AuthenticationPrincipal AuthUser me) {
        return reports.dashboard(me);
    }

    /** Same filters as the item list (type, product, brand, statuses, assignee, created from / to...). */
    @GetMapping("/summary")
    @Checkpoint(Menus.REPORT_OVERVIEW)
    public Summary summary(@AuthenticationPrincipal AuthUser me, @ModelAttribute ItemFilter filter) {
        return reports.summary(me, filter);
    }
}
