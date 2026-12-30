package com.example.winecellar.web;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WINE-80: ett ensamt filtervärde med kommatecken på startsidan är ett värde. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class VinlistaFilterKommaIT extends SharedPostgres {

    private static final String KONTO = "vinlistafilterkomma";
    private static final String LÖSENORD = "testlösenord123";
    private static final String KOMMA = "Fest, jul";

    @LocalServerPort
    private int port;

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
        testAccounts.register(KONTO, LÖSENORD);
        owner = userRepository.findByUsername(KONTO).orElseThrow().id();
        wineService.listWines(owner).forEach(wine -> wineService.removeWine(wine.id(), owner));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tag", "country", "region", "subregion", "name"})
    void skaFiltreraPåEttEnsamtVärdeMedKommateckenOchKommaIhågDet(String facet) throws Exception {
        save(facet, KOMMA);
        save(facet, "Fest");
        save(facet, "jul");
        MockHttpSession session = new MockHttpSession();

        MvcResult filtered = show(session, sorted().param(facet, KOMMA));

        assertThat(shown(filtered, facet)).containsExactly(KOMMA);
        assertThat(html(filtered)).contains(KOMMA + " ×");
        if (!facet.equals("name")) {
            assertThat(html(filtered)).containsPattern(
                    "name=\"" + facet + "\" value=\"" + KOMMA + "\"\\s+checked");
        }
        assertThat(shown(show(session, get("/")), facet)).containsExactly(KOMMA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tag", "country", "region", "subregion", "name"})
    void skaBehållaVärdetMedKommateckenEfterEnResetLänk(String facet) throws Exception {
        save(facet, KOMMA);
        save(facet, "Fest");
        MockHttpSession session = new MockHttpSession();
        show(session, sorted().param(facet, "Fest"));

        assertThat(shown(show(session, get("/").param("reset", "true").param(facet, KOMMA)), facet))
                .containsExactly(KOMMA);
        assertThat(shown(show(session, get("/")), facet)).containsExactly(KOMMA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"tag", "country", "region", "subregion", "name"})
    void skaKunnaTaBortEttChipInviBredvidEttVärdeMedKommatecken(String facet) throws Exception {
        save(facet, KOMMA);
        save(facet, "Vardag");
        save(facet, "Fest");
        MockHttpSession session = new MockHttpSession();

        MvcResult both = show(session, sorted().param(facet, KOMMA, "Vardag"));
        assertThat(shown(both, facet)).containsExactlyInAnyOrder(KOMMA, "Vardag");

        MvcResult onlyComma = show(session, get(chipLink(both, "Vardag")));
        assertThat(shown(onlyComma, facet)).containsExactly(KOMMA);

        MvcResult none = show(session, get(chipLink(onlyComma, KOMMA)));
        assertThat(shown(none, facet)).containsExactlyInAnyOrder(KOMMA, "Vardag", "Fest");
    }

    @Test
    void skaBehandlaEttHandskrivetVärdeMedKommateckenUtanMellanslagSomEttVärde() throws Exception {
        save("tag", "Fest,jul");
        save("tag", "Fest");
        save("tag", "jul");

        MvcResult result = show(new MockHttpSession(), get(URI.create("/?tag=Fest,jul")));

        assertThat(shown(result, "tag")).containsExactly("Fest,jul");
    }

    @Test
    void skaTömmaDetIhågkomnaFiltretMedEttTomtVärde() throws Exception {
        save("tag", KOMMA);
        save("tag", "Fest");
        MockHttpSession session = new MockHttpSession();
        show(session, sorted().param("tag", KOMMA));

        MvcResult result = show(session, get("/").param("tag", ""));

        assertThat(shown(result, "tag")).containsExactlyInAnyOrder(KOMMA, "Fest");
        assertThat(html(result)).doesNotContain("class=\"chip\" href");
    }

    @Test
    void skaVisaVinetNärChattensLänkTillEttNamnMedKommateckenFöljs() throws Exception {
        save("name", KOMMA);
        save("name", "Fest");
        String answer = ChatWineMentionLinker.toHtmlWithWineLinks("Prova " + KOMMA + ".", List.of(KOMMA, "Fest"));
        Matcher links = Pattern.compile("href=\"([^\"]+)\"").matcher(answer);
        int count = 0;

        while (links.find()) {
            URI link = URI.create(HtmlUtils.htmlUnescape(links.group(1)));
            assertThat(shown(show(new MockHttpSession(), get(link)), "name")).containsExactly(KOMMA);
            count++;
        }

        assertThat(count).isEqualTo(2);
    }

    @Test
    void skaVäljaOchTaBortEttFilterMedKommateckenIEnSmalWebbläsare() {
        save("tag", KOMMA);
        save("tag", "Fest");
        save("tag", "jul");

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                     .setViewportSize(390, 844).setIsMobile(true).setHasTouch(true))) {
            Page page = context.newPage();
            page.navigate(url("/login"));
            page.locator("#username").fill(KONTO);
            page.locator("#password").fill(LÖSENORD);
            page.locator("button[type=submit]").click();
            page.waitForURL(url("/"));

            page.locator(".filterpanel > summary").click();
            page.locator("input[name=tag][value=\"" + KOMMA + "\"]").check();

            assertThat(page.locator("#vinlista-kort .vinkort")).hasCount(1);
            assertThat(page.locator("#vinlista-kort .vinkort-namn")).containsText(KOMMA);
            assertThat(page.locator("a.chip")).hasText(KOMMA + " ×");

            page.navigate(url("/installningar"));
            page.navigate(url("/"));

            assertThat(page.locator("#vinlista-kort .vinkort")).hasCount(1);
            page.locator("a.chip").click();

            assertThat(page.locator("#vinlista-kort .vinkort")).hasCount(3);
            assertThat(page.locator("a.chip")).hasCount(0);
        }
    }

    /** Ett vin vars namn är värdet, och som har samma värde i den filtrerade facetten. */
    private void save(String facet, String value) {
        Wine.Builder wine = Wine.builder().name(value).quantity(1).owner(owner);
        switch (facet) {
            case "tag" -> wine.tags(Set.of(value));
            case "country" -> wine.country(value);
            // Regioner och underregioner syns i filterträdet bara under ett land.
            case "region" -> wine.country("Italien").region(value);
            case "subregion" -> wine.country("Italien").region("Toscana").subregion(value);
            default -> {
            }
        }
        wineService.save(wine.build());
    }

    private static MockHttpServletRequestBuilder sorted() {
        return get("/").param("sort", "NAME").param("direction", "ASCENDING");
    }

    private MvcResult show(MockHttpSession session, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.session(session).with(user(KONTO)))
                .andExpect(status().isOk())
                .andReturn();
    }

    @SuppressWarnings("unchecked")
    private static List<String> shown(MvcResult result, String facet) {
        List<Wine> wines = (List<Wine>) result.getModelAndView().getModel().get("wines");
        return wines.stream().map(Wine::name).toList();
    }

    private static String html(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString();
    }

    private static URI chipLink(MvcResult result, String label) throws Exception {
        Matcher chip = Pattern.compile("<a href=\"([^\"]+)\" class=\"chip\">" + Pattern.quote(label) + " ×</a>")
                .matcher(html(result));
        assertThat(chip.find()).as("chip för %s", label).isTrue();
        return URI.create(HtmlUtils.htmlUnescape(chip.group(1)));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
