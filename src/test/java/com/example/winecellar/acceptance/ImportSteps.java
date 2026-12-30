package com.example.winecellar.acceptance;

import com.example.winecellar.application.ImportPreview;
import com.example.winecellar.application.ImportPreviewService;
import com.example.winecellar.application.RowIssue;
import com.example.winecellar.infrastructure.excel.WineRowParser;
import com.example.winecellar.infrastructure.excel.WineRowWriter;
import com.example.winecellar.support.TestAccounts;
import com.example.winecellar.application.RowCandidate;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.sv.Givet;
import io.cucumber.java.sv.När;
import io.cucumber.java.sv.Så;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WINE-38: Cucumber-scenarier för importfel, mot applikationslagret
 * (ImportPreviewService). WINE-79: datumscenarierna tolkar dessutom en riktig
 * POI-rad med WineRowParser före förhandsgranskningen. Körs mot Spring-hanterade
 * bönor och en riktig Postgres via Testcontainers, samma mönster som PersistenceSteps.
 */
public class ImportSteps {

    @Autowired
    private WineService wineService;

    @Autowired
    private ImportPreviewService importPreviewService;

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserRepository userRepository;

    private static final String TESTKONTO_ANVÄNDARNAMN = "importStepsTest";
    private static final String TESTKONTO_LÖSENORD = "testlösenord123";

    private UserId ägare;
    private ImportPreview senastePreview;
    private List<RowCandidate> parsedRows;

    /**
     * `order = 2` - efter att PersistenceSteps har raderat viner
     * ({@code order = -1}) och RegistrationSteps har raderat users
     * ({@code order = 0}) registrerat sitt testkonto ({@code order = 1}).
     */
    @Before(order = 2)
    public void registreraTestkonto() {
        testAccounts.register(TESTKONTO_ANVÄNDARNAMN, TESTKONTO_LÖSENORD);
        ägare = userRepository.findByUsername(TESTKONTO_ANVÄNDARNAMN).orElseThrow().id();
    }

    @Givet("att vinet {string} med producent {string} och årgång {int} finns med {int} flaskor i källaren")
    public void attVinetMedProducentOchÅrgångFinnsMedFlaskorIKällaren(
            String name, String producer, int vintage, int bottles) {
        wineService.save(Wine.builder()
                .name(name).producer(producer).vintage(vintage).quantity(bottles)
                .owner(ägare)
                .build());
    }

    @När("jag förhandsgranskar en importfil med följande rader")
    public void jagFörhandsgranskarEnImportfilMedFöljandeRader(DataTable table) {
        List<Map<String, String>> rader = table.asMaps();
        List<RowCandidate> candidates = new ArrayList<>();
        for (Map<String, String> rad : rader) {
            int rowNumber = Integer.parseInt(rad.get("rad"));
            String name = rad.get("namn");
            String producer = rad.get("producent");
            String vintageStr = rad.get("årgång");
            Integer vintage = vintageStr == null || vintageStr.isBlank() ? null : Integer.parseInt(vintageStr);

            Wine.Builder builder = Wine.builder().name(name).quantity(1);
            if (producer != null && !producer.isBlank()) {
                builder.producer(producer);
            }
            if (vintage != null) {
                builder.vintage(vintage);
            }
            candidates.add(new RowCandidate(rowNumber, builder.build()));
        }
        senastePreview = importPreviewService.preview(candidates, List.of(), ägare);
    }

    @Så("ska rad {int} rapporteras som en fullständig dubblett till ett befintligt vin")
    public void skaRadRapporterasSomEnFullständigDubblettTillEttBefintligtVin(int rowNumber) {
        assertThat(senastePreview.issues()).anySatisfy(issue -> {
            assertThat(issue.rowNumber()).isEqualTo(rowNumber);
            assertThat(issue.message()).contains("fullständig dubblett");
        });
    }

    @Så("ska rad {int} rapporteras som en möjlig dubblett till ett befintligt vin")
    public void skaRadRapporterasSomEnMöjligDubblettTillEttBefintligtVin(int rowNumber) {
        assertThat(senastePreview.issues()).anySatisfy(issue -> {
            assertThat(issue.rowNumber()).isEqualTo(rowNumber);
            assertThat(issue.message()).contains("möjlig dubblett");
        });
    }

    @Så("antalet nya viner i förhandsgranskningen ska vara {int}")
    public void antaletNyaVinerIFörhandsgranskningenSkaVara(int count) {
        assertThat(senastePreview.clean()).isEqualTo(count);
    }

    @När("jag förhandsgranskar en importfil med det oformaterade talet {int} som inköpsdatum")
    public void jagFörhandsgranskarEttOformateratTal(int value) throws IOException {
        previewRow((workbook, cell) -> cell.setCellValue(value));
    }

    @När("jag förhandsgranskar en importfil med det datumformaterade talet {int} som inköpsdatum")
    public void jagFörhandsgranskarEttDatumformateratTal(int value) throws IOException {
        previewRow((workbook, cell) -> {
            cell.setCellValue(value);
            cell.setCellStyle(dateStyle(workbook));
        });
    }

