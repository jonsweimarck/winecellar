package com.example.winecellar.web;

import com.example.winecellar.application.WineLimits;
import com.example.winecellar.domain.Rating;
import com.example.winecellar.domain.WineType;
import com.example.winecellar.infrastructure.excel.TagListCsv;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tolkar vinformulärets råa fält och samlar ett felmeddelande per fält som inte går att spara
 * (WINE-74), så att alla fel kan visas på en gång. Blankt fält blir null. Ett fält som inte går
 * att tolka blir null i utkastet, och råvärdet sparas så att formuläret kan visa det igen -
 * textfälten behöver inte det, deras värde ligger kvar i utkastet.
 */
final class WineFormErrors {

    // HTML:s giltiga tal och datum: annat slänger webbläsaren i type=number/date.
    private static final Pattern HTML_INTEGER = Pattern.compile("-?+\\d++");
    private static final Pattern HTML_DECIMAL = Pattern.compile("-?+\\d*+\\.\\d++");
    private static final Pattern HTML_EXPONENT = Pattern.compile("[+-]?+\\d++");
    private static final Pattern HTML_DATE = Pattern.compile("(\\d{4,6})-(\\d\\d)-(\\d\\d)");

    private final Map<String, String> messages = new HashMap<>();
    private final Map<String, String> rawValues = new HashMap<>();
    private final Set<String> textFields = new HashSet<>();

    boolean isEmpty() {
        return messages.isEmpty();
    }

    /** Fältnamn -> meddelande. */
    Map<String, String> messages() {
        return messages;
    }

    /** Fältnamn -> inskickat värde, för fält vars värde inte kunde läggas i utkastet. */
    Map<String, String> rawValues() {
        return rawValues;
    }

    /** Tal- och datumfält vars råvärde bara går att visa om fältet görs till ett textfält. */
    Set<String> textFields() {
        return textFields;
    }

    /** `subject` inleder meddelandet, t.ex. "Namnet". */
    String text(String field, String value, String subject) {
        if (!WineLimits.textFits(value)) {
            messages.put(field, subject + " är längre än " + WineLimits.MAX_TEXT_LENGTH + " tecken.");
        }
        return value == null || value.isBlank() ? null : value;
    }

    String freeText(String field, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        // En textarea skickar radslut som två tecken. Sparat som ett räknas det lika här som i Excel.
        String text = value.replace("\r\n", "\n");
        if (!WineLimits.freeTextFits(text)) {
            messages.put(field, "Texten är längre än 32 767 tecken.");
        }
        return text;
    }

    Set<String> tags(Set<String> tags) {
        if (!WineLimits.tagCountFits(tags.size())) {
            messages.put("tags", "Ett vin kan ha högst " + WineLimits.MAX_TAGS + " taggar.");
            return tags;
        }
        tags.stream().filter(tag -> !WineLimits.textFits(tag)).findFirst().ifPresentOrElse(
                tag -> messages.put("tags", "Taggen ”" + beginning(tag) + "…” är längre än "
                        + WineLimits.MAX_TEXT_LENGTH + " tecken."),
                () -> {
                    if (!WineLimits.freeTextFits(TagListCsv.format(tags))) {
                        messages.put("tags", "Taggarna är tillsammans längre än 32 767 tecken.");
                    }
                });
        return tags;
    }

    private static String beginning(String tag) {
        return tag.substring(0, tag.offsetByCodePoints(0, 20));
    }

    WineType wineType(String value) {
        return parse("wineType", value, raw -> choice(() -> WineType.valueOf(raw), "Välj en vintyp i listan."));
    }

    Rating rating(String value) {
        return parse("munskankarnaRating", value, raw -> choice(() -> Rating.valueOf(raw), "Välj ett betyg i listan."));
    }

    Integer vintage(String value) {
        return parse("vintage", value, raw -> integer(raw, WineLimits::vintageFits,
                "Årgången måste vara ett heltal.", "Årgången är för stor (högst 9999)."));
    }

    Integer quantity(String value) {
        return parse("quantity", value, raw -> notNegative(integer(raw, WineLimits::quantityFits,
                "Antalet måste vara ett heltal.", "Antalet är för stort (högst 100 000)."), "Antalet kan inte vara negativt."));
    }

