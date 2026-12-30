package com.example.winecellar.application;

import com.example.winecellar.domain.AuditEvent;

/** Port för auditloggen (WINE-60). Rader läggs bara till och läses, de ändras eller raderas aldrig. */
public interface AuditLogRepository {

    void add(AuditEvent event);

    /**
     * En sida av loggen, nyast först.
     *
     * @param usernameFilter delsträng av användarnamnet, skiftlägesokänsligt; tom sträng = alla
     * @param page           sidnummer, från 1
     * @param pageSize       antal rader per sida
     */
    AuditLogPage find(String usernameFilter, int page, int pageSize);
}
