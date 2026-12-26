package com.example.winecellar.web;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WINE-75: vinformulärets gränser för fritext och taggar, och NUL-tecken, mot riktig databas. */
@SpringBootTest
@AutoConfigureMockMvc
class VinFormularFritextIT extends SharedPostgres {

    private static final String KONTO = "formularfritext";
    private static final String TOO_LONG = "Texten är längre än 32 767 tecken.";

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

    @ParameterizedTest
    @ValueSource(strings = {"region", "subregion", "grapes", "purchaseReason", "tastingNotes", "ownRating",
            "systembolagetDescription", "munskankarnaReview", "otherReference"})
    void skaVisaFelOchInteSparaFörLångFritext(String field) throws Exception {
        String text = "a".repeat(32_768);

        mockMvc.perform(wine(post("/wines")).param(field, text))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(TOO_LONG)))
                .andExpect(content().string(containsString(text)));

        assertThat(wineService.listWines(owner)).isEmpty();
    }

    @Test
    void skaInteÄndraEttSparatVinNärEttVärdeÄrFörLångt() throws Exception {
        Wine saved = wineService.save(Wine.builder().name("Barolo").quantity(1).owner(owner).build());

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tastingNotes", "a".repeat(32_768)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(TOO_LONG)));

        assertThat(wineService.findById(saved.id(), owner).orElseThrow().name()).isEqualTo("Barolo");
    }

    @Test
    void skaRäknaFritextSåSomExcelGör() throws Exception {
        String emoji = "🍷";

        mockMvc.perform(wine(post("/wines")).param("tastingNotes", emoji.repeat(16_384)))
                .andExpect(content().string(containsString(TOO_LONG)));
        mockMvc.perform(wine(post("/wines")).param("tastingNotes", emoji.repeat(16_383) + "a"))
                .andExpect(redirectedUrl("/"));
    }

    /** Webbläsaren skickar radslut i en textarea som två tecken, men de räknas och sparas som ett. */
    @Test
    void skaRäknaOchSparaEnRadbrytningSomEttTecken() throws Exception {
        String atLimit = "a\r\n".repeat(16_383) + "a";
        String stored = "a\n".repeat(16_383) + "a";
        MockHttpServletRequestBuilder request = wine(post("/wines"));
        List.of("region", "subregion", "grapes", "purchaseReason", "tastingNotes", "ownRating",
                        "systembolagetDescription", "munskankarnaReview", "otherReference")
                .forEach(field -> request.param(field, atLimit));

        mockMvc.perform(request).andExpect(redirectedUrl("/"));

        Wine saved = wineService.listWines(owner).getFirst();
        assertThat(List.of(saved.region(), saved.subregion(), saved.grapes(), saved.purchaseReason(),
                saved.tastingNotes(), saved.ownRating(), saved.systembolagetDescription(), saved.munskankarnaReview(),
                saved.otherReference())).containsOnly(stored);

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tastingNotes", atLimit + "\r\n"))
                .andExpect(content().string(containsString(TOO_LONG)));
    }

    @Test
    void skaVisaFelFörEnFörLångTaggOchBehållaTaggarna() throws Exception {
        String tag = "b".repeat(3_000);

        mockMvc.perform(wine(post("/wines")).param("tags", "Favorit", tag))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Taggen ”bbbbbbbbbbbbbbbbbbbb…” är längre än 255 tecken.")))
                .andExpect(content().string(containsString("value=\"Favorit\"")))
                .andExpect(content().string(containsString("value=\"" + tag + "\"")));

        assertThat(wineService.listWines(owner)).isEmpty();
    }

    @Test
    void skaVisaFelNärTaggarnaTillsammansInteRymsIEnCell() throws Exception {
        String[] tags = IntStream.range(0, 100).mapToObj(i -> String.format("%03d", i) + "🍷".repeat(200))
                .toArray(String[]::new);

        mockMvc.perform(wine(post("/wines")).param("tags", tags))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Taggarna är tillsammans längre än 32 767 tecken.")));

        assertThat(wineService.listWines(owner)).isEmpty();
    }

    @Test
    void skaVisaFelFörFlerÄnHundraTaggarBådeVidTilläggOchRedigering() throws Exception {
        String[] tags = IntStream.range(0, 101).mapToObj(i -> "t" + i).toArray(String[]::new);

        mockMvc.perform(wine(post("/wines")).param("tags", tags))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ett vin kan ha högst 100 taggar.")))
                .andExpect(content().string(containsString("value=\"t100\"")));
        assertThat(wineService.listWines(owner)).isEmpty();

        Wine saved = wineService.save(Wine.builder().name("Barolo").quantity(1).owner(owner).build());
        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", tags))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ett vin kan ha högst 100 taggar.")));
        assertThat(wineService.findById(saved.id(), owner).orElseThrow().tags()).isEmpty();
    }

    @Test
    void skaStoppaNästaSparningNärEnRedanSparadTaggÄrFörLång() throws Exception {
        Wine saved = wineService.save(Wine.builder().name("Barolo").quantity(1).owner(owner)
                .tags(Set.of("d".repeat(300))).build());

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", "d".repeat(300)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("är längre än 255 tecken.")));
    }

    @Test
    void skaTaBortNulTeckenUrAllaTextfältOchTaggar() throws Exception {
        mockMvc.perform(post("/wines").with(user(KONTO)).with(csrf())
                        .param("name", "Ba\0rolo").param("quantity", "1\0")
                        .param("producer", "Pro\0ducent").param("country", "Ita\0lien").param("location", "Lå\0da")
                        .param("region", "\0").param("subregion", "Al\0ba").param("grapes", "Neb\0biolo")
                        .param("purchaseReason", "a\0b").param("tastingNotes", "c\0d").param("ownRating", "e\0f")
                        .param("systembolagetProductNumber", "1\u00002").param("systembolagetDescription", "g\0h")
                        .param("munskankarnaReview", "i\0j").param("otherReference", "k\0l")
                        .param("tags", "Fa\0vorit", "\0"))
                .andExpect(redirectedUrl("/"));

        Wine saved = wineService.listWines(owner).getFirst();
        assertThat(List.of(saved.name(), saved.producer(), saved.country(), saved.location(), saved.subregion(),
                saved.grapes(), saved.purchaseReason(), saved.tastingNotes(), saved.ownRating(),
                saved.systembolagetProductNumber(), saved.systembolagetDescription(), saved.munskankarnaReview(),
                saved.otherReference()))
                .containsExactly("Barolo", "Producent", "Italien", "Låda", "Alba", "Nebbiolo", "ab", "cd", "ef",
                        "12", "gh", "ij", "kl");
        assertThat(saved.region()).isNull();
        assertThat(saved.tags()).containsExactly("Favorit");

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", "En\0sam"))
                .andExpect(redirectedUrl("/"));

        assertThat(wineService.findById(saved.id(), owner).orElseThrow().tags()).containsExactly("Ensam");
    }

    private static MockHttpServletRequestBuilder wine(MockHttpServletRequestBuilder request) {
        return request.with(user(KONTO)).with(csrf()).param("name", "Barolo").param("quantity", "1");
    }
}
