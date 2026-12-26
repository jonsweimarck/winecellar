package com.example.winecellar.web;

import java.util.regex.Pattern;

/** Tillfälligt prov av merge-spärren. Ska aldrig mergas. */
final class ProvPattern {

    static boolean matches(String text) {
        return Pattern.matches("(a+)+$", text);
    }

    private ProvPattern() {
    }
}
