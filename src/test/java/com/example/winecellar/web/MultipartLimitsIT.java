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
import java.util.List;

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
