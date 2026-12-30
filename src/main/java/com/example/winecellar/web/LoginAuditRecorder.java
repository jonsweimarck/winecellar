package com.example.winecellar.web;

import com.example.winecellar.application.AuditLog;
import com.example.winecellar.domain.AuditEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

/**
 * Loggar LOGIN i auditloggen (WINE-60). Samma händelse som {@link LastLoginRecorder}: publiceras
 * både vid formulärinloggning och remember-me, aldrig vid en misslyckad inloggning.
 */
@Component
class LoginAuditRecorder {

    private final AuditLog auditLog;

    LoginAuditRecorder(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    @EventListener
    void onLogin(InteractiveAuthenticationSuccessEvent event) {
        auditLog.success(event.getAuthentication().getName(), AuditEvent.Action.LOGIN);
    }
}
