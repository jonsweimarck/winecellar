package com.example.winecellar.domain;

import java.time.Instant;

/**
 * En rad i auditloggen (WINE-60, se ADR 0032): vad en användare gjorde och när.
 * Användaren anges med sitt användarnamn som text, inte med ett id, så att raden
 * går att läsa även efter att kontot raderats. {@code details} är null för
 * händelser utan mer information. Utfallet hålls skilt från händelsen, så att
 * misslyckade försök kan börja loggas utan nya händelsenamn.
 */
public record AuditEvent(String username, Action action, String details, Outcome outcome, Instant occurredAt) {

    public enum Action {
        LOGIN, SEARCH, CREATE_WINE, UPDATE_WINE, DELETE_WINE, PHOTO_WINE
    }

    public enum Outcome {
        SUCCESS, FAILURE
    }
}
