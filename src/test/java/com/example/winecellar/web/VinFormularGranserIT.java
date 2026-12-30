package com.example.winecellar.web;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

/** WINE-74: vinformulärets gränser mot riktig databas - värden på gränsen ska gå att spara. */
@SpringBootTest
@AutoConfigureMockMvc
class VinFormularGranserIT extends SharedPostgres {

    private static final String KONTO = "formulargranser";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WineService wineService;

    private UserId owner;

    @BeforeEach
    void setUp() {
        testAccounts.register(KONTO, "testlösenord123");
        owner = userRepository.findByUsername(KONTO).orElseThrow().id();
        wineService.listWines(owner).forEach(wine -> wineService.removeWine(wine.id(), owner));
    }

    @Test
    void skaSparaOchRedigeraVärdenPåGränsen() throws Exception {
        String text = "ö".repeat(255);
        mockMvc.perform(atTheLimit(post("/wines"), text, "9999-12-31"))
                .andExpect(redirectedUrl("/"));

        Wine saved = wineService.listWines(owner).getFirst();
        assertThat(saved.name()).isEqualTo(text);
        assertThat(saved.producer()).isEqualTo(text);
        assertThat(saved.country()).isEqualTo(text);
        assertThat(saved.location()).isEqualTo(text);
        assertThat(saved.systembolagetProductNumber()).isEqualTo(text);
        assertThat(saved.price()).hasToString("99999999.99");
        assertThat(saved.vivinoRating()).hasToString("9.9");
        assertThat(saved.quantity()).isEqualTo(100_000);
        assertThat(saved.vintage()).isEqualTo(9999);
        assertThat(saved.purchaseDate()).isEqualTo(LocalDate.of(9999, 12, 31));

        mockMvc.perform(atTheLimit(post("/wines/{id}/redigera", saved.id().value()), text, "1900-01-01"))
                .andExpect(redirectedUrl("/"));

        assertThat(wineService.findById(saved.id(), owner).orElseThrow().purchaseDate())
                .isEqualTo(LocalDate.of(1900, 1, 1));
    }

    /** WINE-83: ett äldre sparat datum får varken stoppa eller ändras av "öka antal" vid dubblett. */
    @Test
    void skaÖkaAntaletUtanAttRöraEttÄldreInköpsdatum() throws Exception {
        LocalDate old = LocalDate.of(24, 3, 15);
        Wine saved = wineService.save(
                Wine.builder().name("Barolo").quantity(1).purchaseDate(old).owner(owner).build());

        mockMvc.perform(post("/wines/{id}/dubblett-oka-antal", saved.id().value()).with(user(KONTO)).with(csrf()))
                .andExpect(redirectedUrl("/"));

        Wine updated = wineService.findById(saved.id(), owner).orElseThrow();
        assertThat(updated.quantity()).isEqualTo(2);
        assertThat(updated.purchaseDate()).isEqualTo(old);
    }

    private static MockHttpServletRequestBuilder atTheLimit(
            MockHttpServletRequestBuilder request, String text, String purchaseDate) {
        return request.with(user(KONTO)).with(csrf())
                .param("name", text)
                .param("producer", text)
                .param("country", text)
                .param("location", text)
                .param("systembolagetProductNumber", text)
                // Avrundas nedåt av databasen och ryms därför.
                .param("price", "99999999.994")
                .param("vivinoRating", "9.94")
                .param("quantity", "100000")
                .param("vintage", "9999")
                .param("purchaseDate", purchaseDate);
    }
}
