package com.example.winecellar.application;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Medvetet LÖS validering av e-postadresser (WINE-59): hellre släppa igenom
 * en udda men korrekt adress än underkänna en riktig. Kräver bara en lokal
 * del, ett @ och en domändel med minst en punkt (inte först/sist och inte
 * dubbla punkter) - inga blanksteg. Plustecken, subdomäner, långa TLD:er och
 * icke-ASCII-tecken accepteras. Ingen RFC-regex. Den slutgiltiga kontrollen
 * av att adressen fungerar är verifieringsmailet.
 */
public final class EmailAddress {

    private static final int MAX_LENGTH = 254;
    // Delarna kontrolleras var för sig, i stället för med ett uttryck med nästlade upprepningar.
    private static final Pattern LOOSE = Pattern.compile("^[^\\s@]+@[^\\s@]+$");

    private EmailAddress() {
    }

    /** @return adressen trimmad och i gemener, eller tom om den inte ser ut som en e-postadress */
    public static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_LENGTH || !looksLikeAddress(trimmed)) {
            return Optional.empty();
        }
        return Optional.of(trimmed.toLowerCase(Locale.ROOT));
    }

    private static boolean looksLikeAddress(String address) {
        if (!LOOSE.matcher(address).matches()) {
            return false;
        }
        // -1: tomma delar (punkt först eller sist i domänen) ska räknas med.
        String[] labels = address.substring(address.indexOf('@') + 1).split("\\.", -1);
        return labels.length > 1 && Arrays.stream(labels).noneMatch(String::isEmpty);
    }
}
