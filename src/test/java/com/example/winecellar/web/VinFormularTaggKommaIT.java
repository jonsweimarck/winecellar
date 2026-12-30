package com.example.winecellar.web;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.infrastructure.excel.WineRowWriter;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WINE-77: en tagg med kommatecken är en tagg, även när den är vinets enda. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class VinFormularTaggKommaIT extends SharedPostgres {

    private static final String KONTO = "formulartaggkomma";
    private static final String LÖSENORD = "testlösenord123";
    private static final String TAG = "Fest, jul";
    private static final String CHECKBOX = "name=\"tags\" value=\"" + TAG + "\" checked";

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

    @Test
    void skaBehållaEnEnsamTaggVidTillägg() throws Exception {
        mockMvc.perform(wine(post("/wines")).param("tags", TAG)).andExpect(redirectedUrl("/"));

        assertThat(wineService.listWines(owner).getFirst().tags()).containsExactly(TAG);
    }

    @Test
    void skaBehållaEnEnsamTaggVidRedigering() throws Exception {
        Wine saved = savedWine(TAG);

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", TAG))
                .andExpect(redirectedUrl("/"));

        assertThat(tagsOf(saved)).containsExactly(TAG);
    }

    @Test
    void skaVisaEnEnsamTaggHelEfterEttFormulärfel() throws Exception {
        Wine saved = savedWine(TAG);

        mockMvc.perform(wine(post("/wines")).param("tags", TAG).param("price", "abc"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CHECKBOX)));
        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", TAG).param("price", "abc"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(CHECKBOX)));
    }

    @Test
    void skaVisaEnEnsamTaggHelIDubblettvarningenOchSparaDenDärifrån() throws Exception {
        savedWine();

        mockMvc.perform(wine(post("/wines")).param("tags", TAG))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Lägg till som nytt vin ändå")))
                .andExpect(content().string(containsString(CHECKBOX)));
        mockMvc.perform(wine(post("/wines")).param("tags", TAG).param("confirmAdd", "true"))
                .andExpect(redirectedUrl("/"));

        assertThat(wineService.listWines(owner)).extracting(Wine::tags)
                .containsExactlyInAnyOrder(Set.of(), Set.of(TAG));
    }

    @Test
    void skaVisaFelFörEnEnsamFörLångTaggMedKommatecken() throws Exception {
        Wine saved = savedWine();
        String tag = "a".repeat(200) + ", " + "b".repeat(100);
        String error = "Taggen ”aaaaaaaaaaaaaaaaaaaa…” är längre än 255 tecken.";

        mockMvc.perform(wine(post("/wines")).param("tags", tag))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(error)));
        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", tag))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(error)));

        assertThat(wineService.listWines(owner)).extracting(Wine::tags).containsExactly(Set.of());
    }

    @Test
    void skaSparaFleraTaggarTrimmadeOchUtanNulOchTommaVärden() throws Exception {
        Wine saved = savedWine();

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value()))
                        .param("tags", " " + TAG + " ", "Fa\0vorit", "favorit", "  "))
                .andExpect(redirectedUrl("/"));
        assertThat(tagsOf(saved)).containsExactlyInAnyOrder(TAG, "Favorit");

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", "  Ensam\0  "))
                .andExpect(redirectedUrl("/"));
        assertThat(tagsOf(saved)).containsExactly("Ensam");

        mockMvc.perform(wine(post("/wines/{id}/redigera", saved.id().value())).param("tags", ""))
                .andExpect(redirectedUrl("/"));
        assertThat(tagsOf(saved)).isEmpty();
    }

    @Test
    void skaBehållaTaggenNärEttImporteratVinSparasOförändratIEnSmalWebbläsare(@TempDir Path tempDir)
            throws Exception {
        Path xlsx = xlsxWith(Wine.builder().name("Barolo").quantity(1).tags(Set.of(TAG)).build(),
                tempDir.resolve("vinlista.xlsx"));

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

            page.navigate(url("/import"));
            page.locator("#fil-input").setInputFiles(xlsx);
            page.locator("#import-submit").click();
            page.locator("button:has-text(\"Importera\")").click();
            page.locator(".sammanfattning:has-text(\"Importerade som nya viner\")").waitFor();
            Wine imported = wineService.listWines(owner).getFirst();
            assertThat(imported.tags()).containsExactly(TAG);

            page.navigate(url("/wines/" + imported.id().value() + "/redigera"));
            page.locator("button:has-text(\"Spara\")").click();
            page.waitForURL(url("/"));

            assertThat(tagsOf(imported)).containsExactly(TAG);
        }
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private Wine savedWine(String... tags) {
        return wineService.save(Wine.builder().name("Barolo").quantity(1).owner(owner).tags(Set.of(tags)).build());
    }

    private Set<String> tagsOf(Wine wine) {
        return wineService.findById(wine.id(), owner).orElseThrow().tags();
    }

    private static Path xlsxWith(Wine wine, Path file) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file)) {
            Sheet sheet = workbook.createSheet(WineRowWriter.SHEET_NAME);
            WineRowWriter.writeHeaderRow(sheet);
            new WineRowWriter().write(wine, sheet.createRow(1), workbook.createCellStyle());
            workbook.write(out);
        }
        return file;
    }

    private static MockHttpServletRequestBuilder wine(MockHttpServletRequestBuilder request) {
        return request.with(user(KONTO)).with(csrf()).param("name", "Barolo").param("quantity", "1");
    }
}
