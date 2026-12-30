package com.example.winecellar.acceptance;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.support.TestAccounts;
import io.cucumber.java.sv.Givet;
import io.cucumber.java.sv.När;
import io.cucumber.java.sv.Så;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * WINE-83: formulärets gräns för inköpsdatum, mot hela webblagret och en riktig Postgres.
 * Importscenarierna i samma feature använder stegen i {@link ImportSteps}. Kontot skapas i
 * stegen, efter de delade städhookarna.
 */
public class PurchaseDateSteps {

    private static final String ACCOUNT = "inkopsdatumStepsTest";
    private static final String DATE_ERROR =
            "Ange ett giltigt datum mellan 1900-01-01 och 9999-12-31 (ÅÅÅÅ-MM-DD).";

    @Autowired
    private WineService wineService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private WebApplicationContext webApplicationContext;

    private UserId owner;
    private Wine saved;
    private String enteredDate;
    private String page;

    @När("jag sparar ett vin med inköpsdatumet {string}")
    public void jagSpararEttVinMedInköpsdatumet(String date) throws Exception {
        register();
        enteredDate = date;
        page = mockMvc().perform(form(post("/wines"), date)).andReturn().getResponse().getContentAsString();
    }

    @Så("visas formuläret igen med fel vid inköpsdatumet och allt ifyllt kvar")
    public void visasFormuläretIgenMedFel() {
        assertDateError();
        assertThat(page)
                .contains("value=\"Barolo\"")
                .contains("value=\"Pio Cesare\"")
                .contains("value=\"3\"");
    }

    @Så("inget sparas")
    public void ingetSparas() {
        assertThat(wineService.listWines(owner)).isEmpty();
    }

    @Så("sparas vinet med inköpsdatumet {string}")
    public void sparasVinetMedInköpsdatumet(String date) {
        assertThat(wineService.listWines(owner))
                .extracting(Wine::purchaseDate).containsExactly(LocalDate.parse(date));
    }

    @Givet("ett vin som redan har inköpsdatumet {string}")
    public void ettVinSomRedanHarInköpsdatumet(String date) {
        register();
        enteredDate = date;
        saved = wineService.save(Wine.builder()
                .name("Barolo").producer("Pio Cesare").quantity(3)
                .purchaseDate(LocalDate.parse(date)).owner(owner).build());
    }

    @Så("visas vinet i listan med inköpsdatumet {string}")
    public void visasVinetIListan(String date) throws Exception {
        String list = mockMvc().perform(get("/").with(user(ACCOUNT))).andReturn().getResponse().getContentAsString();
        assertThat(list).contains("Barolo").contains(date);
    }

    @Så("när jag sparar vinet utan att rätta datumet visas ett fel vid inköpsdatumet")
    public void närJagSpararUtanAttRätta() throws Exception {
        String editForm = mockMvc().perform(get("/wines/{id}/redigera", saved.id().value()).with(user(ACCOUNT)))
                .andReturn().getResponse().getContentAsString();
        Matcher value = Pattern.compile("value=\"([^\"]*)\"").matcher(dateInput(editForm));
        assertThat(value.find()).isTrue();

        page = mockMvc().perform(form(post("/wines/{id}/redigera", saved.id().value()), value.group(1)))
                .andReturn().getResponse().getContentAsString();

        assertDateError();
        assertThat(wineService.listWines(owner))
                .extracting(Wine::purchaseDate).containsExactly(LocalDate.parse(enteredDate));
    }

    private void assertDateError() {
        assertThat(dateInput(page)).contains("value=\"" + enteredDate + "\"").contains("aria-invalid=\"true\"");
        assertThat(page).contains(DATE_ERROR);
    }

    private static String dateInput(String html) {
        Matcher input = Pattern.compile("<input[^>]*name=\"purchaseDate\"[^>]*>").matcher(html);
        assertThat(input.find()).isTrue();
        return input.group();
    }

    private void register() {
        testAccounts.register(ACCOUNT, "testlösenord123");
        owner = userRepository.findByUsername(ACCOUNT).orElseThrow().id();
        List<Wine> existing = wineService.listWines(owner);
        existing.forEach(wine -> wineService.removeWine(wine.id(), owner));
    }

    private MockMvc mockMvc() {
        return MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
    }

    private static MockHttpServletRequestBuilder form(MockHttpServletRequestBuilder request, String date) {
        return request.with(user(ACCOUNT)).with(csrf())
                .param("name", "Barolo")
                .param("producer", "Pio Cesare")
                .param("quantity", "3")
                .param("purchaseDate", date);
    }
}
