package com.example.winecellar.web;

import com.example.winecellar.application.AuditLog;
import com.example.winecellar.application.DuplicateCheck;
import com.example.winecellar.application.LabelInterpretationResult;
import com.example.winecellar.application.LabelInterpretationService;
import com.example.winecellar.application.OriginNode;
import com.example.winecellar.application.SearchCriteria;
import com.example.winecellar.application.SortDirection;
import com.example.winecellar.application.SortField;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineLimits;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.AuditEvent;
import com.example.winecellar.domain.Rating;
import com.example.winecellar.domain.User;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.domain.Wine.WineId;
import com.example.winecellar.domain.WineType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import java.beans.PropertyEditorSupport;
import java.io.IOException;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Controller
public class WineController {

    private final WineService wineService;
    private final LabelInterpretationService labelInterpretationService;
    private final UserRepository userRepository;
    private final AuditLog auditLog;

    public WineController(
            WineService wineService, LabelInterpretationService labelInterpretationService,
            UserRepository userRepository, AuditLog auditLog) {
        this.auditLog = auditLog;
        this.wineService = wineService;
        this.labelInterpretationService = labelInterpretationService;
        this.userRepository = userRepository;
    }

    /** Vinformulärets max för Vivino-betyget, samma gräns som servern och importen. */
    @ModelAttribute("maxVivino")
    BigDecimal maxVivino() {
        return WineLimits.MAX_VIVINO;
    }

    /** Vinformulärets tak för antalet taggar, samma som servern och importen. */
    @ModelAttribute("maxTags")
    int maxTags() {
        return WineLimits.MAX_TAGS;
    }

