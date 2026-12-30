package com.example.winecellar.infrastructure;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditEventJpaRepository extends JpaRepository<AuditEventEntity, Long> {

    Page<AuditEventEntity> findByUsernameContainingIgnoreCase(String username, Pageable pageable);
}
