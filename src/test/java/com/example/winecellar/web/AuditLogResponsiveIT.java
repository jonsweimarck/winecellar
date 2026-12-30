package com.example.winecellar.web;

import com.example.winecellar.application.AuditLogRepository;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.domain.AuditEvent;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Loggsidan (WINE-60) på smal och bred skärm: allt ryms utan att sidan scrollar i sidled. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuditLogResponsiveIT extends SharedPostgres {

    private static final String ADMIN = "loggadmin";
    private static final String PASSWORD = "ettLösenord123";

    private static Playwright playwright;
    private static Browser browser;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void seed() {
        testAccounts.register(ADMIN, PASSWORD);
        userRepository.save(userRepository.findByUsername(ADMIN).orElseThrow().withAdmin(true));
        jdbcTemplate.update("delete from audit_events");
        auditLogRepository.add(new AuditEvent("en.mycket.lang.anvandaradress@ett-langt-domannamn.example.com",
                AuditEvent.Action.SEARCH, "search=barolo&wineType=RED&country=" + "Italien".repeat(12),
                AuditEvent.Outcome.SUCCESS, Instant.parse("2026-12-29T14:30:00Z")));
        auditLogRepository.add(new AuditEvent("anna@example.com", AuditEvent.Action.LOGIN, null,
                AuditEvent.Outcome.SUCCESS, Instant.parse("2026-12-29T14:00:00Z")));
    }

    @Test
    void skaRymmasPåEnSmalMobilskärm() {
        assertFits(new Browser.NewContextOptions().setViewportSize(360, 640).setIsMobile(true).setHasTouch(true),
                "smal");
    }

    @Test
    void skaRymmasPåEnBredSkärm() {
        assertFits(new Browser.NewContextOptions().setViewportSize(1280, 800), "bred");
    }

    private void assertFits(Browser.NewContextOptions options, String name) {
        try (BrowserContext context = browser.newContext(options)) {
            Page page = context.newPage();
            page.navigate("http://localhost:" + port + "/login");
            page.fill("input[name=username]", ADMIN);
            page.fill("input[name=password]", PASSWORD);
            page.click("button[type=submit]");
            page.waitForURL("http://localhost:" + port + "/");
            jdbcTemplate.update("delete from audit_events where username = ?", ADMIN);
            page.navigate("http://localhost:" + port + "/admin/logg");
            page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target", "auditlogg-" + name + ".png"))
                    .setFullPage(true));

            assertThat(((Number) page.evaluate("document.documentElement.scrollWidth")).intValue())
                    .isLessThanOrEqualTo(((Number) page.evaluate("document.documentElement.clientWidth")).intValue());
            assertThat(page.locator(".logg td.mer-info").first().isVisible()).isTrue();
            // Korta värden ska stå på en rad, inte klyvas mitt i ordet.
            assertThat((Boolean) page.evaluate("() => Array.from(document.querySelectorAll('.logg td.handelse, .logg td.utfall'))"
                    + ".every(td => { const range = document.createRange(); range.selectNodeContents(td); "
                    + "return new Set(Array.from(range.getClientRects(), r => Math.round(r.top))).size === 1; })"))
                    .isTrue();
            // Cellerna får inte klippas av kortets overflow: hidden.
            assertThat((Boolean) page.evaluate("() => Array.from(document.querySelectorAll('.logg td'))"
                    + ".every(td => { const r = td.getBoundingClientRect(); "
                    + "return r.right <= document.querySelector('.kort').getBoundingClientRect().right + 1; })"))
                    .isTrue();
        }
    }
}
