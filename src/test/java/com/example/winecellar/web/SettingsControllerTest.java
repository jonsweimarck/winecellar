package com.example.winecellar.web;

import com.example.winecellar.support.TestUsers;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.domain.User;
import com.example.winecellar.domain.User.UserId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testar bara webblagret (ingen egen affärslogik utöver vinlistans
 * "Antal flaskor minst"-standardval, WINE-41, semantiken ändrad från
 * "fler än" i WINE-42). Verifierar att sidan faktiskt renderar länkarna
 * till import/export och logga-ut-formuläret (WINE-37), inte bara att
 * anropet ger 200.
 */
@WebMvcTest(SettingsController.class)
@Import(SecurityConfig.class)
class SettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserRepository userRepository;

    /**
     * CurrentUser är fail-closed (WINE-61): en autentiserad principal vars användare
     * saknas i databasen nekas. Testerna loggar in med user(...) utan en riktig
     * användarpost, så varje användarnamn får som standard en användare med id 1
     * (enskilda tester kan stubba om specifika namn).
     */
    @org.junit.jupiter.api.BeforeEach
    void defaultUserForAnyPrincipal() {
        when(userRepository.findByUsername(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation ->
                Optional.of(TestUsers.verifiedUser(new UserId(1L), invocation.getArgument(0), "hash", Instant.now(), 1, false, false, Instant.now())));
    }

    private static final UserId MIN_ANVÄNDARE_ID = new UserId(1L);

    @Test
    void skaVisaLänkarTillImportOchExportSamtLoggaUt() throws Exception {
        mockMvc.perform(get("/installningar").with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/import\"")))
                .andExpect(content().string(containsString("href=\"/export\"")))
                .andExpect(content().string(containsString("/logout")))
                .andExpect(content().string(containsString("Logga ut")));
    }

    @Test
    void skaNekaUtanInloggning() throws Exception {
        mockMvc.perform(get("/installningar"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void skaVisaSparatStandardvärdeFörAntalFlaskorFilter() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 2, false, false, Instant.now())));

        mockMvc.perform(get("/installningar").with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Antal flaskor minst")))
                .andExpect(content().string(containsString("name=\"minQuantity\"")))
                .andExpect(content().string(containsString("value=\"2\"")));
    }

    /**
     * WINE-45: fältet sparar sig självt (JS-driven, se installningar.html)
     * i stället för via en manuell knapptryckning - den gamla
     * "Spara"-knappen ska inte längre finnas kvar i markupen.
     */
    @Test
    void skaInteVisaEnSparaKnappFörAntalFlaskorFilter() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 2, false, false, Instant.now())));

        mockMvc.perform(get("/installningar").with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString(">Spara<"))));
    }

    @Test
    void skaSparaNyttStandardvärdeOchOmdirigeraTillbaka() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 0, false, false, Instant.now())));

        mockMvc.perform(post("/installningar/antal-flaskor-filter")
                        .with(user("testperson")).with(csrf())
                        .param("minQuantity", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/installningar"))
                .andExpect(flash().attribute("feedback", "Standardfilter sparat"));

        verify(userRepository).save(argThat(saved ->
                saved.id().equals(MIN_ANVÄNDARE_ID) && saved.defaultMinQuantityFilter() == 2));
    }

    @Test
    void skaSparaEttOmFältetLämnasTomt() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 3, false, false, Instant.now())));

        mockMvc.perform(post("/installningar/antal-flaskor-filter")
                        .with(user("testperson")).with(csrf())
                        .param("minQuantity", ""))
                .andExpect(status().is3xxRedirection());

        verify(userRepository).save(argThat(saved -> saved.defaultMinQuantityFilter() == 1));
    }

    /**
     * Granskningsfynd (kodgranskning av PR #21): Javadoc:en på
     * `saveDefaultMinQuantityFilter` lovar att "Blankt/oparsbart fält
     * faller tillbaka till" samma default som ett nytt konto får (1
     * sedan WINE-42), men implementationen hanterade tidigare bara
     * blankt/`null` - ett icke-blankt men icke-numeriskt värde kraschade
     * okontrollerat med `NumberFormatException`.
     */
    @Test
    void skaSparaEttOmFältetInteGårAttTolkaSomEttTal() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 3, false, false, Instant.now())));

        mockMvc.perform(post("/installningar/antal-flaskor-filter")
                        .with(user("testperson")).with(csrf())
                        .param("minQuantity", "abc"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/installningar"));

        verify(userRepository).save(argThat(saved -> saved.defaultMinQuantityFilter() == 1));
    }

    @Test
    void skaNekaSparningUtanInloggning() throws Exception {
        mockMvc.perform(post("/installningar/antal-flaskor-filter")
                        .with(csrf())
                        .param("minQuantity", "2"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        verify(userRepository, never()).save(any());
    }

    /**
     * WINE-50: "Välj eget betyg från munskänkarnas betygsskala" - en
     * kryssruta som styr vin-formular.html (se WineControllerTest), men
     * som i sig bara är kontobunden data precis som "Antal flaskor
     * minst" ovan.
     */
    @Test
    void skaVisaKryssrutaFörEgetBetygFrånSkala() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 1, false, false, Instant.now())));

        mockMvc.perform(get("/installningar").with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Välj eget betyg från munskänkarnas betygsskala")))
                .andExpect(content().string(containsString("name=\"ownRatingFromScale\"")))
                .andExpect(content().string(not(containsString("checked"))));
    }

    @Test
    void skaVisaKryssrutanIkryssadNärInställningenÄrPå() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 1, true, false, Instant.now())));

        mockMvc.perform(get("/installningar").with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("checked")));
    }

    @Test
    void skaSättaOwnRatingFromScaleTillSantNärRutanKryssasI() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 1, false, false, Instant.now())));

        mockMvc.perform(post("/installningar/eget-betyg-skala")
                        .with(user("testperson")).with(csrf())
                        .param("ownRatingFromScale", "on"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/installningar"))
                .andExpect(flash().attribute("feedback", "Inställning sparad"));

        verify(userRepository).save(argThat(saved ->
                saved.id().equals(MIN_ANVÄNDARE_ID) && saved.ownRatingFromScale()
                        && saved.defaultMinQuantityFilter() == 1));
    }

    /**
     * En obockad kryssruta postar INGET fält alls (HTML-standardbeteende) -
     * inte "false" - så avsaknaden av parametern måste tolkas som avstängd.
     */
    @Test
    void skaSättaOwnRatingFromScaleTillFalsktNärRutanLämnasOkryssad() throws Exception {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 1, true, false, Instant.now())));

        mockMvc.perform(post("/installningar/eget-betyg-skala")
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/installningar"));

        verify(userRepository).save(argThat(saved -> !saved.ownRatingFromScale()));
    }

    @Test
    void skaNekaSparningAvEgetBetygInställningUtanInloggning() throws Exception {
        mockMvc.perform(post("/installningar/eget-betyg-skala")
                        .with(csrf())
                        .param("ownRatingFromScale", "on"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        verify(userRepository, never()).save(any());
    }

    /** WINE-62: en sparning får aldrig tappa senaste login eller adminflaggan. */
    @Test
    void skaBäraVidareSenasteLoginOchAdminVidBådaInställningssparningarna() throws Exception {
        Instant lastLogin = Instant.parse("2026-10-07T17:32:45Z");
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 1, false, true, lastLogin)));

        mockMvc.perform(post("/installningar/antal-flaskor-filter")
                .with(user("testperson")).with(csrf()).param("minQuantity", "2"));
        mockMvc.perform(post("/installningar/eget-betyg-skala")
                .with(user("testperson")).with(csrf()).param("ownRatingFromScale", "on"));

        verify(userRepository, org.mockito.Mockito.times(2)).save(argThat(saved ->
                saved.admin() && lastLogin.equals(saved.lastLoginAt())));
    }
}
