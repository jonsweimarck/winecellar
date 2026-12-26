package com.example.winecellar.application;

import java.math.BigDecimal;

/**
 * Vilka värden ett vin får ha för att kunna sparas. Delas av Excel-importen och vinformuläret
 * (WINE-74), så att de inte kan glida isär. Text, pris och Vivino-betyg följer databasens
 * kolumner (WineEntity); antal och årgång är appens egna tak.
 */
public final class WineLimits {

    public static final int MAX_TEXT_LENGTH = 255;
    public static final int MAX_QUANTITY = 100_000;
    public static final int MAX_VINTAGE = 9999;
    public static final BigDecimal MAX_VIVINO = new BigDecimal("9.9");
    /** Årtal i inköpsdatumet: 1 till 9999. */
    public static final int MIN_YEAR = 1;
    public static final int MAX_YEAR = 9999;

    // Halva sista decimalen under kolumnens tak: större värden avrundas upp till taket och ryms inte.
    private static final BigDecimal PRICE_LIMIT = new BigDecimal("99999999.995");
    private static final BigDecimal VIVINO_LIMIT = MAX_VIVINO.add(new BigDecimal("0.05"));

    private WineLimits() {
    }

    public static boolean textFits(String value) {
        return value == null || value.codePointCount(0, value.length()) <= MAX_TEXT_LENGTH;
    }

    public static boolean quantityFits(long quantity) {
        return quantity >= -MAX_QUANTITY && quantity <= MAX_QUANTITY;
    }

    public static boolean vintageFits(long vintage) {
        return vintage >= -MAX_VINTAGE && vintage <= MAX_VINTAGE;
    }

    public static boolean priceFits(BigDecimal price) {
        return price.abs().compareTo(PRICE_LIMIT) < 0;
    }

    public static boolean vivinoFits(BigDecimal rating) {
        return rating.abs().compareTo(VIVINO_LIMIT) < 0;
    }
}
