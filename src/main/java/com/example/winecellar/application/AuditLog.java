package com.example.winecellar.application;

import com.example.winecellar.domain.AuditEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * Skriver till auditloggen (WINE-60, se ADR 0032). Får aldrig kunna fälla det
 * användaren gör: alla fel fångas och loggas i systemloggen, utan användarnamn
 * eller mer info. Anropas efter att handlingen genomförts, utanför dess
 * transaktion.
 */
@Service
public class AuditLog {

    private static final Logger log = LoggerFactory.getLogger(AuditLog.class);

    private final AuditLogRepository repository;
    private final Clock clock;

    public AuditLog(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** En genomförd händelse utan mer info. */
    public void success(String username, AuditEvent.Action action) {
        record(username, action, null, AuditEvent.Outcome.SUCCESS);
    }

    /** En genomförd händelse med mer info (vinets namn eller filtersträngen). */
    public void success(String username, AuditEvent.Action action, String details) {
        record(username, action, details, AuditEvent.Outcome.SUCCESS);
    }

    public void record(String username, AuditEvent.Action action, String details, AuditEvent.Outcome outcome) {
        try {
            repository.add(new AuditEvent(username, action, details, outcome, clock.instant()));
        } catch (RuntimeException e) {
            log.warn("Kunde inte skriva {} till auditloggen ({})", action, e.getClass().getName());
        }
    }
}
