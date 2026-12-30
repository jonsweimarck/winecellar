package com.example.winecellar.infrastructure.excel;

import com.example.winecellar.application.WineLimits;
import com.example.winecellar.domain.Rating;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.domain.WineType;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mappar en rad från Vin-fliken i Vinlista.xlsx till ett Wine. Kolumn-
 * layouten (A-V) är fast - se README:s Datamodell-avsnitt för vilket
 * Wine-fält varje kolumn motsvarar. Etiketter importeras separat - se
 * {@link ImageMatcher}.
 *
 * **Ingen egen bild-kolumn** (WINE-32, 2026-07-27) - källfilens
 * ursprungliga "bild i cell" (Excels inbäddade rich data) lästes redan
 * aldrig här (att extrahera den robust var aldrig värt komplexiteten),
 * och den ankrade POI-bilden som `WineRowWriter` en gång skrev till
 * samma kolumn vid export var bara en visuell bekvämlighet - ingen av
 * de två användes någonsin av en efterföljande import. Se
 * `docs/adr/0011-excel-image-roundtrip-dual-mechanism.md` (Deprecated).
 *
 * Flyttad in i huvudappen från den tidigare fristående `tools/import-excel`-
 * modulen (WINE-20, se ADR 0014) - motsvarande CLI-verktyg
 * (`ImportExcel`/`ExportExcel`, `DatabaseConnection`) är borttagna, den här
 * klassen och dess syskon (`WineRowWriter`, `ImageMatcher`) lever vidare som
 * återanvändbar kod åt den kommande webbaserade import-/exportfunktionen.
 *
 * **Namn och antal flaskor är obligatoriska** (se ADR 0016) - samma regel
 * som webb-UI:t använder. Alla övriga fält, inklusive vintyp/land/producent
 * som tidigare krävdes, tolkas som valfria och blir `null` om cellen är tom.
 *
 * **"Eget betyg" (kolumn O) är sedan WINE-50 fri text** - läses rakt av,
 * utan validering mot de 29 kända betygen (till skillnad från
 * "Munskänkarnas betyg", som fortfarande måste matcha exakt ett av dem).
 *
 * **Taggar (kolumn L, WINE-51)** läses som en kommaseparerad lista via
 * {@link TagListCsv} - en tagg som själv innehåller ett kommatecken
 * citeras (standard CSV-citering), se den klassens Javadoc.
 */
public final class WineRowParser {

    // Paketsynliga (inte private) sedan ExportExcel/WineRowWriter
    // tillkom 2026-07-22 - samma kolumnlayout måste hållas i synk åt
    // båda hållen, en delad källa till sanning är säkrare än att
    // duplicera indexen i två klasser.
    static final int COL_WINE_TYPE = 0;
    static final int COL_COUNTRY = 1;
    static final int COL_REGION = 2;
    static final int COL_SUBREGION = 3;
    static final int COL_GRAPES = 4;
    static final int COL_PRODUCER = 5;
    static final int COL_NAME = 6;
    static final int COL_VINTAGE = 7;
    static final int COL_PURCHASE_DATE = 8;
    static final int COL_PRICE = 9;
    static final int COL_QUANTITY = 10;
    // Taggar - ny kolumn sedan WINE-51, infogad direkt efter Antal. Alla
    // efterföljande kolumner (tidigare L-U) sköt ett steg åt höger (M-V).
    static final int COL_TAGS = 11;
    static final int COL_PURCHASE_REASON = 12;
    static final int COL_TASTING_NOTES = 13;
    static final int COL_OWN_RATING = 14;
    // "Systembolagets prodnummer" - egen kolumn sedan 2026-07-20, tidigare
    // ihopklistrad med beskrivningen i COL_SYSTEMBOLAGET (se git-historiken).
    static final int COL_SYSTEMBOLAGET_PRODUCT_NUMBER = 15;
    static final int COL_SYSTEMBOLAGET = 16;
    static final int COL_MUNSKANKARNA_REVIEW = 17;
    static final int COL_MUNSKANKARNA_RATING = 18;
    static final int COL_VIVINO = 19;
    static final int COL_OTHER_REFERENCE = 20;
    static final int COL_LOCATION = 21;

    private static final Map<String, WineType> WINE_TYPES = Map.of(
            "rött", WineType.RED,
            "vitt", WineType.WHITE,
            "rosé", WineType.ROSE,
            "orange", WineType.ORANGE,
            "mousserande", WineType.SPARKLING,
            "starkvin", WineType.FORTIFIED
    );

    private static final Pattern LEADING_NUMBER = Pattern.compile("([0-9]+[.,]?[0-9]*)");

    /** Delar av ett talformat som inte styr vad som visas: [block], "text", \x, _x och *x. */
    private static final Pattern FORMAT_LITERALS = Pattern.compile("\\[[^\\]]*\\]|\"[^\"]*\"|[\\\\_*].");

    private static final Pattern YEAR_OR_DAY = Pattern.compile("[yYdD]");

