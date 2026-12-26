package com.example.winecellar.web;

import com.example.winecellar.support.TestAccounts;
import com.example.winecellar.application.WineChatAssistant;
import com.example.winecellar.support.SharedPostgres;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * @WebMvcTest/MockMvc kör inget JavaScript och kan inte verifiera att
 * väntefeedback-JS:en (WINE-49, chatt-lista.html/chatt.html) faktiskt syns
 * i en riktig webbläsare medan svaret väntas in - samma resonemang som
 * LabelScanFormIT (WINE-8). WineChatAssistant mockas (inte den riktiga
 * Anthropic-adaptern), precis som chatta-om-viner.feature använder
 * FakeWineChatAssistant.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
class ChattFormIT extends SharedPostgres {

    @LocalServerPort
    private int port;

    @MockitoBean
    private WineChatAssistant wineChatAssistant;

    @Autowired
    private TestAccounts testAccounts;

    private static final String TESTKONTO_ANVÄNDARNAMN = "chattFormTest";
    private static final String TESTKONTO_LÖSENORD = "testlösenord123";

    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startaBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stängBrowser() {
        browser.close();
        playwright.close();
    }

    /**
     * Samma mönster som LabelScanFormIT/WineListResponsiveIT (WINE-15):
     * inget hårdkodat konto kvar - registrerar ett riktigt testkonto,
     * idempotent mellan testmetoder i samma klassomgång.
     */
    @BeforeEach
    void säkerställTestkonto() {
        testAccounts.register(TESTKONTO_ANVÄNDARNAMN, TESTKONTO_LÖSENORD);
    }

    @Test
    void skaVisaVäntestatusMedanEnNyKonversationSkapas() {
        when(wineChatAssistant.reply(any(), any())).thenReturn(Optional.of("Ett vinförslag"));

        try (BrowserContext context = nyKontext()) {
            Page page = context.newPage();
            page.navigate("http://localhost:" + port + "/chatt");

            page.locator(".ny-konversation textarea[name=message]").fill("Vilket vin passar till fisk?");
            recordStatusOnSubmit(page, "ny-konversation-status", ".ny-konversation button[type=submit]");
            page.locator(".ny-konversation button[type=submit]").click();
            page.waitForURL(Pattern.compile(".*/chatt/\\d+"));

            assertRecordedWaitingStatus(page);
        }
    }

    @Test
    void skaVisaVäntestatusMedanSvarVäntasPåEttMeddelande() {
        when(wineChatAssistant.reply(any(), any()))
                .thenReturn(Optional.of("Första svaret"), Optional.of("Andra svaret"));

        try (BrowserContext context = nyKontext()) {
            Page page = context.newPage();
            page.navigate("http://localhost:" + port + "/chatt");
            page.locator(".ny-konversation textarea[name=message]").fill("Vilket vin passar till fisk?");
            page.locator(".ny-konversation button[type=submit]").click();
            page.waitForURL(Pattern.compile(".*/chatt/\\d+"));

            page.locator(".nytt-meddelande textarea[name=message]").fill("Några fler förslag?");
            recordStatusOnSubmit(page, "nytt-meddelande-status", ".nytt-meddelande button[type=submit]");
            page.locator(".nytt-meddelande button[type=submit]").click();
            // Samma adress före och efter, så vänta på det nya svaret i stället.
            page.getByText("Andra svaret").waitFor();

            assertRecordedWaitingStatus(page);
        }
    }

