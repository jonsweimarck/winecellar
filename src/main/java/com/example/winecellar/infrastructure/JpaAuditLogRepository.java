package com.example.winecellar.infrastructure;

import com.example.winecellar.application.AuditLogPage;
import com.example.winecellar.application.AuditLogRepository;
import com.example.winecellar.domain.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

@Repository
public class JpaAuditLogRepository implements AuditLogRepository {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "occurredAt", "id");

    private final AuditEventJpaRepository repository;

    public JpaAuditLogRepository(AuditEventJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public void add(AuditEvent event) {
        repository.save(new AuditEventEntity(event.username(), event.action().name(), event.details(),
                event.outcome().name(), event.occurredAt()));
    }

    @Override
    public AuditLogPage find(String usernameFilter, int page, int pageSize) {
        PageRequest request = PageRequest.of(page - 1, pageSize, NEWEST_FIRST);
        Page<AuditEventEntity> result = usernameFilter.isEmpty()
                ? repository.findAll(request)
                : repository.findByUsernameContainingIgnoreCase(usernameFilter, request);
        return new AuditLogPage(result.stream().map(JpaAuditLogRepository::toDomain).toList(),
                page, Math.max(1, result.getTotalPages()));
    }

    private static AuditEvent toDomain(AuditEventEntity entity) {
        return new AuditEvent(entity.getUsername(), AuditEvent.Action.valueOf(entity.getAction()),
                entity.getDetails(), AuditEvent.Outcome.valueOf(entity.getOutcome()), entity.getOccurredAt());
    }
}
