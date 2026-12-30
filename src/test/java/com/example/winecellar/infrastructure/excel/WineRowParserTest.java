package com.example.winecellar.infrastructure.excel;

import com.example.winecellar.domain.Rating;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.domain.WineType;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Testar rad->Wine-mappningen direkt mot i-minnet-konstruerade POI-rader,
 * inte mot den riktiga Vinlista.xlsx (som inte checkas in i repot - den
 * innehåller en riktig persons vinsamling). Fokus på de knepiga delarna:
 * rubbig indata (dubbla mellanslag i betygsetiketter, prisceller med
 * extra text).
 */
class WineRowParserTest {

    private final WineRowParser parser = new WineRowParser();

    @Test
    void skaMappaEnFullständigRadKorrekt() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 0, "Rött");
        writeCell(row, 1, "Italien");
        writeCell(row, 2, "Sicilien");
        writeCell(row, 3, "Terre Siciliane");
        writeCell(row, 4, "85% nerello mascalese, 15% övriga druvor");
        writeCell(row, 5, "Eduardo Torres Acosta");
        writeCell(row, 6, "Versante Nord");
        writeCell(row, 7, 2022);
        writeCell(row, 8, DateUtil.getExcelDate(LocalDate.of(2024, 3, 15)));
        formatAsDate(row.getCell(8));
        writeCell(row, 9, 260);
        writeCell(row, 10, 3);
        writeCell(row, 11, "Favorit, \"Present, jul\"");
        writeCell(row, 12, "Prisvärt enligt munskänkarna");
        writeCell(row, 13, "Ljusröd, doft av jordgubbe.");
        writeCell(row, 14, "16 (15 - 17,5 Högklassigt vin)");
        writeCell(row, 15, "9363301");
        writeCell(row, 16, "Nyanserad, kryddig smak.");
        writeCell(row, 17, "Mer än prisvärt\n\nNågot återhållen doft.");
        writeCell(row, 18, "14,5 (12 - 14,5 Bra till mycket bra vin)");
        writeCell(row, 19, 4.0999999999999996);
        writeCell(row, 20, "https://example.com/vin");
        writeCell(row, 21, "Låda 2");

        Wine wine = parser.parse(row);

        assertThat(wine.wineType()).isEqualTo(WineType.RED);
        assertThat(wine.country()).isEqualTo("Italien");
        assertThat(wine.region()).isEqualTo("Sicilien");
        assertThat(wine.subregion()).isEqualTo("Terre Siciliane");
        assertThat(wine.grapes()).isEqualTo("85% nerello mascalese, 15% övriga druvor");
        assertThat(wine.producer()).isEqualTo("Eduardo Torres Acosta");
        assertThat(wine.name()).isEqualTo("Versante Nord");
        assertThat(wine.vintage()).isEqualTo(2022);
        assertThat(wine.purchaseDate()).isEqualTo(LocalDate.of(2024, 3, 15));
        assertThat(wine.price()).isEqualByComparingTo("260.00");
        assertThat(wine.quantity()).isEqualTo(3);
        assertThat(wine.tags()).containsExactlyInAnyOrder("Favorit", "Present, jul");
        assertThat(wine.purchaseReason()).isEqualTo("Prisvärt enligt munskänkarna");
        assertThat(wine.tastingNotes()).isEqualTo("Ljusröd, doft av jordgubbe.");
        assertThat(wine.ownRating()).isEqualTo("16 (15 - 17,5 Högklassigt vin)");
        assertThat(wine.systembolagetProductNumber()).isEqualTo("9363301");
        assertThat(wine.systembolagetDescription()).isEqualTo("Nyanserad, kryddig smak.");
        assertThat(wine.munskankarnaReview()).isEqualTo("Mer än prisvärt\n\nNågot återhållen doft.");
        assertThat(wine.munskankarnaRating()).isEqualTo(Rating.R14_5);
        assertThat(wine.vivinoRating()).isEqualByComparingTo("4.1");
        assertThat(wine.otherReference()).isEqualTo("https://example.com/vin");
        assertThat(wine.location()).isEqualTo("Låda 2");
    }

    @Test
    void skaTolkaOrangeSomVintyp() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 0, "Orange");
        writeCell(row, 6, "Skinnkontakt");
        writeCell(row, 10, 1);

        assertThat(parser.parse(row).wineType()).isEqualTo(WineType.ORANGE);
    }

    @Test
    void skaHoppaÖverRadSomSaknarNamn() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 0, "Rött");
        writeCell(row, 1, "Frankrike");
        writeCell(row, 5, "Domaine Fond Moiroux");
        writeCell(row, 10, 3);
        // Ingen namn-cell (kolumn 6) - motsvarar en ofullständig utkastrad i kalkylen.

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(WineRowParser.RowMissingRequiredFieldsException.class)
                .hasMessage("Rad 2: Vinet måste ha ett namn");
    }

    @Test
    void skaHoppaÖverRadSomSaknarAntal() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 6, "Anteckning om ett vin");
        // Ingen antal-cell (kolumn 10) - antal är obligatoriskt sedan ADR 0016,
        // precis som namnet.

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(WineRowParser.RowMissingRequiredFieldsException.class)
                .hasMessage("Rad 2: Vinet måste ha antal flaskor angivet");
    }

    @Test
    void skaHoppaÖverRadSomSaknarBådeNamnOchAntal() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 0, "Rött");
        writeCell(row, 1, "Frankrike");
        writeCell(row, 5, "Domaine Fond Moiroux");
        // Varken namn-cell (kolumn 6) eller antal-cell (kolumn 10) är ifylld.

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(WineRowParser.RowMissingRequiredFieldsException.class)
                .hasMessage("Rad 2: Vinet måste ha ett namn och antal flaskor angivet");
    }

    @Test
    void skaKastaTydligtFelOmÅrgångInteKanTolkasSomTal() {
        Row row = minimalRow();
        writeCell(row, 7, "okänt");

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Rad 2: kunde inte tolka årgång ur \"okänt\"");
    }

    @Test
    void skaKastaTydligtFelOmAntalInteKanTolkasSomTal() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 6, "Ett vin");
        writeCell(row, 10, "flera");

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Rad 2: kunde inte tolka antal flaskor ur \"flera\"");
    }

    @Test
    void skaTillåtaRadMedBaraNamnOchAntalIfyllt() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 6, "Anteckning om ett vin");
        writeCell(row, 10, 1);
        // Alla andra kolumner lämnas tomma - namn och antal är de enda
        // obligatoriska fälten, samma regel som webb-UI:t (se ADR 0016).

        Wine wine = parser.parse(row);

        assertThat(wine.name()).isEqualTo("Anteckning om ett vin");
        assertThat(wine.wineType()).isNull();
        assertThat(wine.country()).isNull();
        assertThat(wine.producer()).isNull();
        assertThat(wine.vintage()).isNull();
        assertThat(wine.quantity()).isEqualTo(1);
        assertThat(wine.tags()).isEmpty();
    }

    /**
     * WINE-51: taggkolumnen (L) är en kommaseparerad lista - en tagg som
     * själv innehåller ett kommatecken citeras (standard CSV-citering).
     * Den faktiska parsnings-/skrivningslogiken (inkl. citattecken-i-
     * citattecken) testas i sin helhet i {@link TagListCsvTest} - det här
     * testet verifierar bara att WineRowParser faktiskt kopplar rätt
     * kolumn till {@link TagListCsv#parse(String)}.
     */
    @Test
    void skaLäsaTaggarSomKommasepararadListaMedCitattecknadTaggInnehållandeKommatecken() {
        Row row = minimalRow();
        writeCell(row, 11, "Favorit, \"Fest, jul\"");

        Wine wine = parser.parse(row);

        assertThat(wine.tags()).containsExactlyInAnyOrder("Favorit", "Fest, jul");
    }

    /**
     * WINE-50: "Munskänkarnas betyg" (kolumn 17, till skillnad från "Eget
     * betyg" i kolumn 13) är oförändrat en sluten betygsskala som
     * fortfarande normaliserar mellanslag - det här testet flyttades hit
     * från kolumn 13, som inte längre validerar/normaliserar något (se
     * skaLäsaEgetBetygSomFriTextUtanValidering nedan).
     */
    @Test
    void skaMatchaMunskänkarnasBetygMedDubblaMellanslagIKällfilen() {
        Row row = minimalRow();
        // Källfilens rad för 8,5 har dubbla mellanslag: "8,5  (6 - 8,5  Enkel vin)".
        writeCell(row, 18, "8,5  (6 - 8,5  Enkel vin)");

        Wine wine = parser.parse(row);

        assertThat(wine.munskankarnaRating()).isEqualTo(Rating.R8_5);
    }

    /**
     * WINE-50: "Eget betyg" är fri text sedan denna story - till skillnad
     * från "Munskänkarnas betyg" (se ovan/nedan) läses kolumnen rakt av,
     * utan normalisering eller validering mot de 29 kända betygen.
     */
    @Test
    void skaLäsaEgetBetygSomFriTextUtanValidering() {
        Row row = minimalRow();
        writeCell(row, 14, "999 (påhittat betyg, inte alls i skalan)");

        Wine wine = parser.parse(row);

        assertThat(wine.ownRating()).isEqualTo("999 (påhittat betyg, inte alls i skalan)");
    }

    @Test
    void skaTolkaPrisMedExtraAnteckningPåEgenRad() {
        Row row = minimalRow();
        writeCell(row, 9, "329\n(2021)");

        Wine wine = parser.parse(row);

        assertThat(wine.price()).isEqualByComparingTo("329.00");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "12,50 kr;12.50",
            "12.5;12.50",
            "99.-;99.00",
            "ca 1,2,3;1.20",
            "7 kr;7.00"
    })
    void skaTolkaFörstaTaletIEnPriscellMedText(String cell, String expected) {
        Row row = minimalRow();
        writeCell(row, 9, cell);

        assertThat(parser.parse(row).price()).hasToString(expected);
    }

    @Test
    void skaLämnaSystembolagetsBeskrivningNullOmDenSaknasMenAnvändaProduktnummerkolumnen() {
        Row row = minimalRow();
        writeCell(row, 15, "5020201");
        // Kolumn 16 (beskrivningen) lämnas tom.

        Wine wine = parser.parse(row);

        assertThat(wine.systembolagetProductNumber()).isEqualTo("5020201");
        assertThat(wine.systembolagetDescription()).isNull();
    }

    @Test
    void skaKastaTydligtFelOmMunskänkarnasBetygInteMatcharNågotAvDe29Kända() {
        Row row = minimalRow();
        writeCell(row, 18, "999 (påhittat betyg)");

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("munskänkarna-betyg");
    }

    /**
     * Gränserna är databasens: en rad som inte ryms ska stoppas här, så att
     * den syns i förhandsvisningen i stället för att fälla commit-steget.
     */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "1;land", "5;producent", "6;namn", "15;Systembolagets produktnummer", "21;plats"
    })
    void skaAvvisaForLångText(int col, String field) {
        Row row = minimalRow();
        writeCell(row, col, "x".repeat(256));

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Rad 2: " + field + " är längre än 255 tecken");
    }

    @Test
    void skaTillåtaVärdenPåSjälvaGränsen() {
        Row row = minimalRow();
        writeCell(row, 6, "x".repeat(255));
        writeCell(row, 9, 99_999_999.99);
        writeCell(row, 19, 9.9);

        Wine wine = parser.parse(row);

        assertThat(wine.name()).hasSize(255);
        assertThat(wine.price()).hasToString("99999999.99");
        assertThat(wine.vivinoRating()).hasToString("9.9");
    }

    @ParameterizedTest
    @CsvSource({"100000000", "-100000000", "1000000000 kr"})
    void skaAvvisaForStortPris(String price) {
        Row row = minimalRow();
        if (price.endsWith("kr")) {
            writeCell(row, 9, price);
        } else {
            writeCell(row, 9, Double.parseDouble(price));
        }

        assertThatThrownBy(() -> parser.parse(row))
                .hasMessage("Rad 2: priset är för stort (högst 99 999 999,99)");
    }

    @ParameterizedTest
    @CsvSource({"9.95", "42", "-10"})
    void skaAvvisaForStortVivinoBetyg(double rating) {
        Row row = minimalRow();
        writeCell(row, 19, rating);

        assertThatThrownBy(() -> parser.parse(row))
                .hasMessage("Rad 2: Vivino-betyget är för stort (högst 9,9)");
    }

    /** WINE-74: tidigare klämdes jättestora tal tyst till int max. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "10;100001;antalet flaskor är för stort (högst 100 000)",
            "10;1e20;antalet flaskor är för stort (högst 100 000)",
            "10;-1e20;antalet flaskor är för stort (högst 100 000)",
            "7;10000;årgången är för stor (högst 9999)",
            "7;1e20;årgången är för stor (högst 9999)"
    })
    void skaAvvisaForStortHeltal(int col, double value, String message) {
        Row row = minimalRow();
        row.getCell(col, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK).setCellValue(value);

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Rad 2: " + message);
    }

    @Test
    void skaAvvisaForStortHeltalSkrivetSomText() {
        Row row = minimalRow();
        writeCell(row, 7, "10000");

        assertThatThrownBy(() -> parser.parse(row))
                .hasMessage("Rad 2: årgången är för stor (högst 9999)");
    }

    @Test
    void skaTillåtaHeltalPåSjälvaGränsen() {
        Row row = minimalRow();
        writeCell(row, 7, 9999);
        row.getCell(10).setCellValue(100_000);

        Wine wine = parser.parse(row);

        assertThat(wine.vintage()).isEqualTo(9999);
        assertThat(wine.quantity()).isEqualTo(100_000);
    }

    /**
     * WINE-76: Excel lagrar datum som löpnummer. 2958466 är dagen efter 31 december 9999, och
     * negativa tal är inga datum alls. WINE-79: värden under 1 ligger före Excels första dag.
     */
    @ParameterizedTest
    @CsvSource({"20240315", "2958466", "-1", "-20240315", "1E300", "0", "0.5"})
    void skaAvvisaDatumformateradCellUtanförGränserna(double excelValue) {
        Row row = minimalRow();
        writeCell(row, 8, excelValue);
        formatAsDate(row.getCell(8));

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(INVALID_DATE);
    }

    /** WINE-79: ett tal utan datumformat tolkades tyst som ett datum (2024 blev 1905-07-16). */
    @ParameterizedTest
    @CsvSource({"2024", "0", "45366", "20240315", "-1"})
    void skaAvvisaTalUtanDatumformat(double value) {
        Row row = minimalRow();
        writeCell(row, 8, value);

        assertThatThrownBy(() -> parser.parse(row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(NOT_A_DATE);
    }

    @ParameterizedTest
    @CsvSource({"2024-03-15", "20240315", "okänt"})
    void skaAvvisaTextIDatumkolumnenÄvenMedDatumformat(String text) {
        Row row = minimalRow();
        writeCell(row, 8, text);
        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);

        formatAsDate(row.getCell(8));
        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void skaTolkaTomTextSomSaknatDatum(String text) {
        Row row = minimalRow();
        writeCell(row, 8, text);

        assertThat(parser.parse(row).purchaseDate()).isNull();
    }

    @Test
    void skaTolkaBlankCellSomSaknatDatum() {
        Row row = minimalRow();
        row.createCell(8);
        formatAsDate(row.getCell(8));

        assertThat(parser.parse(row).purchaseDate()).isNull();
    }

    @Test
    void skaAvvisaSanningsvärdeOchFelvärdeIDatumkolumnen() {
        Row row = minimalRow();
        row.createCell(8).setCellValue(true);
        formatAsDate(row.getCell(8));
        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);

        row.createCell(8).setCellErrorValue(FormulaError.NA.getCode());
        formatAsDate(row.getCell(8));
        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @Test
    void skaTolkaDatumformateradFormelMedBeräknatTal() {
        Row row = minimalRow();
        Cell cell = formulaCell(row, "DATE(2024,3,15)");
        cell.setCellValue(45366d);
        formatAsDate(cell);

        assertThat(parser.parse(row).purchaseDate()).isEqualTo(LocalDate.of(2024, 3, 15));
    }

    @Test
    void skaAvvisaFormelMedTalUtanDatumformat() {
        Row row = minimalRow();
        formulaCell(row, "2000+24").setCellValue(2024d);

        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @Test
    void skaAvvisaFormelMedText() {
        Row row = minimalRow();
        Cell cell = formulaCell(row, "\"2024-03-15\"");
        cell.setCellValue("2024-03-15");
        formatAsDate(cell);

        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @Test
    void skaTolkaFormelMedTomTextSomSaknatDatum() {
        Row row = minimalRow();
        Cell cell = formulaCell(row, "\"\"");
        cell.setCellValue("");
        assertThat(cell.getCellType()).isEqualTo(CellType.FORMULA);

        assertThat(parser.parse(row).purchaseDate()).isNull();
    }

    /** Inbyggda format: 14-17 och 22 visar datum. */
    @ParameterizedTest
    @ValueSource(shorts = {14, 15, 16, 17, 22})
    void skaGodtaInbyggtDatumformat(short format) {
        Row row = minimalRow();
        writeCell(row, 8, 45366);
        format(row.getCell(8), format);

        assertThat(parser.parse(row).purchaseDate()).isEqualTo(LocalDate.of(2024, 3, 15));
    }

    /** Inbyggda format: 18-21 och 45-47 visar bara klockslag eller tid. */
    @ParameterizedTest
    @ValueSource(shorts = {18, 19, 20, 21, 45, 46, 47})
    void skaAvvisaInbyggtTidsformat(short format) {
        Row row = minimalRow();
        writeCell(row, 8, 2024);
        format(row.getCell(8), format);

        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"yyyy-mm-dd", "yyyy", "mmm-yy", "d-mmm", "YYYY-MM-DD", "[$-41D]d mmmm yyyy;@"})
    void skaGodtaEgetDatumformat(String format) {
        Row row = minimalRow();
        writeCell(row, 8, 45366);
        format(row.getCell(8), format);

        assertThat(parser.parse(row).purchaseDate()).isEqualTo(LocalDate.of(2024, 3, 15));
    }

    /** Ett y eller d i hakparentes, citerad text eller efter ett escape-tecken räknas inte. */
    @ParameterizedTest
    @ValueSource(strings = {"h:mm", "mm:ss", "[h]:mm", "h:mm AM/PM", "[$-F400]h:mm:ss AM/PM", "[Red]h:mm",
            "h:mm \"dygn\"", "h:mm \\d", "h:mm_d", "h:mm*y"})
    void skaAvvisaEgetTidsformat(String format) {
        Row row = minimalRow();
        writeCell(row, 8, 2024);
        format(row.getCell(8), format);

        assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
    }

    @Test
    void skaGodtaNollI1904Systemet() {
        Row row = minimalRow();
        ((XSSFWorkbook) row.getSheet().getWorkbook()).getCTWorkbook().getWorkbookPr().setDate1904(true);
        writeCell(row, 8, 0);
        formatAsDate(row.getCell(8));

        assertThat(parser.parse(row).purchaseDate()).isEqualTo(LocalDate.of(1904, 1, 1));
    }

    @Test
    void skaAvvisaCellUtanStil() throws IOException {
        Row original = minimalRow();
        writeCell(original, 8, 45366);
        try (XSSFWorkbook workbook = withEmptyStylesheet(original.getSheet().getWorkbook())) {
            Row row = workbook.getSheet("Vin").getRow(1);
            assertThat(row.getCell(8).getCellStyle()).isNull();

            assertThatThrownBy(() -> parser.parse(row)).hasMessage(NOT_A_DATE);
        }
    }

    /** Samma arbetsbok med en tom styles.xml, som i en fil skriven av ett annat program. */
    private static XSSFWorkbook withEmptyStylesheet(Workbook workbook) throws IOException {
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        workbook.write(original);
        ByteArrayOutputStream rewritten = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(original.toByteArray()));
                ZipOutputStream out = new ZipOutputStream(rewritten)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(entry.getName().equals("xl/styles.xml")
                        ? "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"/>"
                                .getBytes(StandardCharsets.UTF_8)
                        : in.readAllBytes());
            }
        }
        return new XSSFWorkbook(new ByteArrayInputStream(rewritten.toByteArray()));
    }

    private static void format(Cell cell, short format) {
        CellStyle style = cell.getSheet().getWorkbook().createCellStyle();
        style.setDataFormat(format);
        cell.setCellStyle(style);
    }

    private static void format(Cell cell, String format) {
        format(cell, cell.getSheet().getWorkbook().createDataFormat().getFormat(format));
    }

    @Test
    void skaTillåtaInköpsdatumPåSjälvaGränsen() {
        Row row = minimalRow();
        writeCell(row, 8, 2958465);
        formatAsDate(row.getCell(8));

        assertThat(parser.parse(row).purchaseDate()).isEqualTo(LocalDate.of(9999, 12, 31));
    }

    @Test
    void skaExporteraOchImporteraGränsdatumetIgen() {
        Row row = minimalRow();
        CellStyle dateFormat = row.getSheet().getWorkbook().createCellStyle();
        dateFormat.setDataFormat((short) 14);
        Wine wine = Wine.builder().name("Barolo").quantity(1).purchaseDate(LocalDate.of(9999, 12, 31)).build();
        Row exported = row.getSheet().createRow(2);
        new WineRowWriter().write(wine, exported, dateFormat);

        assertThat(parser.parse(exported).purchaseDate()).isEqualTo(LocalDate.of(9999, 12, 31));
    }

    private static void formatAsDate(Cell cell) {
        CellStyle style = cell.getSheet().getWorkbook().createCellStyle();
        style.setDataFormat((short) 14);
        cell.setCellStyle(style);
    }

    private static final String INVALID_DATE =
            "Rad 2: inköpsdatumet är inget giltigt datum - skriv in ett datum mellan 1900-01-01 och 9999-12-31";

    private static final String NOT_A_DATE = "Rad 2: inköpsdatumet är inte ett datum - "
            + "formatera cellen som datum och skriv in datumet igen, eller lämna cellen tom";

    private static Cell formulaCell(Row row, String formula) {
        Cell cell = row.createCell(8);
        cell.setCellFormula(formula);
        return cell;
    }

    private Row minimalRow() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 0, "Vitt");
        writeCell(row, 1, "Frankrike");
        writeCell(row, 5, "Joseph Drouhin");
        writeCell(row, 6, "Saint-Véran");
        writeCell(row, 10, 1);
        return row;
    }

    @ParameterizedTest
    @CsvSource({"2, region", "3, underregion", "4, druvor", "12, inköpsanledning", "13, tasting notes",
            "14, eget betyg", "16, Systembolagets beskrivning", "17, Munskänkarnas bedömning", "20, annan referens"})
    void skaHoppaÖverEnRadMedFörLångFritext(int column, String fieldName) {
        Row row = rowWithNameAndQuantity();
        // POI vägrar skriva mer än en Excel-cell rymmer, så cellen fylls via den delade strängens delar.
        writeOverlongCell(row, column, "x".repeat(32_768));

        assertThatThrownBy(() -> parser.parse(row))
                .hasMessage("Rad 2: " + fieldName + " är längre än 32 767 tecken");
    }

    @Test
    void skaHoppaÖverEnRadMedEnFörLångTagg() {
        Row row = rowWithNameAndQuantity();
        writeCell(row, 11, "Favorit, " + "a".repeat(256));

        assertThatThrownBy(() -> parser.parse(row)).hasMessage("Rad 2: en tagg är längre än 255 tecken");
    }

    @Test
    void skaHoppaÖverEnRadVarsTaggarInteRymsIExportensCellform() {
        Row row = rowWithNameAndQuantity();
        // Utan mellanslag efter kommatecknen ryms de i cellen, men inte så som exporten skriver dem.
        String tags = java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> String.format("%03d", i) + "🍷".repeat(161) + "a")
                .collect(java.util.stream.Collectors.joining(","));
        writeCell(row, 11, tags);

        assertThatThrownBy(() -> parser.parse(row))
                .hasMessage("Rad 2: taggarna är tillsammans längre än 32 767 tecken");
    }

    @Test
    void skaHoppaÖverEnRadMedFlerÄnHundraTaggar() {
        Row row = rowWithNameAndQuantity();
        writeCell(row, 11, numberedTags(101));

        assertThatThrownBy(() -> parser.parse(row)).hasMessage("Rad 2: fler än 100 taggar");
    }

    @Test
    void skaGodtaHundraTaggar() {
        Row row = rowWithNameAndQuantity();
        // Dubbletten räknas inte, eftersom den inte sparas.
        writeCell(row, 11, numberedTags(100) + ", T1");

        assertThat(parser.parse(row).tags()).hasSize(100);
    }

    private static String numberedTags(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> "t" + i).collect(java.util.stream.Collectors.joining(", "));
    }

    @Test
    void skaTaBortNulTeckenUrTextcellerOchTaggar() {
        Row row = rowWithNameAndQuantity();
        writeCell(row, 6, "Ba\0rolo");
        writeCell(row, 11, "\0, Fest\0");
        writeCell(row, 13, "\0");

        Wine wine = parser.parse(row);

        assertThat(wine.name()).isEqualTo("Barolo");
        assertThat(wine.tags()).containsExactly("Fest");
        assertThat(wine.tastingNotes()).isNull();
    }

    private Row rowWithNameAndQuantity() {
        Row row = rowWith(sheet -> {
        });
        writeCell(row, 6, "Barolo");
        writeCell(row, 10, 1);
        return row;
    }

    /** POI skriver inte mer än en cell rymmer, men en fil från ett annat program kan innehålla det. */
    private static void writeOverlongCell(Row row, int column, String value) {
        var cell = ((org.apache.poi.xssf.usermodel.XSSFCell) row.createCell(column)).getCTCell();
        cell.setT(org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType.STR);
        cell.setV(value);
    }

    private Row rowWith(java.util.function.Consumer<Sheet> preparation) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Vin");
        preparation.accept(sheet);
        return sheet.createRow(1);
    }

    private void writeCell(Row row, int col, String value) {
        row.createCell(col).setCellValue(value);
    }

    private void writeCell(Row row, int col, double value) {
        row.createCell(col).setCellValue(value);
    }
}