    @Test
    void skaVisaFleraTextraderPåSkildaYPositionerEfterMjukRadbrytningUtanBlankrad() {
        // Granskningsfynd (WINE-53, PR #38): en "soft break" (en enskild \n
        // som INTE är separerad av en blankrad - ett mycket troligt
        // LLM-svarsmönster, t.ex. ett vinförslag per rad utan
        // markdown-punktlista) renderas numera som en riktig <br>-tagg (se
        // ChatMarkdownRenderer). Det räcker inte att bara verifiera att
        // <br>-taggen finns i HTML-källan (se ChatMarkdownRendererTest) -
        // en förälders CSS (t.ex. ett white-space-läge som gör radbrytningar
        // osynliga) skulle fortfarande kunna klämma ihop raderna visuellt
        // utan att HTML-källan avslöjar det, samma klass av "grönt test,
        // trasig rendering"-fälla som Playwrights isVisible() gav flera
        // gånger i WINE-52 (se CLAUDE.md). Verifierar därför att tre rader
        // FAKTISKT hamnar på tre skilda Y-positioner i en riktig
        // webbläsare, inte bara att markupen ser rätt ut.
        when(wineChatAssistant.reply(any(), any()))
                .thenReturn(Optional.of("Rad ett\nRad tva\nRad tre"));

        try (BrowserContext context = nyKontext()) {
            Page page = context.newPage();
            page.navigate("http://localhost:" + port + "/chatt");
            page.locator(".ny-konversation textarea[name=message]").fill("Ge tre förslag, ett per rad");
            page.locator(".ny-konversation button[type=submit]").click();
            page.waitForURL(Pattern.compile(".*/chatt/\\d+"));

            // Range.getClientRects() ger en rektangel per BOXFRAGMENT (text
            // och <br> ger var sitt fragment på samma rad), inte en per
            // visuell rad - flera fragment på samma rad delar därför samma
            // Y-position (verifierat: [184, 184, 208, 208, 232] för tre
            // rader). distinct() ger radernas faktiska Y-positioner.
            List<Double> radernasYPositioner = läsRadernasYPositioner(page).stream().distinct().toList();

            assertThat(radernasYPositioner).hasSize(3);
            assertThat(radernasYPositioner.get(1)).isGreaterThan(radernasYPositioner.get(0));
            assertThat(radernasYPositioner.get(2)).isGreaterThan(radernasYPositioner.get(1));
        }
    }

    /**
     * `Element.getClientRects()` ger bara EN rektangel för ett block-element
     * som `<p>` (dess egen border box, oavsett hur många visuella rader
     * innehållet bryts över) - fel verktyg här. En `Range` som spänner över
     * elementets INNEHÅLL (textnoderna/`<br>`-elementen) ger däremot en
     * rektangel per visuell radbox, samma tekniken webbläsare själva
     * använder för att räkna ut var en textmarkering bryts av mot
     * skärmkanten - det avslöjar om en `<br>` faktiskt bröt raden visuellt
     * eller om webbläsarens white-space-läge klämde ihop den mot
     * föregående rad.
     */
    @SuppressWarnings("unchecked")
    private List<Double> läsRadernasYPositioner(Page page) {
        Object rader = page.locator(".meddelande-assistant .meddelande-innehall p").first()
                .evaluate("el => { " +
                        "const range = document.createRange(); " +
                        "range.selectNodeContents(el); " +
                        "return Array.from(range.getClientRects()).map(r => r.top); " +
                        "}");
        return ((List<Object>) rader).stream()
                .map(värde -> ((Number) värde).doubleValue())
                .toList();
    }

    /**
     * The status is set synchronously in the page's submit handler, just before
     * the page is left. Reading it from the test afterwards races with that
     * navigation, so the browser itself saves it at submit time. A listener on
     * window runs after the form's own handler.
     */
    private void recordStatusOnSubmit(Page page, String statusId, String buttonSelector) {
        page.evaluate("([statusId, buttonSelector]) => window.addEventListener('submit', () => "
                        + "sessionStorage.setItem('waitingStatus', JSON.stringify({"
                        + "text: document.getElementById(statusId).textContent,"
                        + "disabled: document.querySelector(buttonSelector).disabled})))",
                List.of(statusId, buttonSelector));
    }

    // Punkterna cyklar 1-2-3 (WINE-54, vantestatus.js), därav mönstret.
    @SuppressWarnings("unchecked")
    private void assertRecordedWaitingStatus(Page page) {
        Map<String, Object> status = (Map<String, Object>) page.evaluate(
                "() => JSON.parse(sessionStorage.getItem('waitingStatus'))");
        assertThat((String) status.get("text")).matches("Skickar meddelande, väntar på svar\\.{1,3}");
        assertThat(status.get("disabled")).isEqualTo(true);
    }

    /** WINE-12: formulärinloggning med session - se LabelScanFormIT. */
    private BrowserContext nyKontext() {
        BrowserContext context = browser.newContext();
        Page inloggningssida = context.newPage();
        inloggningssida.navigate("http://localhost:" + port + "/login");
        inloggningssida.locator("#username").fill(TESTKONTO_ANVÄNDARNAMN);
        inloggningssida.locator("#password").fill(TESTKONTO_LÖSENORD);
        inloggningssida.locator("button[type=submit]").click();
        inloggningssida.waitForLoadState();
        inloggningssida.close();
        return context;
    }
}
