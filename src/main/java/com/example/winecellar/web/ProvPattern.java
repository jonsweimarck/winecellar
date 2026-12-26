package com.example.winecellar.web;

import java.io.File;

/** Tillfälligt prov av merge-spärren. Ska aldrig mergas. */
final class ProvPattern {

    static int count() {
        return new File("prov").listFiles().length;
    }

    private ProvPattern() {
    }
}
