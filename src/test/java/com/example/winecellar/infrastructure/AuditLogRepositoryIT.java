package com.example.winecellar.infrastructure;

import com.example.winecellar.application.AdminService;
import com.example.winecellar.application.AuditLogPage;
import com.example.winecellar.application.AuditLogRepository;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.domain.AuditEvent;
import com.example.winecellar.domain.User;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Auditloggens tabell och sidvisning (WINE-60) mot riktig Postgres. */
@SpringBootTest
class AuditLogRepositoryIT extends SharedPostgres {

    private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private AuditLogRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AdminService adminService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestAccounts testAccounts;

    @BeforeEach
    void clear() {
        jdbcTemplate.update("delete from audit_events");
    }

    @Test
    void shouldHaveNoCheckConstraintOnActionOrOutcome() {
        assertThat(jdbcTemplate.queryForList(
                "select conname from pg_constraint where conrelid = 'audit_events'::regclass and contype = 'c'",
                String.class)).isEmpty();
    }

    @Test
    void shouldPageNewestFirst() {
        for (int i = 0; i < 5; i++) {
            add("anna", i);
        }

        AuditLogPage first = repository.find("", 1, 2);
        AuditLogPage last = repository.find("", 3, 2);

        assertThat(first.totalPages()).isEqualTo(3);
        assertThat(first.events()).extracting(AuditEvent::details).containsExactly("4", "3");
        assertThat(last.events()).extracting(AuditEvent::details).containsExactly("0");
        assertThat(repository.find("", 4, 2).events()).isEmpty();
    }

    @Test
    void shouldFilterBySubstringIgnoringCaseWithoutWildcards() {
        add("Anna_B@exempel.com", 1);
        add("annaxb@exempel.com", 2);
        add("bengt@exempel.com", 3);

        assertThat(repository.find("ANNA", 1, 10).events()).hasSize(2);
        assertThat(repository.find("anna_", 1, 10).events()).extracting(AuditEvent::username)
                .containsExactly("Anna_B@exempel.com");
        assertThat(repository.find("%", 1, 10).events()).isEmpty();
    }

    /** Offseten i JPA får inte gå över Integer.MAX_VALUE, hur högt sidnumret än är. */
    @Test
    void shouldReturnEmptyPageForAbsurdlyHighPageNumber() {
        testAccounts.register("loggsidadmin", "ettLösenord123");
        User admin = userRepository.findByUsername("loggsidadmin").orElseThrow();
        userRepository.save(admin.withAdmin(true));
        add("anna", 1);

        assertThat(adminService.auditLog(admin.id(), "", 30_000_000).events()).isEmpty();
        assertThat(adminService.auditLog(admin.id(), "anna", Integer.MAX_VALUE).events()).isEmpty();
    }

    private void add(String username, int number) {
        repository.add(new AuditEvent(username, AuditEvent.Action.SEARCH, String.valueOf(number),
                AuditEvent.Outcome.SUCCESS, BASE.plusSeconds(number)));
    }
}
