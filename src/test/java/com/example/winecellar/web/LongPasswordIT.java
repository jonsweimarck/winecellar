package com.example.winecellar.web;

import com.example.winecellar.application.MailSender;
import com.example.winecellar.support.FakeMailSender;
import com.example.winecellar.support.SharedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/**
 * Ett lösenord över bcrypts 72 byte ska gå att välja både vid aktivering och återställning, och
 * sedan logga in i sin helhet (WINE-70).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(LongPasswordIT.Mail.class)
class LongPasswordIT extends SharedPostgres {

    @TestConfiguration
    static class Mail {
        @Bean
        @Primary
        FakeMailSender longPasswordMailSender() {
            return new FakeMailSender();
        }
    }

    // å (två byte) delas av bytegränsen: 71 ettbytetecken före.
    private static final String FIRST = "a".repeat(71) + "åäö-första";
    private static final String SECOND = "ö".repeat(60);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MailSender mailSender;

    @Test
    void skaKunnaAktiveraOchÅterställaMedLångtLösenordOchSedanLoggaIn() throws Exception {
        String address = "langt.losenord@example.com";

        mockMvc.perform(post("/registrera").with(csrf()).param("username", address))
                .andExpect(redirectedUrl("/registrerad"));
        mockMvc.perform(post("/verifiera").with(csrf()).param("token", latestToken(address))
                        .param("password", FIRST).param("confirmPassword", FIRST))
                .andExpect(redirectedUrl("/verifierad"));
        loginShouldSucceed(address, FIRST);

        mockMvc.perform(post("/glomt-losenord").with(csrf()).param("username", address));
        mockMvc.perform(post("/aterstall-losenord").with(csrf()).param("token", latestToken(address))
                        .param("password", SECOND).param("confirmPassword", SECOND))
                .andExpect(redirectedUrl("/losenord-andrat"));
        loginShouldSucceed(address, SECOND);
    }

    private String latestToken(String address) {
        return ((FakeMailSender) mailSender).sentTo(address).getLast().token();
    }

    private void loginShouldSucceed(String address, String password) throws Exception {
        mockMvc.perform(post("/login").with(csrf()).param("username", address).param("password", password))
                .andExpect(authenticated())
                .andExpect(redirectedUrl("/"));
    }
}
