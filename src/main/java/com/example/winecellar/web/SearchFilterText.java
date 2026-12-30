package com.example.winecellar.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * "Filtersträngen" för SEARCH i auditloggen (WINE-60): de aktiva sök- och filtervärdena som
 * {@code parameter=värde}, i fast ordning och med flera värden sorterade. Sortering och
 * riktning ingår inte. Värdena URL-kodas inte, strängen är till för att läsas.
 */
final class SearchFilterText {

    private SearchFilterText() {
    }

    /** @param minQuantity null när antalsfiltret står på användarens sparade standardval */
    static String of(String search, Set<String> wineType, Set<String> country, Set<String> region,
                     Set<String> subregion, Set<String> tag, Set<String> name, Integer minQuantity) {
        List<String> parts = new ArrayList<>();
        if (search != null && !search.isBlank()) {
            parts.add("search=" + search.trim());
        }
        add(parts, "wineType", wineType);
        add(parts, "country", country);
        add(parts, "region", region);
        add(parts, "subregion", subregion);
        add(parts, "tag", tag);
        add(parts, "name", name);
        if (minQuantity != null) {
            parts.add("minQuantity=" + minQuantity);
        }
        return String.join("&", parts);
    }

    private static void add(List<String> parts, String param, Set<String> values) {
        values.stream().filter(value -> !value.isBlank()).sorted()
                .forEach(value -> parts.add(param + "=" + value));
    }
}
