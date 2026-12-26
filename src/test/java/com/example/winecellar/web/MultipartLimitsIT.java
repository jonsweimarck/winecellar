package com.example.winecellar.web;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.infrastructure.excel.WineRowWriter;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.FilePayload;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Tomcats egna gränser för multipart (antal delar och storlek på en dels rubriker) går bara att
 * pröva mot en riktig server - MockMvc går förbi Tomcats tolkning. Se server.tomcat.* i application.yml.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
class MultipartLimitsIT extends SharedPostgres {

    private static final String PASSWORD = "testlösenord123";
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");

    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WineService wineService;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @Test
    void skaImporteraHundraVinerMedVarsinBild(@TempDir Path tempDir) throws IOException {
        Path xlsx = tempDir.resolve("vinlista.xlsx");
        Path images = Files.createDirectory(tempDir.resolve("bilder"));
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsx)) {
            Sheet sheet = workbook.createSheet(WineRowWriter.SHEET_NAME);
            WineRowWriter.writeHeaderRow(sheet);
            CellStyle dateStyle = workbook.createCellStyle();
            for (int i = 1; i <= 100; i++) {
                String name = "Vin %03d".formatted(i);
                new WineRowWriter().write(Wine.builder().name(name).quantity(1).build(), sheet.createRow(i), dateStyle);
                Files.write(images.resolve(name + ".png"), PNG);
            }
            workbook.write(out);
        }

        try (BrowserContext context = loggedIn("import100")) {
            Page page = context.newPage();
            page.navigate(url("/import"));
            page.locator("#fil-input").setInputFiles(xlsx);
            page.locator("#bilder-input").setInputFiles(images);
            page.locator("#import-submit:not([disabled])").waitFor();
            page.locator("#import-submit").click();
            page.waitForURL("**/import");
            assertThat(page.locator(".sammanfattning").first().textContent()).contains("Nya viner: 100");

            page.locator("button:has-text(\"Importera\")").click();
            page.locator("text=Importerade som nya viner: 100").waitFor();
        }

        assertThat(winesOf("import100")).hasSize(100).allSatisfy(wine -> assertThat(wine.image()).isNotEmpty());
    }

    @Test
    void skaSparaEttVinMedMångaTaggar() {
        try (BrowserContext context = loggedIn("mangataggar")) {
            Page page = context.newPage();
            page.navigate(url("/wines/nytt"));
            page.locator("input[name=name]").fill("Taggigt vin");
            for (int i = 1; i <= 60; i++) {
                page.locator("#tagg-input").fill("Tagg " + i);
                page.locator("#tagg-lagg-till").click();
            }
            page.locator("button:has-text(\"Lägg till\")").click();
            page.waitForURL(url("/"));
        }

        assertThat(winesOf("mangataggar")).singleElement()
                .satisfies(wine -> assertThat(wine.tags()).hasSize(60));
    }

    /**
     * WINE-75: alla fritextfält och taggarna precis på gränsen samtidigt, med tecken som tar tre byte
     * och ord som är så olika som möjligt (störst sökindex). Ska gå att spara, söka på, exportera och
     * importera.
     */
    @Test
    void skaSparaSökaExporteraOchImporteraVärdenPåGränsen(@TempDir Path tempDir) throws IOException {
        Map<String, String> texts = new LinkedHashMap<>();
        List<String> fields = List.of("region", "subregion", "grapes", "purchaseReason", "tastingNotes", "ownRating",
                "systembolagetDescription", "munskankarnaReview", "otherReference");
        for (int field = 0; field < fields.size(); field++) {
            texts.put(fields.get(field), distinctWords(field, "barolo\r\n", 32_767));
        }
        // Högsta antalet taggar, var och en på 255 tecken. I exportens cellform blir de precis 32 767
        // UTF-16-enheter: emoji (två enheter) tar 7 069 av platserna.
        List<String> tags = IntStream.range(0, 100).mapToObj(i -> {
            int emoji = Math.max(0, Math.min(252, 7_069 - i * 252));
            return "%03d".formatted(i) + "🍷".repeat(emoji) + "漢".repeat(252 - emoji);
        }).toList();
        assertThat(String.join(", ", tags)).hasSize(32_767);

        Path export = tempDir.resolve("export.xlsx");
        try (BrowserContext context = loggedIn("pagransen")) {
            Page page = context.newPage();
            page.navigate(url("/wines/nytt"));
            FormData form = FormData.create()
                    .set("_csrf", page.locator("input[name=_csrf]").first().getAttribute("value"))
                    .set("name", "På gränsen")
                    .set("quantity", "1");
            texts.forEach(form::set);
            // Övriga fält i formuläret, så att antalet delar motsvarar ett helt ifyllt vin.
            Map.of("wineType", "RED", "producer", "ö".repeat(255), "country", "ö".repeat(255),
                    "location", "ö".repeat(255), "systembolagetProductNumber", "ö".repeat(255),
                    "vintage", "2020", "purchaseDate", "2024-03-15", "price", "250", "vivinoRating", "4.2",
                    "munskankarnaRating", "R16").forEach(form::set);
            form.set("bild", new FilePayload("etikett.png", "image/png", PNG));
            tags.forEach(tag -> form.append("tags", tag));

            APIResponse saved = context.request().post(url("/wines"),
                    RequestOptions.create().setMaxRedirects(0).setMultipart(form));
            assertThat(saved.status()).isEqualTo(302);

            page.navigate(url("/?search=barolo"));
            assertThat(page.locator("#vinlista").textContent()).contains("På gränsen");

            APIResponse response = context.request().get(url("/export/xlsx"));
            assertThat(response.status()).isEqualTo(200);
            Files.write(export, response.body());
        }

        try (BrowserContext context = loggedIn("pagransenimport")) {
            Page page = context.newPage();
            page.navigate(url("/import"));
            page.locator("#fil-input").setInputFiles(export);
            page.locator("#import-submit").click();
            page.waitForURL("**/import");
            page.locator("button:has-text(\"Importera\")").click();
            page.locator("text=Importerade som nya viner: 1").waitFor();
        }

        Wine original = winesOf("pagransen").getFirst();
        Wine imported = winesOf("pagransenimport").getFirst();
        assertThat(original.tastingNotes()).isEqualTo(texts.get("tastingNotes"));
        assertThat(original.tags()).containsExactlyElementsOf(tags);
        assertThat(imported.tags()).containsExactlyElementsOf(tags);
        assertThat(freeTexts(imported)).isEqualTo(freeTexts(original));
    }

    private static List<String> freeTexts(Wine wine) {
        return Stream.of(wine.region(), wine.subregion(), wine.grapes(), wine.purchaseReason(), wine.tastingNotes(),
                        wine.ownRating(), wine.systembolagetDescription(), wine.munskankarnaReview(), wine.otherReference())
                // Radslut kan bli ett enda tecken i kalkylfilen.
                .map(text -> text.replace("\r\n", "\n"))
                .toList();
    }

    /** Bindestrecksord av kinesiska tecken, alla olika: det som ger störst sökindex per tecken. */
    private static String distinctWords(int field, String start, int length) {
        StringBuilder text = new StringBuilder(start);
        for (int i = field * 100_000; text.length() < length; i += 2) {
            text.append(word(i)).append('-').append(word(i + 1)).append(' ');
        }
        return text.substring(0, length - 1) + "x";
    }

    private static String word(int n) {
        return String.valueOf(new char[] {(char) (0x4E00 + n / 2_000), (char) (0x4E00 + n % 2_000)});
    }

    /** Ett filnamn som ger en delrubrik över Tomcats standardgräns på 512 byte. */
    @Test
    void skaGodtaEnBildMedMycketLångtFilnamn() {
        try (BrowserContext context = loggedIn("langtfilnamn")) {
            Page page = context.newPage();
            page.navigate(url("/wines/nytt"));
            String csrf = page.locator("input[name=_csrf]").first().getAttribute("value");

            APIResponse response = context.request().post(url("/wines"), RequestOptions.create()
                    .setMaxRedirects(0)
                    .setMultipart(FormData.create()
                            .set("_csrf", csrf)
                            .set("name", "Långt filnamn")
                            .set("quantity", "1")
                            .set("bild", new FilePayload("a".repeat(600) + ".png", "image/png", PNG))));

            assertThat(response.status()).isEqualTo(302);
        }

        assertThat(winesOf("langtfilnamn")).hasSize(1);
    }

    private BrowserContext loggedIn(String username) {
        testAccounts.register(username, PASSWORD);
        BrowserContext context = browser.newContext();
        Page page = context.newPage();
        page.navigate(url("/login"));
        page.locator("input[name=username]").fill(username);
        page.locator("input[name=password]").fill(PASSWORD);
        page.locator("button[type=submit]").click();
        page.waitForURL(url("/"));
        page.close();
        return context;
    }

    private List<Wine> winesOf(String username) {
        return wineService.listWines(userRepository.findByUsername(username).orElseThrow().id());
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
