package com.example.winecellar.web;

import com.example.winecellar.application.WineLimits;
import com.example.winecellar.domain.Rating;
import com.example.winecellar.domain.WineType;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongPredicate;

/**
 * Tolkar vinformulärets råa fält och samlar ett felmeddelande per fält som inte går att spara
 * (WINE-74), så att alla fel kan visas på en gång. Blankt fält blir null. Ett fält som inte går
 * att tolka blir null i utkastet, och råvärdet sparas så att formuläret kan visa det igen -
 * textfälten behöver inte det, deras värde ligger kvar i utkastet.
 */
final class WineFormErrors {

    private final Map<String, String> messages = new HashMap<>();
    private final Map<String, String> rawValues = new HashMap<>();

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

    /** `subject` inleder meddelandet, t.ex. "Namnet". */
    String text(String field, String value, String subject) {
        if (!WineLimits.textFits(value)) {
            messages.put(field, subject + " är längre än " + WineLimits.MAX_TEXT_LENGTH + " tecken.");
        }
        return value == null || value.isBlank() ? null : value;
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
        return parse("quantity", value, raw -> integer(raw, WineLimits::quantityFits,
                "Antalet måste vara ett heltal.", "Antalet är för stort (högst 100 000)."));
    }

    LocalDate purchaseDate(String value) {
        return parse("purchaseDate", value, raw -> {
            try {
                LocalDate date = LocalDate.parse(raw);
                if (date.getYear() >= WineLimits.MIN_YEAR && date.getYear() <= WineLimits.MAX_YEAR) {
                    return date;
                }
            } catch (DateTimeParseException e) {
                // samma besked som för ett årtal utanför gränserna
            }
            throw new InvalidValue("Ange ett giltigt datum.");
        });
    }

    BigDecimal price(String value) {
        return parse("price", value, raw -> decimal(raw, WineLimits::priceFits,
                "Priset måste vara ett tal.", "Priset är för stort (högst 99 999 999,99)."));
    }

    BigDecimal vivinoRating(String value) {
        return parse("vivinoRating", value, raw -> decimal(raw, WineLimits::vivinoFits,
                "Vivino-betyget måste vara ett tal.", "Vivino-betyget är för stort (högst 9,9)."));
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
            return null;
        }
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
            number = new BigDecimal(raw);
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