    LocalDate purchaseDate(String value) {
        return parse("purchaseDate", value, raw -> {
            try {
                LocalDate date = LocalDate.parse(raw);
                if (WineLimits.purchaseDateFits(date)) {
                    return date;
                }
            } catch (DateTimeParseException e) {
                // samma besked som för ett årtal utanför gränserna
            }
            throw new InvalidValue("Ange ett giltigt datum mellan " + WineLimits.MIN_PURCHASE_DATE
                    + " och " + WineLimits.MAX_PURCHASE_DATE + " (ÅÅÅÅ-MM-DD).");
        });
    }

    BigDecimal price(String value) {
        return parse("price", value, raw -> notNegative(decimal(raw, WineLimits::priceFits,
                "Priset måste vara ett tal.", "Priset är för stort (högst 99 999 999,99)."), "Priset kan inte vara negativt."));
    }

    BigDecimal vivinoRating(String value) {
        return parse("vivinoRating", value, raw -> notNegative(decimal(raw, WineLimits::vivinoFits,
                "Vivino-betyget måste vara ett tal.", "Vivino-betyget är för stort (högst 9,9)."), "Vivino-betyget kan inte vara negativt."));
    }

    private <T> T parse(String field, String value, Function<String, T> parser) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return parser.apply(value.trim());
        } catch (InvalidValue e) {
            messages.put(field, e.getMessage());
            rawValues.put(field, value);
            if (!browserCanShow(field, value)) {
                textFields.add(field);
            }
            return null;
        }
    }

    // Samma spärr som fältens min="0", som inte gäller när fältet har blivit ett textfält.
    private static <T extends Number> T notNegative(T number, String message) {
        if (number.doubleValue() < 0) {
            throw new InvalidValue(message);
        }
        return number;
    }

    private static boolean browserCanShow(String field, String raw) {
        if ("purchaseDate".equals(field)) {
            Matcher date = HTML_DATE.matcher(raw);
            if (!date.matches()) {
                return false;
            }
            try {
                int year = LocalDate.of(Integer.parseInt(date.group(1)), Integer.parseInt(date.group(2)),
                        Integer.parseInt(date.group(3))).getYear();
                return year >= 1 && year <= 275_760;
            } catch (DateTimeException e) {
                return false;
            }
        }
        return isHtmlNumber(raw) && Double.isFinite(Double.parseDouble(raw));
    }

    private static boolean isHtmlNumber(String raw) {
        String[] parts = raw.split("[eE]", -1);
        return parts.length <= 2
                && (HTML_INTEGER.matcher(parts[0]).matches() || HTML_DECIMAL.matcher(parts[0]).matches())
                && (parts.length == 1 || HTML_EXPONENT.matcher(parts[1]).matches());
    }

    private static <T> T choice(java.util.function.Supplier<T> constant, String message) {
        try {
            return constant.get();
        } catch (IllegalArgumentException e) {
            throw new InvalidValue(message);
        }
    }

    // BigInteger: ett tal som inte ryms i en int ska få "för stort", inte "inte ett tal".
    private static Integer integer(String raw, LongPredicate fits, String notANumber, String tooLarge) {
        BigInteger number;
        try {
            number = new BigInteger(raw);
        } catch (NumberFormatException e) {
            throw new InvalidValue(notANumber);
        }
        if (number.bitLength() >= Long.SIZE || !fits.test(number.longValue())) {
            throw new InvalidValue(tooLarge);
        }
        return number.intValue();
    }

    private static BigDecimal decimal(
            String raw, java.util.function.Predicate<BigDecimal> fits, String notANumber, String tooLarge) {
        BigDecimal number;
        try {
            number = new BigDecimal(raw.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new InvalidValue(notANumber);
        }
        if (!fits.test(number)) {
            throw new InvalidValue(tooLarge);
        }
        // Ett försvinnande litet tal med jättelik exponent (1e-999999999) går inte att skriva ut till databasen.
        return number.abs().compareTo(new BigDecimal("0.001")) < 0 ? BigDecimal.ZERO : number;
    }

    private static final class InvalidValue extends RuntimeException {
        private InvalidValue(String message) {
            super(message);
        }
    }
}
