package com.example.winecellar.web;

import com.example.winecellar.support.TestUsers;
import com.example.winecellar.application.DuplicateCheck;
import com.example.winecellar.application.ImportPreviewService;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import org.springframework.util.FileSystemUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testar bara webblagret: WineService/UserRepository är stubbade (via
 * ImportPreviewService, som är en riktig Spring-hanterad böna här -
 * bara dess beroende WineService mockas, precis som
 * `LabelScanFormIT`/`WineControllerTest`s val att mocka på olika nivåer
 * beroende på vad som testas, se de klassernas kommentarer). Bygger en
 * riktig, minimal xlsx-fil i minnet med POI istället för att checka in
 * en testfil - fyra rader: en utan namn (hoppas över), en som mockas
 * som fullständig dubblett, en som partiell, en ren.
 */
@WebMvcTest(ImportController.class)
@Import({SecurityConfig.class, ImportPreviewService.class})
class ImportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WineService wineService;

    @MockitoBean
    private com.example.winecellar.application.AuditLog auditLog;

    @MockitoBean
    private UserRepository userRepository;

    private static final UserId MIN_ANVÄNDARE_ID = new UserId(42L);

    // Redan sparade viner (med riktiga id:n) som "Barolo"/"Chianti"-raderna
    // i testfilen mockas matcha - avgörande att dessa har ett `id`, till
    // skillnad från de nytolkade kandidaterna (som WineRowParser aldrig
    // sätter id på) - annars blir `existing.id()` null och
    // `increaseQuantityBy`-verifieringarna nedan meningslösa.
    //
    // BAROLO_EXISTING_QUANTITY/BAROLO_ROW_QUANTITY speglar exakt WINE-28s
    // felrapport (2 befintliga + 2 importerade ska ge 4, inte 3) - se
    // skaOkaAntalVidFullständigDubblettMedStrategiÖkaAntal.
    private static final int BAROLO_EXISTING_QUANTITY = 2;
    private static final int BAROLO_ROW_QUANTITY = 2;
    private static final int CHIANTI_ROW_QUANTITY = 4;
    private static final int RIOJA_ROW_QUANTITY = 5;

    private static final Wine EXISTING_BAROLO = Wine.builder()
            .id(new Wine.WineId(101L)).owner(MIN_ANVÄNDARE_ID)
            .name("Barolo").producer("Pio Cesare").vintage(2018).quantity(BAROLO_EXISTING_QUANTITY)
            .build();

    private static final Wine EXISTING_CHIANTI = Wine.builder()
            .id(new Wine.WineId(102L)).owner(MIN_ANVÄNDARE_ID)
            .name("Chianti").producer("Antinori").vintage(2019).quantity(1)
            .build();

    @BeforeEach
    void stubbaInloggadAnvändare() {
        when(userRepository.findByUsername("testperson")).thenReturn(Optional.of(
                TestUsers.verifiedUser(MIN_ANVÄNDARE_ID, "testperson", "hash", Instant.now(), 0, false, false, Instant.now())));
    }

    private void stubbaDubblettkontroll() {
        when(wineService.checkForDuplicate(any(), eq(MIN_ANVÄNDARE_ID))).thenAnswer(invocation -> {
            Wine candidate = invocation.getArgument(0);
            return switch (candidate.name()) {
                case "Barolo" -> new DuplicateCheck.FullDuplicate(EXISTING_BAROLO);
                case "Chianti" -> new DuplicateCheck.PartialDuplicate(EXISTING_CHIANTI);
                default -> new DuplicateCheck.NoDuplicate();
            };
        });
    }

    /** Kör torrkörningen (POST /import) och returnerar sessionen så commit-steget kan återanvända den. */
    private MockHttpSession körTorrkörning(MockMultipartFile... bilder) throws Exception {
        return körTorrkörning(new MockHttpSession(), bilder);
    }

    /**
     * Samma sak, men i en REDAN existerande session - används för att
     * verifiera att en andra torrkörning i samma session städar bort den
     * första, ej committerade temp-mappen (WINE-27) istället för att bara
     * skriva över sökvägen i sessionen och lämna den övergiven på disk.
     */
    private MockHttpSession körTorrkörning(MockHttpSession session, MockMultipartFile... bilder) throws Exception {
        byte[] xlsx = enkelXlsxMedFyraRader();
        MockMultipartFile fil = new MockMultipartFile("fil", "vinlista.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

        MockMultipartHttpServletRequestBuilder builder = multipart("/import").file(fil);
        for (MockMultipartFile bild : bilder) {
            builder = builder.file(bild);
        }

        MvcResult result = mockMvc.perform(builder.session(session).with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession();
    }

    @Test
    void skaVisaFormulärUtanInloggningsfriKrasch() throws Exception {
        mockMvc.perform(get("/import")
                        .with(user("testperson")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Importera vinlista")));
    }

    @Test
    void skaNekaFormuläretUtanInloggning() throws Exception {
        mockMvc.perform(get("/import"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void skaVisaRättSammanfattningOchAldrigSparaNågot() throws Exception {
        stubbaDubblettkontroll();

        byte[] xlsx = enkelXlsxMedFyraRader();
        MockMultipartFile fil = new MockMultipartFile("fil", "vinlista.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

        mockMvc.perform(multipart("/import").file(fil).with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rader totalt")))
                .andExpect(content().string(containsString("Rad 2: Vinet är en fullständig dubblett till ett befintligt vin")))
                .andExpect(content().string(containsString("Rad 3: Vinet är en möjlig dubblett till ett befintligt vin")))
                .andExpect(content().string(containsString("Rad 5: Vinet måste ha ett namn")));

        verify(wineService, never()).save(any());
    }

    @Test
    void skaVisaDetaljeratFelFörInternDubblettIFilen() throws Exception {
        stubbaDubblettkontroll();

        byte[] xlsx = xlsxMedInternDubblett();
        MockMultipartFile fil = new MockMultipartFile("fil", "vinlista.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);

        MvcResult result = mockMvc.perform(multipart("/import").file(fil).with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rad 2: Vinet är en dublett av ett annat vin (rad 3)")))
                .andExpect(content().string(containsString("Rad 3: Vinet är en dublett av ett annat vin (rad 2)")))
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession();

        mockMvc.perform(post("/import/commit")
                        .session(session)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        verify(wineService, never()).save(any());
        verify(wineService, never()).increaseQuantityBy(any(), any(), anyInt());
    }

    /**
     * WINE-27: en andra torrkörning i samma session (t.ex. användaren
     * laddade upp fel fil och försöker igen, utan att committa den första)
     * ska städa bort den första temp-mappen, inte bara skriva över
     * sökvägen i sessionen och lämna mappen övergiven på disk för alltid.
     */
    @Test
    void skaStädaBortTidigareOkommitteradTempMappVidNyTorrkörning() throws Exception {
        stubbaDubblettkontroll();
        MockHttpSession session = körTorrkörning();
        String förstaSökvägen = (String) session.getAttribute(ImportController.SESSION_KEY_PENDING_IMPORT_PATH);
        assertThat(Files.exists(Path.of(förstaSökvägen))).isTrue();

        körTorrkörning(session);

        String andraSökvägen = (String) session.getAttribute(ImportController.SESSION_KEY_PENDING_IMPORT_PATH);
        assertThat(andraSökvägen).isNotEqualTo(förstaSökvägen);
        assertThat(Files.exists(Path.of(förstaSökvägen))).isFalse();
    }

    @Test
    void skaBaraSkrivaBildfilerInutiBildmappen() throws Exception {
        stubbaDubblettkontroll();

        MockHttpSession session = körTorrkörning(
                bildfil(".."), bildfil("."), bildfil("/"), bildfil("../../utanfor.jpg"), bildfil("mapp/vanlig.jpg"));

        Path tempDir = Path.of((String) session.getAttribute(ImportController.SESSION_KEY_PENDING_IMPORT_PATH));
        try (var filer = Files.walk(tempDir)) {
            assertThat(filer.filter(Files::isRegularFile)
                    .map(fil -> tempDir.relativize(fil).toString().replace('\\', '/')))
                    .containsExactlyInAnyOrder("data.xlsx", "bilder/utanfor.jpg", "bilder/vanlig.jpg");
        }
    }

    private static MockMultipartFile bildfil(String filnamn) {
        return new MockMultipartFile("bilder", filnamn, "image/jpeg", new byte[] {1, 2, 3});
    }

    /**
     * WINE-38: dubbletter betraktas som importeringsfel och sparas inte.
     * Bara den rena "Rioja"-raden sparas; Barolo (fullständig dubblett) och
     * Chianti (möjlig dubblett) hoppas över.
     */
    @Test
    void skaBaraSparaRenaRaderVidCommit() throws Exception {
        stubbaDubblettkontroll();
        MockHttpSession session = körTorrkörning();

        mockMvc.perform(post("/import/commit")
                        .session(session)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/import"));

        verify(wineService, never()).increaseQuantityBy(any(), any(), anyInt());
        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService).save(captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Rioja");
    }

    @Test
    void skaKopplaBildTillNyttVinEnligtNamnkonventionen() throws Exception {
        stubbaDubblettkontroll();
        MockMultipartFile bild = new MockMultipartFile(
                "bilder", "Muga_Rioja_2020.jpg", "image/jpeg", new byte[] {9, 9, 9});
        MockHttpSession session = körTorrkörning(bild);

        mockMvc.perform(post("/import/commit")
                        .session(session)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService).save(captor.capture());
        Wine saved = captor.getValue();
        assertThat(saved.name()).isEqualTo("Rioja");
        assertThat(saved.image()).isEqualTo(new byte[] {9, 9, 9});
        assertThat(saved.imageMimeType()).isEqualTo("image/jpeg");
    }

    /**
     * WINE-35: en rad med känd identitet (producent+namn+årgång) ska INTE
     * kopplas till en bildfil som bara heter namnet, även om en sådan fil
     * råkar finnas i bildmappen (t.ex. kvarglömd från den äldre, namn-bara
     * konventionen) - verifierar fixen genom HELA importflödet, inte bara
     * isolerat mot ImageMatcher i ett enhetstest.
     */
    @Test
    void skaInteKopplaNamnBaraBildTillNyttVinMedKändIdentitet() throws Exception {
        stubbaDubblettkontroll();
        MockMultipartFile bild = new MockMultipartFile(
                "bilder", "Rioja.jpg", "image/jpeg", new byte[] {9, 9, 9});
        MockHttpSession session = körTorrkörning(bild);

        mockMvc.perform(post("/import/commit")
                        .session(session)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService).save(captor.capture());
        Wine saved = captor.getValue();
        assertThat(saved.name()).isEqualTo("Rioja");
        assertThat(saved.image()).isNull();
        assertThat(saved.imageMimeType()).isNull();
    }

    @Test
    void skaKopplaBildTillNyttVinMedPartiellIdentitet() throws Exception {
        stubbaDubblettkontroll();
        byte[] xlsx = xlsxMedEnRadUtanÅrgång();
        MockMultipartFile fil = new MockMultipartFile("fil", "vinlista.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);
        MockMultipartFile bild = new MockMultipartFile(
                "bilder", "Muga_Rioja.jpg", "image/jpeg", new byte[] {8, 8, 8});

        MvcResult result = mockMvc.perform(multipart("/import").file(fil).file(bild)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession();

        mockMvc.perform(post("/import/commit")
                        .session(session)
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService).save(captor.capture());
        Wine saved = captor.getValue();
        assertThat(saved.name()).isEqualTo("Rioja");
        assertThat(saved.producer()).isEqualTo("Muga");
        assertThat(saved.vintage()).isNull();
        assertThat(saved.image()).isEqualTo(new byte[] {8, 8, 8});
        assertThat(saved.imageMimeType()).isEqualTo("image/jpeg");
    }

    /**
     * WINE-73: en bildmapp med undermappar kan innehålla flera filer med samma
     * filnamn. Det räknas som tvetydigt (samma regel som för "Barolo.jpg" +
     * "Barolo.png"): vinet får ingen bild, även om filerna är identiska.
     */
    @Test
    void skaSparaVinetUtanBildNärTvåFilerHarSammaNamn() throws Exception {
        List<Wine> sparade = importeraBaroloOchRioja(
                bildfil("sub1/Barolo.jpg"), bildfil("sub2/Barolo.jpg"));

        assertThat(vinMedNamn(sparade, "Barolo").image()).isNull();
        assertThat(vinMedNamn(sparade, "Barolo").imageMimeType()).isNull();
    }

    @Test
    void skaSparaVinetUtanBildNärTreFilerHarSammaNamn() throws Exception {
        List<Wine> sparade = importeraBaroloOchRioja(
                bildfil("sub1/Barolo.jpg"), bildfil("sub2/Barolo.jpg"), bildfil("sub3/Barolo.jpg"));

        assertThat(vinMedNamn(sparade, "Barolo").image()).isNull();
    }

    @Test
    void skaBehållaTvetydighetenNärDubblaNamnBlandasMedEnAnnanÄndelse() throws Exception {
        List<Wine> sparade = importeraBaroloOchRioja(
                bildfil("sub1/Barolo.jpg"), bildfil("sub2/Barolo.jpg"), bildfil("Barolo.png"));

        assertThat(vinMedNamn(sparade, "Barolo").image()).isNull();
    }

    @Test
    void skaGeÖvrigaVinerSinaBilderTrotsDubblaNamn() throws Exception {
        List<Wine> sparade = importeraBaroloOchRioja(
                bildfil("sub1/Barolo.jpg"), bildfil("sub2/Barolo.jpg"), bildfil("sub2/Muga_Rioja_2020.jpg"));

        assertThat(vinMedNamn(sparade, "Barolo").image()).isNull();
        assertThat(vinMedNamn(sparade, "Rioja").image()).isEqualTo(new byte[] {1, 2, 3});
    }

    @Test
    void skaVisaIFörhandsvisningenVarförEnForLångRadHoppasÖver() throws Exception {
        when(wineService.checkForDuplicate(any(), eq(MIN_ANVÄNDARE_ID)))
                .thenReturn(new DuplicateCheck.NoDuplicate());
        MockMultipartFile fil;
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "x".repeat(256), "", "Rött", 0, 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            fil = new MockMultipartFile("fil", "vinlista.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }

        mockMvc.perform(multipart("/import").file(fil).with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rad 2: namn är längre än 255 tecken")));
    }

    @Test
    void skaHoppaÖverRadMedOgiltigtInköpsdatumOchImporteraÖvriga() throws Exception {
        when(wineService.checkForDuplicate(any(), eq(MIN_ANVÄNDARE_ID)))
                .thenReturn(new DuplicateCheck.NoDuplicate());
        MockMultipartFile fil;
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "Barolo", "", "Rött", 0, 1);
            sheet.getRow(1).createCell(8).setCellValue(20240315);
            skrivRad(sheet, 2, "Rioja", "Muga", "Rött", 2020, 1);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            fil = new MockMultipartFile("fil", "vinlista.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }

        MvcResult result = mockMvc.perform(multipart("/import").file(fil).with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Rad 2: inköpsdatumet är inte ett datum - formatera cellen som datum")))
                .andReturn();
        mockMvc.perform(post("/import/commit")
                        .session((MockHttpSession) result.getRequest().getSession())
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService).save(captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("Rioja");
    }

    @Test
    void skaBeOmNyUppladdningNärDenMellanlagradeFilenÄrBorta() throws Exception {
        stubbaDubblettkontroll();
        MockHttpSession session = körTorrkörning();
        FileSystemUtils.deleteRecursively(
                Path.of((String) session.getAttribute(ImportController.SESSION_KEY_PENDING_IMPORT_PATH)));

        mockMvc.perform(post("/import/commit").session(session).with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/import"))
                .andExpect(flash().attribute("error",
                        "Ingen påbörjad import hittades - ladda upp filen igen."));

        assertThat(session.getAttribute(ImportController.SESSION_KEY_PENDING_IMPORT_PATH)).isNull();
        verify(wineService, never()).save(any());
    }

    @Test
    void skaHoppaÖverEnBildMedForLångtFilnamn() throws Exception {
        List<Wine> sparade = importeraBaroloOchRioja(
                bildfil("a".repeat(300) + ".jpg"), bildfil("Muga_Rioja_2020.jpg"));

        assertThat(vinMedNamn(sparade, "Rioja").image()).isEqualTo(new byte[] {1, 2, 3});
    }

    /** Torrkör och committar en fil med två nya viner: "Barolo" (bara namn) och "Rioja". */
    private List<Wine> importeraBaroloOchRioja(MockMultipartFile... bilder) throws Exception {
        when(wineService.checkForDuplicate(any(), eq(MIN_ANVÄNDARE_ID)))
                .thenReturn(new DuplicateCheck.NoDuplicate());
        MockMultipartFile fil = new MockMultipartFile("fil", "vinlista.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxMedBaroloOchRioja());
        MockMultipartHttpServletRequestBuilder builder = multipart("/import").file(fil);
        for (MockMultipartFile bild : bilder) {
            builder = builder.file(bild);
        }
        MvcResult result = mockMvc.perform(builder.with(user("testperson")).with(csrf()))
                .andExpect(status().isOk())
                .andReturn();

        mockMvc.perform(post("/import/commit")
                        .session((MockHttpSession) result.getRequest().getSession())
                        .with(user("testperson")).with(csrf()))
                .andExpect(status().is3xxRedirection());

        ArgumentCaptor<Wine> captor = ArgumentCaptor.forClass(Wine.class);
        verify(wineService, times(2)).save(captor.capture());
        return captor.getAllValues();
    }

    private static Wine vinMedNamn(List<Wine> viner, String namn) {
        return viner.stream().filter(vin -> vin.name().equals(namn)).findFirst().orElseThrow();
    }

    private byte[] xlsxMedBaroloOchRioja() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "Barolo", "", "Rött", 0, 1);
            skrivRad(sheet, 2, "Rioja", "Muga", "Rött", 2020, 1);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    /**
     * Fyra rader, samma kolumnlayout som `WineRowParser`/README:s
     * Datamodell-avsnitt (A=vintyp ... G=namn, H=årgång ... K=antal):
     * "Barolo" (fullständig identitet, mockas som fullständig dubblett),
     * "Chianti" (mockas som partiell dubblett), "Rioja" (ren, ny), och
     * en rad helt utan namn (hoppas över av WineRowParser självt).
     * Antal är obligatoriskt sedan ADR 0016 - varje riktig rad måste
     * alltså ha en ifylld antal-cell, annars hoppas den också över.
     */
    private byte[] enkelXlsxMedFyraRader() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "Barolo", "Pio Cesare", "Rött", 2018, BAROLO_ROW_QUANTITY);
            skrivRad(sheet, 2, "Chianti", "Antinori", "Rött", 2019, CHIANTI_ROW_QUANTITY);
            skrivRad(sheet, 3, "Rioja", "Muga", "Rött", 2020, RIOJA_ROW_QUANTITY);
            Row utanNamn = sheet.createRow(4);
            utanNamn.createCell(5).setCellValue("Okänd producent utan namn");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private byte[] xlsxMedEnRadUtanÅrgång() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "Rioja", "Muga", "Rött", 0, RIOJA_ROW_QUANTITY);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private byte[] xlsxMedInternDubblett() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Vin");
            skrivRad(sheet, 0, "Rubrik", "", "", 0, 0);
            skrivRad(sheet, 1, "Dublett", "Samma Producent", "Rött", 2020, 1);
            skrivRad(sheet, 2, "Dublett", "Samma Producent", "Rött", 2020, 1);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private void skrivRad(Sheet sheet, int rowNum, String name, String producer, String wineType, int vintage, int quantity) {
        Row row = sheet.createRow(rowNum);
        row.createCell(0).setCellValue(wineType);
        row.createCell(5).setCellValue(producer);
        row.createCell(6).setCellValue(name);
        if (vintage > 0) {
            row.createCell(7).setCellValue(vintage);
        }
        if (quantity > 0) {
            row.createCell(10).setCellValue(quantity);
        }
    }
}