    private final DataFormatter dataFormatter = new DataFormatter(Locale.of("sv", "SE"));

    /**
     * Kastar {@link RowMissingRequiredFieldsException} istället för att
     * returnera null - anroparen avgör om det ska hoppas över med en
     * varning eller stoppa hela importen. Namn OCH antal flaskor krävs
     * (se klasskommentaren/ADR 0016) - en rad utan endera kan inte bli
     * ett vin över huvud taget, men alla andra fält får gärna vara tomma.
     */
    public Wine parse(Row row) {
        String name = shortText(row, COL_NAME, "namn");
        Integer quantity = quantity(row);
        if (name == null || quantity == null) {
            throw new RowMissingRequiredFieldsException(row.getRowNum() + 1, name == null, quantity == null);
        }
        String wineTypeText = text(row, COL_WINE_TYPE);

        return Wine.builder()
                .wineType(wineTypeText == null ? null : wineTypeFromSwedish(wineTypeText, row.getRowNum() + 1))
                .country(shortText(row, COL_COUNTRY, "land"))
                .region(freeText(row, COL_REGION, "region"))
                .subregion(freeText(row, COL_SUBREGION, "underregion"))
                .grapes(freeText(row, COL_GRAPES, "druvor"))
                .producer(shortText(row, COL_PRODUCER, "producent"))
                .name(name)
                .vintage(vintage(row))
                .purchaseDate(date(row, COL_PURCHASE_DATE))
                .price(price(row, COL_PRICE))
                .quantity(quantity)
                .tags(tags(row))
                .purchaseReason(freeText(row, COL_PURCHASE_REASON, "inköpsanledning"))
                .tastingNotes(freeText(row, COL_TASTING_NOTES, "tasting notes"))
                .ownRating(freeText(row, COL_OWN_RATING, "eget betyg"))
                .systembolagetProductNumber(shortText(row, COL_SYSTEMBOLAGET_PRODUCT_NUMBER,
                        "Systembolagets produktnummer"))
                .systembolagetDescription(freeText(row, COL_SYSTEMBOLAGET, "Systembolagets beskrivning"))
                .munskankarnaReview(freeText(row, COL_MUNSKANKARNA_REVIEW, "Munskänkarnas bedömning"))
                .munskankarnaRating(rating(row, COL_MUNSKANKARNA_RATING, row.getRowNum() + 1, "munskänkarna-betyg"))
                .vivinoRating(vivino(row))
                .otherReference(freeText(row, COL_OTHER_REFERENCE, "annan referens"))
                .location(shortText(row, COL_LOCATION, "plats"))
                .build();
    }

    private WineType wineTypeFromSwedish(String swedishType, int rowNumber) {
        WineType type = WINE_TYPES.get(swedishType.toLowerCase(Locale.of("sv", "SE")));
        if (type == null) {
            throw new IllegalArgumentException("Rad " + rowNumber + ": okänd vintyp \"" + swedishType + "\"");
        }
        return type;
    }

