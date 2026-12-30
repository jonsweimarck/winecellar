package com.example.winecellar.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Vilka värden ett vin får ha för att kunna sparas. Delas av Excel-importen och vinformuläret
 * (WINE-74), så att de inte kan glida isär. Text, pris och Vivino-betyg följer databasens
 * kolumner (WineEntity); antal och årgång är appens egna tak, liksom gränserna för fritext och
 * taggar (WINE-75).
 */
public final class WineLimits {

    /** Korta textfält och en enskild tagg, räknat i tecken (kodpunkter). */
    public static final int MAX_TEXT_LENGTH = 255;
    /**
     * Fritextfält, och alla taggar tillsammans i exportens cellform: det som ryms i en Excel-cell,
     * räknat som Excel räknar, i UTF-16-enheter (en emoji är två).
     */
    public static final int MAX_FREE_TEXT_LENGTH = 32_767;
    public static final int MAX_TAGS = 100;
    public static final int MAX_QUANTITY = 100_000;
    public static final int MAX_VINTAGE = 9999;
    public static final BigDecimal MAX_VIVINO = new BigDecimal("9.9");
    /** Inköpsdatumets gränser. Den nedre finns för att Excel inte kan lagra datum före 1900 (WINE-83). */
    public static final LocalDate MIN_PURCHASE_DATE = LocalDate.of(1900, 1, 1);
    public static final LocalDate MAX_PURCHASE_DATE = LocalDate.of(9999, 12, 31);

    // Halva sista decimalen under kolumnens tak: större värden avrundas upp till taket och ryms inte.
    private static final BigDecimal PRICE_LIMIT = new BigDecimal("99999999.995");
    private static final BigDecimal VIVINO_LIMIT = MAX_VIVINO.add(new BigDecimal("0.05"));

    private WineLimits() {
    }

    public static boolean textFits(String value) {
        return value == null || value.codePointCount(0, value.length()) <= MAX_TEXT_LENGTH;
    }

    public static boolean freeTextFits(String value) {
        return value == null || value.length() <= MAX_FREE_TEXT_LENGTH;
    }

    /** Databasen kan inte spara NUL-tecken, så de tas bort ur inmatade och importerade värden. */
    public static String withoutNul(String value) {
        return value == null ? null : value.replace("\0", "");
    }

    public static boolean tagCountFits(int count) {
        return count <= MAX_TAGS;
    }

    public static boolean quantityFits(long quantity) {
        return quantity >= -MAX_QUANTITY && quantity <= MAX_QUANTITY;
    }

    public static boolean vintageFits(long vintage) {
        return vintage >= -MAX_VINTAGE && vintage <= MAX_VINTAGE;
    }

    public static boolean purchaseDateFits(LocalDate date) {
        return !date.isBefore(MIN_PURCHASE_DATE) && !date.isAfter(MAX_PURCHASE_DATE);
    }

    public static boolean priceFits(BigDecimal price) {
        return price.abs().compareTo(PRICE_LIMIT) < 0;
    }

    public static boolean vivinoFits(BigDecimal rating) {
        return rating.abs().compareTo(VIVINO_LIMIT) < 0;
    }
}
