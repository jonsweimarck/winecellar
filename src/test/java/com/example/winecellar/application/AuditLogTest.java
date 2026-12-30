package com.example.winecellar.application;

import com.example.winecellar.domain.AuditEvent;
import com.example.winecellar.infrastructure.InMemoryAuditLogRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class AuditLogTest {

    private static final Instant NOW = Instant.parse("2026-12-29T14:30:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void skaSparaHändelsenMedTidpunktOchUtfall() {
        InMemoryAuditLogRepository repository = new InMemoryAuditLogRepository();

        new AuditLog(repository, clock).success("anna", AuditEvent.Action.SEARCH, "search=barolo");

        assertThat(repository.find("", 1, 10).events()).containsExactly(new AuditEvent(
                "anna", AuditEvent.Action.SEARCH, "search=barolo", AuditEvent.Outcome.SUCCESS, NOW));
    }

    @Test
    void skaSväljaFelFrånLagringen() {
        AuditLogRepository broken = new AuditLogRepository() {
            @Override
            public void add(AuditEvent event) {
                throw new IllegalStateException("databasen nere");
            }

            @Override
            public AuditLogPage find(String usernameFilter, int page, int pageSize) {
                throw new UnsupportedOperationException();
            }
        };

        assertThatCode(() -> new AuditLog(broken, clock).success("anna", AuditEvent.Action.LOGIN))
                .doesNotThrowAnyException();
    }
}
