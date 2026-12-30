package com.example.winecellar.web;

import com.example.winecellar.domain.AuditEvent;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** En rad på loggsidan, tiden färdigformaterad i UTC som på adminsidan. */
record AuditEventView(String time, String username, String action, String details, String outcome) {

    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);

    static AuditEventView of(AuditEvent event) {
        return new AuditEventView(FORMAT.format(event.occurredAt()), event.username(), event.action().name(),
                event.details(), event.outcome().name());
    }
}
