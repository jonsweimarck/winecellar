package com.example.winecellar.infrastructure;

import com.example.winecellar.application.AuditLogPage;
import com.example.winecellar.application.AuditLogRepository;
import com.example.winecellar.domain.AuditEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Testdubblett för {@link AuditLogRepository}, samma filtrering och ordning som JPA-adaptern. */
public class InMemoryAuditLogRepository implements AuditLogRepository {

    private final List<AuditEvent> events = new ArrayList<>();

    @Override
    public void add(AuditEvent event) {
        events.add(event);
    }

    @Override
    public AuditLogPage find(String usernameFilter, int page, int pageSize) {
        String filter = usernameFilter.toLowerCase(Locale.ROOT);
        // Omvänd insättningsordning före den stabila sorteringen: vid lika tid kommer senast tillagd först.
        List<AuditEvent> matching = new ArrayList<>(events);
        Collections.reverse(matching);
        matching.removeIf(event -> !event.username().toLowerCase(Locale.ROOT).contains(filter));
        matching.sort(Comparator.comparing(AuditEvent::occurredAt).reversed());
        int from = (int) Math.min((long) (page - 1) * pageSize, matching.size());
        int to = Math.min(from + pageSize, matching.size());
        int totalPages = Math.max(1, (matching.size() + pageSize - 1) / pageSize);
        return new AuditLogPage(List.copyOf(matching.subList(from, to)), page, totalPages);
    }
}
