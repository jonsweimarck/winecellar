package com.example.winecellar.web;

import com.example.winecellar.application.AdminService;
import com.example.winecellar.application.AuditLog;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.domain.AuditEvent;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.support.TestUsers;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** LOGIN i auditloggen (WINE-60) genom den riktiga säkerhetskedjan, även remember-me. */
@WebMvcTest(AdminController.class)
@Import({SecurityConfig.class, LoginAuditRecorder.class})
@TestPropertySource(properties = "winecellar.remember-me.key=test-remember-me-nyckel")
class LoginAuditRecorderTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private AdminService adminService;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private AuditLog auditLog;

    @BeforeEach
    void stubBob() {
        Instant now = Instant.now();
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(TestUsers.verifiedUser(
                new UserId(2L), "bob", passwordEncoder.encode("hemligt123"), now, 1, false, true, now)));
        when(adminService.auditLog(new UserId(2L), "", 1))
                .thenReturn(new com.example.winecellar.application.AuditLogPage(java.util.List.of(), 1, 1));
    }

    @Test
    void skaLoggaLoginVidFormulärinloggningOchNärRememberMeCookienLoggarInIgen() throws Exception {
        Cookie rememberMe = mockMvc.perform(post("/login").with(csrf())
                        .param("username", "bob").param("password", "hemligt123").param("remember-me", "on"))
                .andReturn().getResponse().getCookie("remember-me");
        assertThat(rememberMe).isNotNull();
        verify(auditLog, times(1)).success("bob", AuditEvent.Action.LOGIN);

        mockMvc.perform(get("/admin").cookie(rememberMe)).andExpect(status().isOk());

        verify(auditLog, times(2)).success("bob", AuditEvent.Action.LOGIN);
    }

    @Test
    void skaInteLoggaEnMisslyckadInloggning() throws Exception {
        mockMvc.perform(post("/login").with(csrf()).param("username", "bob").param("password", "fel"));

        verifyNoInteractions(auditLog);
    }
}
