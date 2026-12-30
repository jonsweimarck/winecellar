package com.example.winecellar.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * WINE-60. `action` och `outcome` är medvetet vanliga strängar, inte
 * {@code @Enumerated}: Hibernate skulle då lägga en CHECK-constraint på
 * kolumnen som ddl-auto: update aldrig uppdaterar när ett värde tillkommer
 * (se ADR 0032). Ingen relation till users - raderna ska överleva kontot.
 */
@Entity
@Table(name = "audit_events")
public class AuditEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "text")
    private String username;

    @Column(nullable = false)
    private String action;

    @Column(columnDefinition = "text")
    private String details;

    @Column(nullable = false)
    private String outcome;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    protected AuditEventEntity() {
    }

    AuditEventEntity(String username, String action, String details, String outcome, Instant occurredAt) {
        this.username = username;
        this.action = action;
        this.details = details;
        this.outcome = outcome;
        this.occurredAt = occurredAt;
    }

    String getUsername() {
        return username;
    }

    String getAction() {
        return action;
    }

    String getDetails() {
        return details;
    }

    String getOutcome() {
        return outcome;
    }

    Instant getOccurredAt() {
        return occurredAt;
    }
}