    /** WINE-75: NUL tas bort ur inskickade textvärden. Det unsplitValues läser går förbi editorn. */
    @InitBinder
    void removeNul(WebDataBinder binder) {
        binder.registerCustomEditor(String.class, new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(WineLimits.withoutNul(text));
            }
        });
    }

    /**
     * WINE-13: se {@link CurrentUser} för null-konventionens bakgrund -
     * logiken flyttades dit i WINE-22 när `ExportController` fick samma
     * behov, den här metoden är bara en tunn bekvämlighetswrapper så
     * befintliga anropsplatser i den här klassen slapp ändras.
     */
    private UserId currentOwner(Authentication authentication) {
        return CurrentUser.owner(authentication, userRepository);
    }

    /**
     * WINE-55: `search`/`sort`/`direction`/`wineType`/`country`/`region`/
     * `subregion`/`tag`/`name` (den sistnämnda tillagd i WINE-56, se
     * docs/adr/0024-chat-wine-mention-links.md) saknar sedan tidigare
     * `defaultValue` - annars går det inte att skilja "explicit satt av
     * användaren" från "helt frånvarande i requesten" (samma distinktion
     * `minQuantity` redan gjorde via `parseIntegerOrNull`, se nedan). Den
     * faktiskt använda filtreringen räknas ut av {@link #resolveFilter},
     * som slår ihop requestens explicita parametrar med sessionens
     * ihågkomna filter (se ADR 0023) - INNAN {@link #populateWineListModel}
     * (oförändrad sedan tidigare) anropas med de färdiga, effektiva
     * värdena.
     */
    @GetMapping("/")
    public String wineCellar(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) SortField sort,
            @RequestParam(required = false) SortDirection direction,
            @RequestParam(required = false) Set<String> wineType,
            @RequestParam MultiValueMap<String, String> params,
            @RequestParam(required = false) String minQuantity,
            @RequestParam(required = false) String reset,
            @RequestHeader(value = "HX-Request", required = false) String hxRequest,
            HttpServletRequest request,
            Model model, Authentication authentication) {
        User currentUser = CurrentUser.find(authentication, userRepository);
        RememberedFilter filter = resolveFilter(
                request, reset, search, sort, direction, wineType,
                filterValues(params, "country"), filterValues(params, "region"), filterValues(params, "subregion"),
                filterValues(params, "tag"), filterValues(params, "name"));
        populateWineListModel(
                model, filter.search(), filter.sort(), filter.direction(),
                filter.wineType(), filter.country(), filter.region(), filter.subregion(), filter.tag(), filter.name(),
                minQuantity, currentUser);
        // WINE-60: en bar "/" (t.ex. efter en redirect) visar bara listan och är ingen sökning.
        boolean filterSubmitted = search != null || (sort != null && direction != null) || wineType != null
                || minQuantity != null
                || Stream.of("country", "region", "subregion", "tag", "name").anyMatch(params::containsKey);
        logSearch(request.getSession(), authentication, filter, minQuantity, currentUser, filterSubmitted);
        return "true".equals(hxRequest) ? "vinkallare :: lista" : "vinkallare";
    }

    private static final String SESSION_KEY_SHOWN_FILTER = "shownFilterText";

    /**
     * SEARCH i auditloggen (WINE-60, se ADR 0032). Verktygsraden skickar alla fält vid varje
     * ändring, även ett sorteringsbyte, så en sökning loggas bara när det inskickade filtret
     * skiljer sig från det som senast visades i sessionen och inte är tomt.
     */
    private void logSearch(HttpSession session, Authentication authentication, RememberedFilter filter,
                           String minQuantity, User currentUser, boolean filterSubmitted) {
        Integer explicitMinQuantity = parseIntegerOrNull(minQuantity);
        Integer activeMinQuantity = explicitMinQuantity == null
                || explicitMinQuantity == currentUser.defaultMinQuantityFilter() ? null : explicitMinQuantity;
        String shown = SearchFilterText.of(filter.search(), filter.wineType(), filter.country(), filter.region(),
                filter.subregion(), filter.tag(), filter.name(), activeMinQuantity);
        Object previous = session.getAttribute(SESSION_KEY_SHOWN_FILTER);
        session.setAttribute(SESSION_KEY_SHOWN_FILTER, shown);
        if (filterSubmitted && !shown.isEmpty() && !Objects.equals(shown, previous)) {
            auditLog.success(authentication.getName(), AuditEvent.Action.SEARCH, shown);
        }
    }

    /**
     * Parameterns värden som de skickades, eller null om den saknas (WINE-77/WINE-80): bundna till en
     * samling delar Spring ett ensamt värde vid kommatecken, och taggar, ursprung och vinnamn får
     * innehålla komma.
     */
    private static List<String> unsplitValues(MultiValueMap<String, String> params, String param) {
        List<String> values = params.get(param);
        return values == null ? null : values.stream().map(WineLimits::withoutNul).toList();
    }

    /** En filterfacetts valda värden. Ett ensamt tomt värde ({@code ?tag=}) betyder inget valt. */
    private static Set<String> filterValues(MultiValueMap<String, String> params, String param) {
        List<String> values = unsplitValues(params, param);
        if (values == null) {
            return null;
        }
        return values.equals(List.of("")) ? Set.of() : new LinkedHashSet<>(values);
    }

    private static final String SESSION_KEY_REMEMBERED_FILTER = "rememberedWineFilter";

    /**
     * WINE-55 ("Kom ihåg filtrering", se ADR 0023): en vald filtrering ska
     * finnas kvar tills användaren aktivt ändrar den, oberoende av mellanliggande
     * besök på andra sidor (Inställningar, redigera vin, ...) - sessionsbunden,
     * inte databaspersisterad (till skillnad från `minQuantity`s eget,
     * redan existerande {@code defaultMinQuantityFilter}, som är oförändrat
     * och hanteras separat i {@link #populateWineListModel}).
     * <p>
     * Två helt skilda vägar hit, avgjorda av om {@code sort}/{@code direction}
     * är satta i requesten:
     * <ul>
     *     <li>{@code sort}/{@code direction} SAKNAS BÅDA - en "bar" navigering
     *     (redirect efter tillägg/redigering/borttagning, "Avbryt"-länken i
     *     formuläret, en typad/bokmärkt URL). Varje enskilt fält faller för
     *     sig tillbaka på sessionens ihågkomna värde om requesten själv
     *     saknar just det fältet - en explicit queryparameter (t.ex. en
     *     delad länk med bara {@code ?search=...}) åsidosätter ändå alltid
     *     bara sitt EGET fält, resten hämtas ur minnet.</li>
     *     <li>{@code sort} OCH {@code direction} är BÅDA satta -
     *     verktygsradens formulär (hx-trigger="change") och chipsens
     *     borttagningslänkar (se {@link SearchView#urlWithout}) bygger
     *     BÅDA alltid om HELA verktygsradens tillstånd och skickar
     *     {@code sort}/{@code direction} tillsammans, oavsett vilket
     *     enskilt fält som faktiskt ändrades - en sådan request är alltså
     *     redan en fullständig, avsiktlig beskrivning av ALLA fält (en
     *     frånvarande facett betyder "inga kryssrutor markerade", inte
     *     "rör inte det här fältet"). Den ersätter därför HELA det
     *     ihågkomna filtret rakt av, i stället för att slås ihop fält för
     *     fält - annars hade t.ex. en avmarkerad sista kryssrutan i en
     *     facett varit omöjlig att spara (frånvaron av facettparametern
     *     hade tolkats som "obestämd", inte "tom", och minnet hade tyst
     *     återställt den borttagna markeringen). Kravet på BÅDA fälten
     *     (inte bara ettdera) håller det här villkoret konsekvent med
     *     grenens generella princip att en enskild explicit
     *     queryparameter bara åsidosätter sitt eget fält - annars hade
     *     t.ex. en framtida länk som bara satte sorteringsfältet
     *     oavsiktligt kunnat nollställa hela det ihågkomna filtret.</li>
     * </ul>
     * {@code reset=true} (satt av "Rensa filter"/"Rensa sökning och
     * filter"-länkarna i vinkallare.html, och av AI-chattens "visa dessa
     * viner i vinlistan"-länk, se {@code name} nedan) tömmer sessionens
     * minne helt - utan den signalen hade de länkarna (som annars pekar på
     * en helt parameterlös {@code /}) bara återställt exakt samma filter de
     * skulle ta bort. {@code reset=true} betyder alltså "utgå från
     * standardvärdena i stället för sessionens minne", INTE "ignorera
     * övriga queryparametrar på samma request" (granskningsfynd, WINE-56) -
     * en request kan kombinera {@code reset=true} med en egen, explicit
     * parameter (t.ex. AI-chattens länk, som skickar {@code reset=true}
     * TILLSAMMANS med en uppsättning {@code name}-parametrar för att visa
     * exakt de nämnda vinerna, oavsett vad som råkade vara aktivt filtrerat
     * sedan innan) - en sådan parameter tillämpas då på samma sätt som i
     * den vanliga fält-för-fält-grenen nedan, fast med
     * {@link RememberedFilter#defaults()} som bas istället för sessionens
     * ihågkomna värde. De två befintliga "Rensa"-länkarna bär aldrig några
     * andra parametrar, så deras beteende är oförändrat: reset=true utan
     * några andra parametrar ger exakt standardvärdena, precis som innan.
     */
    private RememberedFilter resolveFilter(
            HttpServletRequest request, String reset,
            String search, SortField sort, SortDirection direction,
            Set<String> wineType, Set<String> country, Set<String> region, Set<String> subregion, Set<String> tag,
            Set<String> name) {
        HttpSession session = request.getSession();
        boolean resetting = "true".equals(reset);
        if (resetting) {
            session.removeAttribute(SESSION_KEY_REMEMBERED_FILTER);
        }

        RememberedFilter effective;
        if (sort != null && direction != null) {
            effective = new RememberedFilter(
                    search, sort != null ? sort : SortField.NAME, direction != null ? direction : SortDirection.ASCENDING,
                    emptyIfNull(wineType), emptyIfNull(country), emptyIfNull(region), emptyIfNull(subregion), emptyIfNull(tag),
                    emptyIfNull(name));
        } else {
            RememberedFilter remembered = resetting ? null : (RememberedFilter) session.getAttribute(SESSION_KEY_REMEMBERED_FILTER);
            RememberedFilter base = remembered != null ? remembered : RememberedFilter.defaults();
            effective = new RememberedFilter(
                    search != null ? search : base.search(),
                    sort != null ? sort : base.sort(),
                    direction != null ? direction : base.direction(),
                    wineType != null ? wineType : base.wineType(),
                    country != null ? country : base.country(),
                    region != null ? region : base.region(),
                    subregion != null ? subregion : base.subregion(),
                    tag != null ? tag : base.tag(),
                    name != null ? name : base.name());
        }
        session.setAttribute(SESSION_KEY_REMEMBERED_FILTER, effective);
        return effective;
    }

    /**
     * Se {@link #resolveFilter} - `Serializable` eftersom allt annat som
     * läggs i `HttpSession` normalt förväntas kunna serialiseras (t.ex. om
     * containern någon gång konfigureras att persistera sessioner), även om
     * inget i projektet idag faktiskt kräver det.
     */
    private record RememberedFilter(
            String search, SortField sort, SortDirection direction,
            Set<String> wineType, Set<String> country, Set<String> region, Set<String> subregion, Set<String> tag,
            Set<String> name
    ) implements Serializable {
        static RememberedFilter defaults() {
            return new RememberedFilter(null, SortField.NAME, SortDirection.ASCENDING, Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of());
        }
    }

    /**
     * Bygger vinlistans modell utifrån aktuellt sök-/filter-/
     * sorteringstillstånd - anropas av GET /. Hade tidigare en andra
     * anropsplats (DELETE /wines/{id}, den htmx-baserade "Ta bort"-
     * knappen), flyttad till en vanlig POST+redirect i WINE-44 (se
     * deleteWine) - kvar som en egen metod ändå, inte inlinead i
     * wineCellar, ifall en framtida anropsplats tillkommer.
     *
     * Tar emot ett redan uppslaget {@code User} istället för
     * {@link Authentication} eftersom {@link #wineCellar} redan behöver
     * slå upp användarens hela post (id OCH sparat minQuantity-
     * standardval) innan den anropar hit (WINE-41-granskning).
     */
    private void populateWineListModel(
            Model model, String search, SortField sort, SortDirection direction,
            Set<String> wineType, Set<String> country, Set<String> region, Set<String> subregion, Set<String> tag,
            Set<String> name,
            String minQuantity, User currentUser) {
        Set<String> selectedWineTypes = emptyIfNull(wineType);
        Set<String> selectedCountries = emptyIfNull(country);
        Set<String> selectedRegions = emptyIfNull(region);
        Set<String> selectedSubregions = emptyIfNull(subregion);
        Set<String> selectedTags = emptyIfNull(tag);
        Set<String> selectedNames = emptyIfNull(name);
        UserId owner = currentUser.id();

        /*
         * WINE-41: en explicit minQuantity-queryparameter (bokmärke, delad
         * länk, eller ett aktivt val i filterpanelen för den här sessionen)
         * åsidosätter alltid den inloggade användarens sparade default -
         * samma princip som sort/direction redan följer. Utan parametern
         * faller vyn tillbaka till användarens eget val från Inställningar
         * (default 1 för ett nytt konto, se User.defaultMinQuantityFilter).
         */
        Integer explicitMinQuantity = parseIntegerOrNull(minQuantity);
        int savedMinQuantity = currentUser.defaultMinQuantityFilter();
        int effectiveMinQuantity = explicitMinQuantity != null ? explicitMinQuantity : savedMinQuantity;
        boolean minQuantityFilterActive = effectiveMinQuantity != savedMinQuantity;

        SearchCriteria criteria = SearchCriteria.builder()
                .searchTerm(search)
                .sortField(sort).sortDirection(direction)
                .wineTypes(selectedWineTypes.stream().map(WineType::valueOf).collect(Collectors.toSet()))
                .countries(selectedCountries)
                .regions(selectedRegions)
                .subregions(selectedSubregions)
                .tags(selectedTags)
                .names(selectedNames)
                .minQuantity(effectiveMinQuantity)
                .build();
        List<Wine> result = wineService.search(criteria, owner);
        List<OriginNode> originTree = wineService.originTree(owner);
        ExpandedNodes expanded = calculateExpandedNodes(originTree, selectedRegions, selectedSubregions);
        SearchView searchView = new SearchView(search, sort, direction, selectedWineTypes, selectedCountries, selectedRegions, selectedSubregions, selectedTags, selectedNames);

        model.addAttribute("wines", result);
        model.addAttribute("totalCount", wineService.listWines(owner).size());
        model.addAttribute("search", search == null ? "" : search);
        model.addAttribute("sortFields", SortField.values());
        model.addAttribute("sort", sort);
        model.addAttribute("direction", direction);
        model.addAttribute("selectedWineTypes", selectedWineTypes);
        model.addAttribute("originTree", originTree);
        model.addAttribute("selectedCountries", selectedCountries);
        model.addAttribute("selectedRegions", selectedRegions);
        model.addAttribute("selectedSubregions", selectedSubregions);
        model.addAttribute("expandedCountries", expanded.countries());
        model.addAttribute("expandedRegions", expanded.regions());
        model.addAttribute("allTags", wineService.distinctTags(owner));
        model.addAttribute("selectedTags", selectedTags);
        model.addAttribute("selectedNames", selectedNames);
        model.addAttribute("minQuantity", effectiveMinQuantity);
        model.addAttribute("minQuantityFilterActive", minQuantityFilterActive);
        model.addAttribute("chips", buildChips(searchView));
    }

    private static Set<String> emptyIfNull(Set<String> value) {
        return value == null ? Set.of() : value;
    }

    private static final Map<String, String> WINE_TYPE_LABEL = Map.of(
            "RED", "Rött",
            "WHITE", "Vitt",
            "ROSE", "Rosé",
            "ORANGE", "Orange",
            "SPARKLING", "Mousserande",
            "FORTIFIED", "Starkvin"
    );

    /**
     * En "chip" per aktivt sök-/filtervärde (Detta är den enda extra biten
     * utöver vad som diskuterades under mockup-godkännandet - flaggad då
     * som ett tillägg, byggd nu på användarens begäran). Varje chip länkar
     * till exakt samma vy MINUS det enskilda värdet - en vanlig
     * `<a href>`, inte htmx: chippens borttagning måste uppdatera hela
     * verktygsraden (kryssrutor, sökfält) också, inte bara listan, och de
     * ligger utanför #vinlista-fragmentet som en htmx-swap annars hade
     * varit begränsad till.
     */
    private static List<Chip> buildChips(SearchView searchView) {
        List<Chip> chips = new ArrayList<>();
        if (searchView.search() != null && !searchView.search().isBlank()) {
            chips.add(new Chip(searchTermLabel(searchView.search()), searchView.urlWithout("search", null)));
        }
        for (String wineType : searchView.wineTypes()) {
            chips.add(new Chip(WINE_TYPE_LABEL.getOrDefault(wineType, wineType), searchView.urlWithout("wineType", wineType)));
        }
        for (String country : searchView.countries()) {
            chips.add(new Chip(country, searchView.urlWithout("country", country)));
        }
        for (String region : searchView.regions()) {
            chips.add(new Chip(region, searchView.urlWithout("region", region)));
        }
        for (String subregion : searchView.subregions()) {
            chips.add(new Chip(subregion, searchView.urlWithout("subregion", subregion)));
        }
        for (String tag : searchView.tags()) {
            chips.add(new Chip(tag, searchView.urlWithout("tag", tag)));
        }
        for (String name : searchView.names()) {
            chips.add(new Chip(name, searchView.urlWithout("name", name)));
        }
        return chips;
    }

    /**
     * Sökningen (`plainto_tsquery`) kräver OCH mellan flera ord, inte en
     * sammanhängande fras - citationstecken runt hela frasen (tidigare
     * variant) antydde därför något striktare än vad som faktiskt sker.
     * "+" mellan orden signalerar OCH utan att kräva förklarande text i
     * det trånga chip-utrymmet.
     */
    private static String searchTermLabel(String search) {
        return "Sök: " + String.join(" + ", search.trim().split("\\s+"));
    }

    private record Chip(String label, String removeUrl) {
    }

    /**
     * Nuvarande sök-/filter-/sorteringstillstånd, med förmågan att bygga
     * en URL för "samma vy, men utan det här enskilda värdet" - det
     * chipsen länkar till. facet/value är null-säkra: facet == "search"
     * utelämnar sökordet oavsett värde, annars tas bara det angivna
     * värdet bort ur just den facettens set - övriga värden i samma
     * facett (och alla andra facetter) behålls oförändrade.
     */
    private record SearchView(
            String search, SortField sort, SortDirection direction,
            Set<String> wineTypes, Set<String> countries, Set<String> regions, Set<String> subregions, Set<String> tags,
            Set<String> names
    ) {
        String urlWithout(String facet, String value) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/");
            if (search != null && !search.isBlank() && !"search".equals(facet)) {
                builder.queryParam("search", search);
            }
            builder.queryParam("sort", sort.name());
            builder.queryParam("direction", direction.name());
            addAllExcept(builder, "wineType", wineTypes, facet, value);
            addAllExcept(builder, "country", countries, facet, value);
            addAllExcept(builder, "region", regions, facet, value);
            addAllExcept(builder, "subregion", subregions, facet, value);
            addAllExcept(builder, "tag", tags, facet, value);
            addAllExcept(builder, "name", names, facet, value);
            return builder.build().encode().toUriString();
        }

        private static void addAllExcept(
                UriComponentsBuilder builder, String param, Set<String> values, String facet, String valueToRemove) {
            for (String v : values) {
                if (param.equals(facet) && v.equals(valueToRemove)) {
                    continue;
                }
                builder.queryParam(param, v);
            }
        }
    }

    /**
     * Vilka land-/regionnivåer i filterträdet som ska visas uppfällda vid
     * rendering - ett land fälls upp om någon av dess regioner (eller
     * någon underregion i någon av dess regioner) är vald, en region
     * fälls upp om någon av dess underregioner är vald. Annars är valda
     * region-/underregionsfilter osynliga bakom en hopfälld gren nästa
     * gång filterpanelen öppnas (upptäckt av användaren mot produktionen
     * 2026-07-21).
     */
    private static ExpandedNodes calculateExpandedNodes(
            List<OriginNode> tree, Set<String> selectedRegions, Set<String> selectedSubregions) {
        Set<String> countries = new HashSet<>();
        Set<String> regions = new HashSet<>();
        for (OriginNode country : tree) {
            boolean countryHasSelectedChild = false;
            for (OriginNode region : country.children()) {
                boolean hasSelectedSubregion = region.children().stream()
                        .anyMatch(subregion -> selectedSubregions.contains(subregion.name()));
                if (hasSelectedSubregion) {
                    regions.add(region.name());
                }
                if (selectedRegions.contains(region.name()) || hasSelectedSubregion) {
                    countryHasSelectedChild = true;
                }
            }
            if (countryHasSelectedChild) {
                countries.add(country.name());
            }
        }
        return new ExpandedNodes(countries, regions);
    }

    private record ExpandedNodes(Set<String> countries, Set<String> regions) {
    }

    @GetMapping("/wines/nytt")
    public String newWineForm(Model model, Authentication authentication) {
        Wine wine = emptyDraft();
        model.addAttribute("wine", wine);
        model.addAttribute("ratings", Rating.values());
        model.addAttribute("ownRatingFromScale", currentOwnRatingFromScale(authentication));
        model.addAttribute("ownRatingUnmatched", isOwnRatingUnmatched(wine));
        model.addAttribute("tagSuggestions", wineService.distinctTags(currentOwner(authentication)));
        return "vin-formular";
    }

    /**
     * WINE-50: styr om vin-formular.html erbjuder "Eget betyg" som en
     * dropdown (munskänkarnas 29 etiketter) eller ett fritextfält -
     * påverkar ALDRIG hur ett inskickat värde tolkas/sparas (se
     * applyFormFields), bara vad formuläret RENDERAR.
     */
    private boolean currentOwnRatingFromScale(Authentication authentication) {
        return CurrentUser.ownRatingFromScale(authentication, userRepository);
    }

    /**
     * Granskningsfynd (kodgranskning av PR #32): ett vin kan ha ett
     * `ownRating` som INTE matchar någon av munskänkarnas 29 etiketter -
     * antingen sparat innan den här inställningen fanns, eller skrivet i
     * fritextläge innan kontot bytte till dropdown-läge. Utan det här
     * hade dropdownen tyst fallit tillbaka till "Inget betyg", och en
     * oförändrad sparning (användaren rörde aldrig betygsfältet) hade då
     * tyst nollat ut det tidigare värdet - se vin-formular.html, som
     * lägger till ett extra alternativ för just det här fallet, förvalt
     * så att en oförändrad sparning bevarar värdet.
     */
    private static boolean isOwnRatingUnmatched(Wine wine) {
        String ownRating = wine.ownRating();
        return ownRating != null && Arrays.stream(Rating.values()).noneMatch(r -> r.label().equals(ownRating));
    }

    /**
     * Tolkar ett foto av en etikett till ett osparat utkast (WINE-5) -
     * renderar om samma formulär, förifyllt med det som kunde
     * läsas/härledas, istället för att spara något (se
     * LabelInterpretationService/docs/adr/0012). Bara relevant vid
     * TILLÄGG av ett nytt vin, inte redigering - därför ingen motsvarande
     * rutt kopplad till redigeringsformuläret.
     */
    @PostMapping("/wines/tolka-etikett")
    public String interpretLabel(
            @RequestParam("bild") MultipartFile image, Model model, Authentication authentication) throws IOException {
        // Fail-closed FÖRE det betalda LLM-anropet (WINE-63): en raderad användare får inte utlösa det.
        UserId owner = currentOwner(authentication);
        LabelInterpretationResult result = labelInterpretationService.interpret(image.getBytes(), image.getContentType());
        Wine wine;
        if (result instanceof LabelInterpretationResult.Interpreted interpreted) {
            wine = interpreted.draft();
            model.addAttribute("interpretedFields", interpreted.interpretedFields());
            model.addAttribute("interpretedFieldLabels", interpretedFieldLabels(interpreted.interpretedFields()));
        } else {
            wine = emptyDraft();
            model.addAttribute("labelInterpretationFailed", true);
        }
        auditLog.record(authentication.getName(), AuditEvent.Action.PHOTO_WINE, null,
                result instanceof LabelInterpretationResult.Interpreted
                        ? AuditEvent.Outcome.SUCCESS : AuditEvent.Outcome.FAILURE);
        model.addAttribute("wine", wine);
        model.addAttribute("ratings", Rating.values());
        model.addAttribute("ownRatingFromScale", currentOwnRatingFromScale(authentication));
        model.addAttribute("ownRatingUnmatched", isOwnRatingUnmatched(wine));
        model.addAttribute("tagSuggestions", wineService.distinctTags(owner));
        return "vin-formular";
    }

    /**
     * Ett tomt, osparat utkast till "nytt vin"-formuläret - antal förifyllt
     * med 1 (ADR 0016: antal är obligatoriskt, löst i formuläret med ett
     * förifyllt standardvärde istället för en valideringsspärr).
     */
    private static Wine emptyDraft() {
        return Wine.builder().quantity(1).build();
    }

    private static final List<String> INTERPRETED_FIELD_ORDER = List.of("name", "producer", "vintage", "country", "region");

    private static final Map<String, String> INTERPRETED_FIELD_LABEL = Map.of(
            "name", "Namn",
            "producer", "Producent",
            "vintage", "Årgång",
            "country", "Land",
            "region", "Region"
    );

    /**
     * Statusmeddelandet "Fyllde i: ..." (WINE-8) - en fast fältordning
     * istället för `interpretedFields`s egen iterationsordning (ett
     * `HashSet`, se LabelInterpretationService), så att meddelandet blir
     * deterministiskt oavsett vilka fält som råkade tolkas.
     */
    private static String interpretedFieldLabels(Set<String> interpretedFields) {
        return INTERPRETED_FIELD_ORDER.stream()
                .filter(interpretedFields::contains)
                .map(INTERPRETED_FIELD_LABEL::get)
                .collect(Collectors.joining(", "));
    }

    @PostMapping("/wines")
    public String addWine(
            @RequestParam String name,
            @RequestParam(required = false) String wineType,
            @RequestParam(required = false) String producer,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String subregion,
            @RequestParam(required = false) String grapes,
            @RequestParam(required = false) String vintage,
            @RequestParam(required = false) String purchaseDate,
            @RequestParam(required = false) String price,
            @RequestParam(required = false) String quantity,
            @RequestParam(required = false) String purchaseReason,
            @RequestParam(required = false) String tastingNotes,
            @RequestParam(required = false) String ownRating,
            @RequestParam(required = false) String systembolagetProductNumber,
            @RequestParam(required = false) String systembolagetDescription,
            @RequestParam(required = false) String munskankarnaReview,
            @RequestParam(required = false) String munskankarnaRating,
            @RequestParam(required = false) String vivinoRating,
            @RequestParam(required = false) String otherReference,
            @RequestParam(required = false) String location,
            @RequestParam MultiValueMap<String, String> form,
            @RequestParam(value = "bild", required = false) MultipartFile image,
            @RequestParam(required = false) String confirmAdd,
            Model model, Authentication authentication, RedirectAttributes redirectAttributes
    ) throws IOException {
        UserId owner = currentOwner(authentication);
        WineFormErrors errors = new WineFormErrors();
        Wine.Builder builder = applyFormFields(Wine.builder(), errors,
                name, wineType, producer, country, region, subregion, grapes, vintage,
                purchaseDate, price, quantity, purchaseReason, tastingNotes, ownRating,
                systembolagetProductNumber, systembolagetDescription, munskankarnaReview,
                munskankarnaRating, vivinoRating, otherReference, location, unsplitValues(form, "tags")
        );
        if (!errors.isEmpty()) {
            return renderInvalidForm(model, builder.owner(owner).build(), null, errors, image, owner, authentication);
        }
        Wine candidate = withImageIfProvided(builder, image).owner(owner).build();

        if (!"true".equals(confirmAdd)) {
            DuplicateCheck duplicateCheck = wineService.checkForDuplicate(candidate, owner);
            boolean ownRatingFromScale = currentOwnRatingFromScale(authentication);
            if (duplicateCheck instanceof DuplicateCheck.FullDuplicate full) {
                return renderDuplicateWarning(model, candidate, full.existing(), true, ownRatingFromScale, wineService.distinctTags(owner));
            }
            if (duplicateCheck instanceof DuplicateCheck.PartialDuplicate partial) {
                return renderDuplicateWarning(model, candidate, partial.existing(), false, ownRatingFromScale, wineService.distinctTags(owner));
            }
        }
        wineService.save(candidate);
        auditLog.success(authentication.getName(), AuditEvent.Action.CREATE_WINE, candidate.name());
        redirectAttributes.addFlashAttribute("feedback", "Vin tillagt");
        return "redirect:/";
    }

    /**
     * Renderar om samma formulär (utan redirect) med en varningsruta i
     * stället för att spara - WINE-6. `candidate` är det ifyllda, ännu
     * osparade vinet (utan id), så användaren kan antingen ändra ett fält
     * och skicka in igen, eller (bara vid en möjlig, inte fullständig,
     * dubblett) bekräfta att det ska sparas som ett nytt vin ändå via
     * "confirmAdd"-knappen i vin-formular.html.
     */
    private static String renderDuplicateWarning(
            Model model, Wine candidate, Wine existing, boolean fullDuplicate, boolean ownRatingFromScale,
            List<String> tagSuggestions) {
        model.addAttribute("wine", candidate);
        model.addAttribute("ratings", Rating.values());
        model.addAttribute("ownRatingFromScale", ownRatingFromScale);
        model.addAttribute("ownRatingUnmatched", isOwnRatingUnmatched(candidate));
        model.addAttribute("duplicateExisting", existing);
        model.addAttribute("duplicateIsFull", fullDuplicate);
        model.addAttribute("tagSuggestions", tagSuggestions);
        return "vin-formular";
    }

    /**
     * Renderar om formuläret när något värde inte går att spara (WINE-74): inget sparas, allt
     * ifyllt ligger kvar. `draft` får aldrig den nyss valda bilden - webbläsaren kan inte fylla i
     * filfältet igen, så den måste väljas om. `savedName` är det sparade vinets namn (null vid
     * tillägg), för rubrik och raderingsdialog i stället för det ännu osparade namnet.
     */
    private String renderInvalidForm(
            Model model, Wine draft, String savedName, WineFormErrors errors, MultipartFile image,
            UserId owner, Authentication authentication) {
        model.addAttribute("wine", draft);
        model.addAttribute("savedName", savedName);
        model.addAttribute("fieldErrors", errors.messages());
        model.addAttribute("rawValues", errors.rawValues());
        model.addAttribute("textFields", errors.textFields());
        model.addAttribute("imageMustBeReselected", image != null && !image.isEmpty());
        model.addAttribute("ratings", Rating.values());
        model.addAttribute("ownRatingFromScale", currentOwnRatingFromScale(authentication));
        model.addAttribute("ownRatingUnmatched", isOwnRatingUnmatched(draft));
        model.addAttribute("tagSuggestions", wineService.distinctTags(owner));
        return "vin-formular";
    }

    /**
     * Ökar antalet på det befintliga vinet med 1 - det ena av de två
     * valen i dubblettvarningen (WINE-6), inte en återinförd generell
     * "ändra antal"-rutt (den togs medvetet bort, se CLAUDE.md) eftersom
     * den här bara någonsin lägger till exakt en flaska, från en specifik
     * varningsdialog.
     */
    @PostMapping("/wines/{id}/dubblett-oka-antal")
    public String increaseQuantityForDuplicate(
            @PathVariable Long id, Authentication authentication, RedirectAttributes redirectAttributes) {
        Wine updated = wineService.increaseQuantity(new WineId(id), currentOwner(authentication));
        auditLog.success(authentication.getName(), AuditEvent.Action.UPDATE_WINE, updated.name());
        redirectAttributes.addFlashAttribute("feedback", "Antalet ökat med 1");
        return "redirect:/";
    }

    /**
     * Tar bort ett vin permanent (WINE-44) - flyttad hit från vinlistans
     * tidigare htmx-baserade "Ta bort"-knapp (en direkt DELETE-request som
     * renderade om #vinlista-fragmentet i samma svar, se CLAUDE.md/
     * devlog för historiken). Redigera-sidan (vin-formular.html, "Farlig
     * zon") är ingen htmx-fragmentkontext, så det här är en vanlig
     * formulärinskickning i stället: POST, redirect till startsidan
     * efteråt, med samma flash-feedback-mönster som addWine/saveEdit.
     * Aktivt filter/sökning/sortering återställs alltså till
     * standardläget efter en borttagning nu - annorlunda än den gamla
     * mekanismen, men en naturlig konsekvens av att man kommer hit från
     * en helt annan sida (redigeringsformuläret), inte från själva
     * vinlistan.
     */
    @PostMapping("/wines/{id}/radera")
    public String deleteWine(@PathVariable Long id, Authentication authentication, RedirectAttributes redirectAttributes) {
        wineService.removeWine(new WineId(id), currentOwner(authentication)).ifPresent(removed ->
                auditLog.success(authentication.getName(), AuditEvent.Action.DELETE_WINE, removed.name()));
        redirectAttributes.addFlashAttribute("feedback", "Vin borttaget");
        return "redirect:/";
    }

    @GetMapping("/wines/{id}/bild")
    @ResponseBody
    public ResponseEntity<byte[]> showImage(@PathVariable Long id, Authentication authentication) {
        Wine wine = wineService.findById(new WineId(id), currentOwner(authentication))
                .filter(Wine::hasImage)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(wine.imageMimeType()))
                .body(wine.image());
    }

    @GetMapping("/wines/{id}/redigera")
    public String editForm(@PathVariable Long id, Model model, Authentication authentication) {
        Wine wine = wineService.findById(new WineId(id), currentOwner(authentication))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("wine", wine);
        model.addAttribute("ratings", Rating.values());
        model.addAttribute("ownRatingFromScale", currentOwnRatingFromScale(authentication));
        model.addAttribute("ownRatingUnmatched", isOwnRatingUnmatched(wine));
        model.addAttribute("tagSuggestions", wineService.distinctTags(currentOwner(authentication)));
        return "vin-formular";
    }

    @PostMapping("/wines/{id}/redigera")
    public String saveEdit(
            @PathVariable Long id,
            @RequestParam String name,
            @RequestParam(required = false) String wineType,
            @RequestParam(required = false) String producer,
            @RequestParam(required = false) String country,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String subregion,
            @RequestParam(required = false) String grapes,
            @RequestParam(required = false) String vintage,
            @RequestParam(required = false) String purchaseDate,
            @RequestParam(required = false) String price,
            @RequestParam(required = false) String quantity,
            @RequestParam(required = false) String purchaseReason,
            @RequestParam(required = false) String tastingNotes,
            @RequestParam(required = false) String ownRating,
            @RequestParam(required = false) String systembolagetProductNumber,
            @RequestParam(required = false) String systembolagetDescription,
            @RequestParam(required = false) String munskankarnaReview,
            @RequestParam(required = false) String munskankarnaRating,
            @RequestParam(required = false) String vivinoRating,
            @RequestParam(required = false) String otherReference,
            @RequestParam(required = false) String location,
            @RequestParam MultiValueMap<String, String> form,
            @RequestParam(value = "bild", required = false) MultipartFile image,
            Model model, Authentication authentication, RedirectAttributes redirectAttributes
    ) throws IOException {
        UserId owner = currentOwner(authentication);
        Wine existing = wineService.findById(new WineId(id), owner)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        WineFormErrors errors = new WineFormErrors();
        Wine.Builder wine = applyFormFields(existing.toBuilder(), errors,
                name, wineType, producer, country, region, subregion, grapes, vintage,
                purchaseDate, price, quantity, purchaseReason, tastingNotes, ownRating,
                systembolagetProductNumber, systembolagetDescription, munskankarnaReview,
                munskankarnaRating, vivinoRating, otherReference, location, unsplitValues(form, "tags")
        );
        if (!errors.isEmpty()) {
            return renderInvalidForm(model, wine.build(), existing.name(), errors, image, owner, authentication);
        }
        Wine edited = withImageIfProvided(wine, image).build();
        wineService.save(edited);
        auditLog.success(authentication.getName(), AuditEvent.Action.UPDATE_WINE, edited.name());
        redirectAttributes.addFlashAttribute("feedback", "Ändringar sparade");
        return "redirect:/";
    }

    /**
     * Bilduppladdning är en del av samma formulär/spara-anrop som allt annat
     * nu (inte längre en separat POST /wines/{id}/bild) - ett tomt/oifyllt
     * filfält ska inte nolla ut en redan sparad bild, så bara ett faktiskt
     * valt filnamn (MultipartFile.isEmpty() == false) sätter image/
     * imageMimeType. Annars behåller Builder:n vad den redan hade (null vid
     * tillägg, befintlig bild vid redigering utan ny fil).
     */
    private static Wine.Builder withImageIfProvided(Wine.Builder builder, MultipartFile image) throws IOException {
        if (image != null && !image.isEmpty()) {
            return builder.image(image.getBytes()).imageMimeType(image.getContentType());
        }
        return builder;
    }

    /**
     * Delad av addWine och saveEdit - båda formulären har samma
     * fält, skillnaden är bara vilken Builder de startar från (tom vid
     * tillägg, befintligt.toBuilder() vid redigering). Tar emot ALLA fält
     * som rå String och tolkar dem själv istället för att låta Spring
     * binda direkt till WineType/Integer/Rating/LocalDate/BigDecimal - ett
     * tomt formulärfält blir annars en tom sträng som Spring försöker
     * binda rakt av och kraschar på, inte null. Samma sorts hantering som
     * WineRowParser gör för Excel-celler. Namn är sedan 2026-07-22 det enda
     * obligatoriska fältet (se CLAUDE.md), och sedan ADR 0016 är
     * quantity ett andra obligatoriskt fält - löst med ett förifyllt
     * standardvärde i formuläret (se emptyDraft()) snarare än en
     * valideringsspärr, så antalet blir 1 om fältet ändå kommer in tomt.
     * Övriga fält tolkas alla till null om blanka, inklusive
     * wineType/vintage/producer/country/location som tidigare krävdes
     * ifyllda. Värden som inte kan sparas samlas i `errors` (WINE-74, se
     * {@link WineFormErrors}) - anroparen får då inte spara det byggda vinet.
     *
     * `ownRating` (WINE-50) sparas rakt av som text, oavsett om formuläret
     * visade en dropdown eller ett fritextfält (se
     * User.ownRatingFromScale/vin-formular.html) - till skillnad från
     * `munskankarnaRating`, som fortfarande tolkas som ett `Rating`-namn.
     *
     * `tags` (WINE-51): vin-formular.html postar en kryssruta per tagg
     * (`name="tags"`). Värdena läses med {@link #unsplitValues}, och
     * normalizeTags rensar och deduplicerar.
     */
    private static Wine.Builder applyFormFields(
            Wine.Builder builder, WineFormErrors errors,
            String name, String wineType, String producer, String country,
            String region, String subregion, String grapes,
            String vintage, String purchaseDate, String price, String quantity,
            String purchaseReason, String tastingNotes, String ownRating,
            String systembolagetProductNumber, String systembolagetDescription,
            String munskankarnaReview, String munskankarnaRating, String vivinoRating,
            String otherReference, String location, List<String> tags
    ) {
        errors.text("name", trimName(name), "Namnet");
        Integer parsedQuantity = errors.quantity(quantity);
        return builder
                .name(trimName(name)).wineType(errors.wineType(wineType))
                .producer(errors.text("producer", producer, "Producenten"))
                .country(errors.text("country", country, "Landet"))
                .region(errors.freeText("region", region))
                .subregion(errors.freeText("subregion", subregion))
                .grapes(errors.freeText("grapes", grapes))
                .vintage(errors.vintage(vintage)).purchaseDate(errors.purchaseDate(purchaseDate))
                .price(errors.price(price))
                .quantity(parsedQuantity == null ? 1 : parsedQuantity)
                .purchaseReason(errors.freeText("purchaseReason", purchaseReason))
                .tastingNotes(errors.freeText("tastingNotes", tastingNotes))
                .ownRating(errors.freeText("ownRating", ownRating))
                .systembolagetProductNumber(errors.text(
                        "systembolagetProductNumber", systembolagetProductNumber, "Produktnumret"))
                .systembolagetDescription(errors.freeText("systembolagetDescription", systembolagetDescription))
                .munskankarnaReview(errors.freeText("munskankarnaReview", munskankarnaReview))
                .munskankarnaRating(errors.rating(munskankarnaRating))
                .vivinoRating(errors.vivinoRating(vivinoRating))
                .otherReference(errors.freeText("otherReference", otherReference))
                .location(errors.text("location", location, "Platsen"))
                .tags(errors.tags(normalizeTags(tags)));
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    /**
     * WINE-56 (fjärde granskningsfyndet, se docs/adr/0024): trimmar
     * omgivande mellanslag ur `name` innan det sparas - ett riktigt,
     * lagrat vinnamn med ett skräp-mellanslag (t.ex. inklistrat från ett
     * kalkylblad) bröt AI-chattens exakta vinnamnsmatchning på ett sätt
     * som var mycket svårt att diagnostisera, se
     * {@link com.example.winecellar.web.ChatWineMentionLinker}. `name` är
     * i teorin nullable här (en trasig request), men annars alltid satt
     * eftersom fältet är obligatoriskt (ADR 0016) - null-säker för att
     * inte introducera ett nytt sätt att krascha.
     */
    private static String trimName(String name) {
        return name == null ? null : name.trim();
    }

    /**
     * Trimmar, filtrerar bort tomma värden, och dedupliceras
     * skiftlägesokänsligt (behåller den FÖRSTA skrivningen av en given
     * tagg) - konsekvent med klient-JS:ens (vin-formular.html) egen
     * `.toLowerCase()`-baserade dedupliceringslogik, så att t.ex.
     * "Favorit" och "favorit" inte kan sparas som två skilda taggar.
     */
    private static Set<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return Set.of();
        }
        Set<String> normalized = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        tags.stream()
                .map(String::trim)
                .filter(t -> !t.isBlank())
                .forEach(normalized::add);
        return normalized;
    }

    private static Integer parseInteger(String value) {
        return blankToNull(value) == null ? null : Integer.valueOf(value.trim());
    }

    /**
     * WINE-41: `minQuantity` är en bokmärkbar/delbar queryparameter (samma
     * princip som `sort`/`direction`) - en trasig eller manuellt redigerad
     * länk (t.ex. `?minQuantity=abc`) ska degradera snyggt till "ingen
     * explicit queryparameter", inte krascha med 500. Faller därför tillbaka
     * på {@code null} (vilket i sin tur gör att den sparade defaulten
     * används, se {@link #populateWineListModel}) istället för att låta
     * {@link NumberFormatException} spridas vidare.
     */
    private static Integer parseIntegerOrNull(String value) {
        try {
            return parseInteger(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
