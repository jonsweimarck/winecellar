package com.example.winecellar.application;

import com.example.winecellar.domain.AuditEvent;

import java.util.List;

/** En sida av auditloggen. {@code totalPages} är minst 1, även när loggen är tom. */
public record AuditLogPage(List<AuditEvent> events, int page, int totalPages) {
}