    private Rating rating(Row row, int col, int rowNumber, String fieldName) {
        String label = text(row, col);
        if (label == null) {
            return null;
        }
        try {
            return Rating.fromLabel(label);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Rad " + rowNumber + ": " + fieldName + " \"" + label + "\" matchar inget av de 29 kända betygen", e);
        }
    }

    private BigDecimal price(Row row, int col) {
        BigDecimal price = parsedPrice(row, col);
        if (price != null && !WineLimits.priceFits(price)) {
            throw new IllegalArgumentException(
                    "Rad " + (row.getRowNum() + 1) + ": priset är för stort (högst 99 999 999,99)");
        }
        return price;
    }

    private BigDecimal parsedPrice(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue()).setScale(2, RoundingMode.HALF_UP);
        }
        // Prisceller är ibland text med extra anteckning, t.ex. "329\n(2021)" -
        // plocka ut det första talet och strunta i resten.
        String raw = dataFormatter.formatCellValue(cell).trim();
        if (raw.isEmpty()) {
            return null;
        }
        Matcher matcher = LEADING_NUMBER.matcher(raw);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": kunde inte tolka pris ur \"" + raw + "\"");
        }
        return new BigDecimal(matcher.group(1).replace(',', '.')).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal vivino(Row row) {
        Cell cell = row.getCell(COL_VIVINO);
        if (cell == null) {
            return null;
        }
        double value = cell.getCellType() == CellType.NUMERIC
                ? cell.getNumericCellValue()
                : Double.parseDouble(dataFormatter.formatCellValue(cell).replace(',', '.'));
        BigDecimal rating = BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
        if (!WineLimits.vivinoFits(rating)) {
            throw new IllegalArgumentException(
                    "Rad " + (row.getRowNum() + 1) + ": Vivino-betyget är för stort (högst 9,9)");
        }
        return rating;
    }

    /**
     * WINE-79: cellen ska vara tom eller ett tal i en datumformaterad cell. Ett oformaterat tal
     * (t.ex. årtalet 2024) eller text tolkas aldrig som datum. En formel bedöms efter sitt
     * beräknade värde.
     */
    private LocalDate date(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.BLANK || type == CellType.STRING && cell.getStringCellValue().isBlank()) {
            return null;
        }
        if (type != CellType.NUMERIC || !hasDateFormat(cell)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": inköpsdatumet är inte ett datum - "
                    + "formatera cellen som datum och skriv in datumet igen, eller lämna cellen tom");
        }
        // POI ger null för negativa tal. I 1900-systemet ger tal under 1 datum i 1899, medan 0 i
        // 1904-systemet är 1904-01-01. Gränsen gäller det tolkade datumet.
        LocalDateTime dateTime = cell.getLocalDateTimeCellValue();
        if (dateTime == null || !WineLimits.purchaseDateFits(dateTime.toLocalDate())) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1)
                    + ": inköpsdatumet är inget giltigt datum - skriv in ett datum mellan "
                    + WineLimits.MIN_PURCHASE_DATE + " och " + WineLimits.MAX_PURCHASE_DATE);
        }
        return dateTime.toLocalDate();
    }

    /**
     * Bara formatet - DateUtil.isCellDateFormatted svarar nej även för ett negativt värde. POI
     * räknar även rena klockslag som datumformat, så formatet måste dessutom visa år eller dag.
     * Stilen kan saknas i filer som skrivits av andra program.
     */
    private static boolean hasDateFormat(Cell cell) {
        CellStyle style = cell.getCellStyle();
        if (style == null) {
            return false;
        }
        String format = style.getDataFormatString();
        return format != null && DateUtil.isADateFormat(style.getDataFormat(), format)
                && YEAR_OR_DAY.matcher(FORMAT_LITERALS.matcher(format).replaceAll("")).find();
    }

    private Integer quantity(Row row) {
        Long quantity = integer(row, COL_QUANTITY, "antal flaskor");
        if (quantity != null && !WineLimits.quantityFits(quantity)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1)
                    + ": antalet flaskor är för stort (högst 100 000)");
        }
        return quantity == null ? null : quantity.intValue();
    }

    private Integer vintage(Row row) {
        Long vintage = integer(row, COL_VINTAGE, "årgång");
        if (vintage != null && !WineLimits.vintageFits(vintage)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1)
                    + ": årgången är för stor (högst " + WineLimits.MAX_VINTAGE + ")");
        }
        return vintage == null ? null : vintage.intValue();
    }

    private Long integer(Row row, int col, String fieldName) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return Math.round(cell.getNumericCellValue());
        }
        String text = dataFormatter.formatCellValue(cell).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return (long) Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Rad " + (row.getRowNum() + 1) + ": kunde inte tolka " + fieldName + " ur \"" + text + "\"", e);
        }
    }

    private String shortText(Row row, int col, String fieldName) {
        String value = text(row, col);
        if (!WineLimits.textFits(value)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": " + fieldName
                    + " är längre än " + WineLimits.MAX_TEXT_LENGTH + " tecken");
        }
        return value;
    }

    private String freeText(Row row, int col, String fieldName) {
        String value = text(row, col);
        if (!WineLimits.freeTextFits(value)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": " + fieldName
                    + " är längre än 32 767 tecken");
        }
        return value;
    }

    private Set<String> tags(Row row) {
        // Wine slår ihop taggar som bara skiljer i versaler - kontrollera det som faktiskt sparas.
        Set<String> tags = Wine.builder().tags(TagListCsv.parse(text(row, COL_TAGS))).build().tags();
        if (!WineLimits.tagCountFits(tags.size())) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": fler än "
                    + WineLimits.MAX_TAGS + " taggar");
        }
        if (!tags.stream().allMatch(WineLimits::textFits)) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1) + ": en tagg är längre än "
                    + WineLimits.MAX_TEXT_LENGTH + " tecken");
        }
        // Cellen kan vara kortare än så som exporten skriver den, med mellanslag efter varje komma.
        if (!WineLimits.freeTextFits(TagListCsv.format(tags))) {
            throw new IllegalArgumentException("Rad " + (row.getRowNum() + 1)
                    + ": taggarna är tillsammans längre än 32 767 tecken");
        }
        return tags;
    }

    private String text(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return null;
        }
        String value = WineLimits.withoutNul(dataFormatter.formatCellValue(cell)).trim();
        return value.isEmpty() ? null : value;
    }

    public static final class RowMissingRequiredFieldsException extends RuntimeException {
        public RowMissingRequiredFieldsException(int rowNumber, boolean missingName, boolean missingQuantity) {
            super("Rad " + rowNumber + ": " + message(missingName, missingQuantity));
        }

        private static String message(boolean missingName, boolean missingQuantity) {
            if (missingName && missingQuantity) {
                return "Vinet måste ha ett namn och antal flaskor angivet";
            }
            if (missingName) {
                return "Vinet måste ha ett namn";
            }
            return "Vinet måste ha antal flaskor angivet";
        }
    }
}