    @När("jag förhandsgranskar en importfil med talet {int} i en inköpsdatumcell med klockslagsformatet {string}")
    public void jagFörhandsgranskarEttKlockslagsformateratTal(int value, String format) throws IOException {
        previewRow((workbook, cell) -> {
            cell.setCellValue(value);
            CellStyle style = workbook.createCellStyle();
            style.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat(format));
            cell.setCellStyle(style);
        });
    }

    @När("jag förhandsgranskar en importfil med datumet {string} i en datumformaterad inköpsdatumcell")
    public void jagFörhandsgranskarEttDatum(String date) throws IOException {
        previewRow((workbook, cell) -> {
            cell.setCellValue(LocalDate.parse(date));
            cell.setCellStyle(dateStyle(workbook));
        });
    }

    @När("jag förhandsgranskar en importfil med texten {string} i en oformaterad inköpsdatumcell")
    public void jagFörhandsgranskarTextIEnOformateradCell(String text) throws IOException {
        previewRow((workbook, cell) -> cell.setCellValue(text));
    }

    @När("jag förhandsgranskar en importfil med texten {string} i en datumformaterad inköpsdatumcell")
    public void jagFörhandsgranskarTextIEnDatumformateradCell(String text) throws IOException {
        previewRow((workbook, cell) -> {
            cell.setCellValue(text);
            cell.setCellStyle(dateStyle(workbook));
        });
    }

    @När("jag förhandsgranskar en importfil med en tom inköpsdatumcell")
    public void jagFörhandsgranskarEnTomDatumcell() throws IOException {
        previewRow((workbook, cell) -> cell.setBlank());
    }

    @När("jag förhandsgranskar en export av ett vin med inköpsdatumet {string}")
    public void jagFörhandsgranskarEnExport(String date) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Row row = workbook.createSheet(WineRowWriter.SHEET_NAME).createRow(1);
            Wine wine = Wine.builder().name("Barolo").quantity(1).purchaseDate(LocalDate.parse(date)).build();
            new WineRowWriter().write(wine, row, dateStyle(workbook));
            preview(row);
        }
    }

    @Så("ska rad {int} rapporteras med att inköpsdatumet inte är ett datum")
    public void skaRadRapporterasMedAttInköpsdatumetInteÄrEttDatum(int rowNumber) {
        assertThat(senastePreview.issues()).containsExactly(new RowIssue(rowNumber, "Rad " + rowNumber
                + ": inköpsdatumet är inte ett datum - formatera cellen som datum och skriv in datumet igen,"
                + " eller lämna cellen tom"));
    }

    @Så("ska rad {int} rapporteras med att inköpsdatumet inte är ett giltigt datum")
    public void skaRadRapporterasMedAttInköpsdatumetInteÄrGiltigt(int rowNumber) {
        assertThat(senastePreview.issues()).containsExactly(new RowIssue(rowNumber, "Rad " + rowNumber
                + ": inköpsdatumet är inget giltigt datum - skriv in ett datum mellan 1900-01-01 och 9999-12-31"));
    }

    @Så("ska vinet kunna sparas med inköpsdatumet {string}")
    public void skaVinetKunnaSparasMedInköpsdatumet(String date) {
        assertThat(saveParsedWine().purchaseDate()).isEqualTo(LocalDate.parse(date));
    }

    @Så("ska vinet kunna sparas utan inköpsdatum")
    public void skaVinetKunnaSparasUtanInköpsdatum() {
        assertThat(saveParsedWine().purchaseDate()).isNull();
    }

    /** Sparar den tolkade raden och läser tillbaka den ur databasen. */
    private Wine saveParsedWine() {
        assertThat(parsedRows).hasSize(1);
        wineService.save(parsedRows.getFirst().wine().toBuilder().owner(ägare).build());
        List<Wine> saved = wineService.listWines(ägare);
        assertThat(saved).hasSize(1);
        return saved.getFirst();
    }

    private void previewRow(BiConsumer<XSSFWorkbook, Cell> dateCell) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Row row = workbook.createSheet(WineRowWriter.SHEET_NAME).createRow(1);
            row.createCell(6).setCellValue("Barolo");
            row.createCell(10).setCellValue(1);
            dateCell.accept(workbook, row.createCell(8));
            preview(row);
        }
    }

    /** Samma uppdelning som ImportController: ett radfel blir ett RowIssue, annars en kandidat. */
    private void preview(Row row) {
        parsedRows = new ArrayList<>();
        List<RowIssue> issues = new ArrayList<>();
        try {
            parsedRows.add(new RowCandidate(2, new WineRowParser().parse(row)));
        } catch (IllegalArgumentException e) {
            issues.add(new RowIssue(2, e.getMessage()));
        }
        senastePreview = importPreviewService.preview(parsedRows, issues, ägare);
    }

    private static CellStyle dateStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
        return style;
    }
}
