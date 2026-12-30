# Utvecklingslogg (winecellar)

Detaljerad, kronologisk logg över AI-assisterat arbete i det här repot -
story för story (YouTrack, WINE-projektet), inklusive resonemang,
återvändsgränder, verifieringssteg och detaljer som inte är
arkitektoniska nog för en egen ADR (`docs/adr/`). Historiska poster
nedan är **medvetet inte uppdaterade** när senare arbete ändrar
slutsatsen - varje post speglar vad som var sant/korrekt när den
skrevs, inte nuläget. Lita på `git log`, den faktiska koden, eller
`CLAUDE.md` (som beskriver nuläget) för vad som gäller idag.

**Den här filen laddas inte automatiskt i Claude Code-sessioner** -
läs den vid behov (t.ex. för att förstå varför ett visst vägval gjordes
i detalj). Återkommande, generella lärdomar som är värda att komma ihåg
även utan att läsa hela historiken finns istället i `CLAUDE.md`s "Kända
fällor"-avsnitt.

## Domänmodell - vägval och historik

- **`WineType`** (Java-enum: RED, WHITE, ROSE, SPARKLING, FORTIFIED) och
  **betyg** (`own_rating`/`munskankarna_rating`, en enum med exakt de 29
  värdena från källfilens `Listor`-flik, t.ex.
  `"16 (15 - 17,5 Högklassigt vin)"`) är medvetet begränsade till fasta,
  slutna mängder - både som Java-enum och som `CHECK`-constraint i
  databasen. Lägg inte till en separat uppslagstabell för dessa - 29 fasta
  strängar är overengineering att normalisera bort.
  **Status: båda byggda.** Hibernate genererar automatiskt en
  `CHECK`-constraint för `wine_type`/`own_rating`/`munskankarna_rating` från
  `@Enumerated(EnumType.STRING)`, även med `ddl-auto: update` (ingen manuell
  migrering behövdes). `Rating` (`domain/Rating.java`) följer samma mönster
  som `WineType`: korta konstantnamn (`R16`, `R14_5`) som är det Postgres
  faktiskt lagrar/CHECK-constraintar, med den fulla svenska etiketten som
  ett separat `label`-fält - inte tvärtom. `Rating.fraEtikett(text)`
  normaliserar mellanslag innan matchning, eftersom källfilens
  `Listor`-flik har inkonsekvent dubbla mellanslag i några rader (uppenbara
  inmatningsfel, inte meningsfulla skillnader).
- **`WineService` har en enda `save`-metod, inte separata `addWine`/
  `updateWine`.** Domänlagret är tunt - det finns ingen skillnad
  i validering eller sidoeffekter mellan att skapa och uppdatera ett vin,
  så två identiskt implementerade metoder vore bara två namn på samma sak.
  Om det uppstår en verklig skillnad senare (t.ex. att tillägg ska vägra
  dubbletter) är det dags att spjälka upp dem igen - inte innan.
- **Bara `name` är obligatoriskt (byggt 2026-07-22, på användarens
  begäran - "årgång" var tvingande, irriterande för att snabbt kunna
  logga ett vin och fylla i resten senare).** `Wine.vintage`/
  `Wine.quantity` gick från primitiv `int` till `Integer` - motiverat
  rakt av (en primitiv kan inte representera "inget värde ännu", till
  skillnad från de redan nullable String-fälten). `WineController.
  tillämpaFormulärfält` tar nu emot ALLA fält (inklusive `wineType`/
  `producer`/`country`/`location`, som tidigare var direkt bundna,
  icke-nullable `@RequestParam`) som rå `String` och tolkar dem själv
  (`tolkaHeltal`, `tolkaVinTyp`) - samma mönster som redan fanns för
  betyg/datum/decimaltal, nu utökat till alla fält.
  **Not (senare ändrat): `quantity` blev åter obligatoriskt 2026-07-26,
  se ADR 0016 - det här stycket beskriver bara `name`-delen av 0005,
  som fortfarande gäller.**
  **Följdeffekter som krävde separata fixar, inte bara typändringen:**
  - `schema.sql` fick två `ALTER TABLE ... DROP NOT NULL`-satser
    (vintage, quantity) - Hibernate satte NOT NULL automatiskt när
    fälten var primitiver, och `ddl-auto: update` lättar aldrig på en
    befintlig begränsning bara för att Java-typen ändras.
  - `WineService.härkomstträd()` måste hoppa över viner med `null`
    land explicit (`if (vin.country() == null) continue;`) - `TreeMap`
    kastar på en `null`-nyckel, och ett vin utan land kan ändå inte
    placeras i något land-/regiongren i filterträdet.
  - `vinkallare.html` fick `th:if`-vakter på flera ställen som tidigare
    antog fältet alltid var satt (vintyp-`th:switch` hade kraschat rakt
    av på `null`, flaskbadge, producent-rad, land-span, årgångs-span).
    **Testfälla:** `.vk-plats` (de breda kortens Plats-fält) visade en
    tom etikett utan vakt - missades av den första manuella
    verifieringsrundan (som bara kollade att sidan inte kraschade) och
    upptäcktes först via en Playwright-skärmdump som visade en synlig
    men tom "Plats"-rad. Lärdom: att en sida inte kraschar bevisar inte
    att alla fält renderas snyggt - en skärmdump av det FAKTISKA
    minimala fallet (inte bara ett test som kollar HTTP 200) behövs för
    den sortens bugg.
  - `WineControllerTest` fick en ny testfälla att undvika: ett minimalt
    testvin (`Wine.builder().name(...).build()`, utan `.id(...)`)
    kraschade rendering med `EL1007E: Property or field 'value' cannot
    be found on null` på `${vin.id.value}` - ett riktigt sparat vin har
    alltid ett id, så testvin utan `.id(new WineId(1L))` är orealistiskt
    och inte samma sak som att testa "fält som saknas".
- **Mobil saknade horisontell padding helt (fixat 2026-07-22, upptäckt
  av användaren mot produktionen) - `body` ligger an mot skärmkanterna
  utan den.** `body`s enda layoutregel var `max-width: 70rem; margin:
  3rem auto;` - `margin: ... auto` centrerar bara när `body` är SMALARE
  än sin förälder, vilket aldrig händer på mobil (`body` fyller alltid
  hela viewporten där). Upptäcktes inte i den breda vyn eftersom
  `.vinkort-bred` aldrig visas under 960px, och kortvyns egna kort redan
  hade `border`/`padding` som gav dem ett visst visuellt "andrum" även
  utan yttre marginal - men verktygsraden/filterpanelens fullbredds
  `<input>`/`<select>`-fält och flaskbadgens `position: absolute; right:
  -0.6rem` (som faktiskt klipptes bort utanför viewporten) gjorde
  problemet tydligt. Fixat med `body { padding: 0 1rem; }`, men
  **scopeat till `@media (max-width: 960px)`, inte satt globalt** - en
  global padding hade krympt innehållsytan innanför den breda vynens
  noggrant avstämda `max-width: 70rem` och riskerat att de fasta
  18rem-betygskolumnerna inte längre får plats (se "Tabellvyns
  designomgång" nedan). Verifierat med Playwright-skärmdumpar i båda
  breddlägena: mobil får ett litet, jämnt andrum utan att desktop-vyn
  påverkas alls.
- **Filtrering/sökning/sortering orkestreras i `WineService`, inte i
  `WineController`** (byggt 2026-07-21, sortering först). Beslutet togs
  medvetet efter en explicit avvägning: Gherkin-/Cucumber-scenarierna
  testar redan mot applikationslagret, inte mot HTTP (se
  `CucumberSpringConfiguration`s kommentar) - hade orkestreringen legat
  i controllern hade scenarier om sortering inte haft något naturligt
  ställe att anropa in på utan att gå via MockMvc/riktig HTTP.
  `WineControllerTest` (`@WebMvcTest` + `@MockBean WineService`)
  påverkades inte av valet - den mockar redan bort hela `WineService`,
  oavsett var logiken bor. Konsekvensen: `WineController` tolkar bara
  råa queryparametrar till typade värden (`Sorteringsfält`/
  `SorteringsRiktning`, bundna direkt via Spring, samma mönster som
  `WineType` redan binds i formulären) - `WineService.sök(...)` gör
  själva jobbet.
- **`Sorteringsfält` (enum, `application`-paketet) håller null-hantering
  och riktning strikt isär - en fälla som är lätt att gå i.** Varje
  konstant bygger sin comparator via en delad `medRiktning(fältvärde,
  stigandeOrdning, riktning)`-hjälpare som applicerar `Comparator.
  nullsLast(...)` **efter** att riktningen (stigande/fallande) redan
  avgjort om `stigandeOrdning` ska vara `.reversed()` eller ej - inte
  tvärtom. Ett vin utan pris/betyg satt ska alltid hamna sist i listan,
  oavsett om sorteringen är stigande eller fallande (verifierat av
  Gherkin-scenariot "Viner utan värde för det sorterade fältet hamnar
  sist, oavsett riktning"). Att i stället bygga
  `nullsLast(stigandeOrdning).reversed()` (nullsLast **innanför**
  reversed) hade fått null-värden att hoppa till **toppen** vid fallande
  sortering, eftersom `.reversed()` på en redan nullsLast-inslagen
  comparator vänder på hela jämförelsen - inklusive null-placeringen.
- **Betygsfälten (`EGET_BETYG`/`MUNSKANKARNA_BETYG`) sorteras via
  `Rating.ordinal()`, inte via etikettens bokstavsordning - en andra
  fälla i samma enum.** `Rating` deklareras i **fallande** betygsordning
  (`R20` bäst...`R6` sämst), så `ordinal()` ger lägst tal för det bästa
  betyget. "Stigande sortering" ska betyda stigande betygsVÄRDE
  (sämst→bäst, dvs. `R6` före `R20`) - vilket är samma sak som
  **fallande** ordinal, därav `Comparator.comparing(Rating::ordinal).
  reversed()` som varje betygsfälts "stigande ordning". Verifierat av
  Gherkin-scenariot som jämför `R9`/`R10` specifikt (inte bara `R16`/
  `R19`) - deras etiketter ("9 (...)" och "10 (...)") sorterar **fel**
  bokstavsvis (`"10..."` < `"9..."` alfabetiskt, eftersom `'1'` har lägre
  teckenkod än `'9'`), så scenariot hade avslöjat en naiv
  strängjämförelse lika väl som det avslöjar en ordinal-utan-reversed-bugg.
- **Filtrering (byggd 2026-07-21) lade till `Sökkriterier`
  (Builder-baserad record) och ersatte `WineService.sök(Sorteringsfält,
  SorteringsRiktning)` med `sök(Sökkriterier)`.** Facetterna (vintyper,
  länder, regioner, underregioner) kombineras med OCH sinsemellan, ELLER
  inom en facett (tomt set = ingen begränsning för den facetten). Land/
  region/underregion-trädet för filterpanelens kryssrutor (`HärkomstNod`,
  `WineService.härkomstträd()`) härleds fräscht från samtliga viner vid
  varje anrop, **alltid obegränsat av aktivt filter** (statiska facetter,
  godkänt val i mockupomgången) - ingen uppslagstabell, matchar samma
  "fri text, normalisera inte i onödan"-linje som `location`/`grapes`.
  Ingen hierarki-medveten filterlogik behövs trots att kryssrutorna visas
  nästlat i UI:t - varje facett (land/region/underregion) filtrerar
  fullständigt oberoende av de andra, eftersom ett underregionsvärde i
  praktiken redan bara förekommer på viner från "rätt" land/region.
- **`<p class="traffrad">` ("Visar X av Y viner") måste ligga innanför
  `#vinlista`-fragmentgränsen, inte ovanför den - annars uppdateras inte
  träffantalet vid en htmx-driven filtrering/sortering.** Upptäcktes
  genom att faktiskt granska en Playwright-skärmdump av ett filtrerat
  resultat (2 av 4 kort visades, men texten sa fortfarande "Visar 4 av
  4") innan push - `WineControllerTest`s `skaVisaAntalTräffar` hade
  **inte** fångat buggen, eftersom den bara kollar att texten finns
  någonstans i svaret (`containsString`), inte var i DOM-trädet relativt
  fragmentgränsen. Allmän lärdom: ett `@WebMvcTest` som bara gör
  textmatchning mot hela svarskroppen kan missa den här sortens
  "rätt innehåll, fel del av sidan"-bugg - bara en verklig
  htmx-rundtur (eller ett test som specifikt kollar fragmentets
  avgränsning) avslöjar den.
- **Filterpanelens träd fälls nu ut automatiskt runt redan valda
  filter, och "Använd filter" döptes om till "Dölj filter" (fixat
  2026-07-21, båda felen rapporterade av användaren mot produktionen).**
  Grundorsaken till båda: `<form hx-trigger="change">` gör att en
  `<button type="submit">` i formuläret **inte** går via htmx alls -
  htmx lyssnar bara på "change" på det formuläret, så en
  knapptryckning utlöste en riktig sidladdning, vilken i sin tur
  fällde ihop alla `<details>`-noder i land/region/underregion-trädet
  (även de som täckte ett redan valt filter). `WineController.
  beräknaExpanderadeNoder(...)` löser det ena (räknar ut
  `expanderadeLänder`/`expanderadeRegioner`, mallen sätter `th:open`
  utifrån dem). Knappen fick dessutom `onclick="event.preventDefault();
  this.closest('details').removeAttribute('open')"` - projektets enda
  bit egenskriven JS utöver htmx, eftersom det inte finns något rent
  HTML/CSS-sätt att stänga ett `<details>`-element. Utan JS faller
  knappen tillbaka till en riktig submit (ofarligt tack vare
  `th:open`-fixen ovan) - motiverat eftersom kryssrutornas
  auto-tillämpning också kräver JS för att fungera alls.
- **Fritextsökning (byggd 2026-07-21/22, sista av de tre sök-/filter-/
  sorteringstilläggen) - `search_vector` är genererad Postgres-DDL, satt
  via `schema.sql`, inte via en manuell migrering.** Till skillnad från
  `db/migrations/2026-07-17-image-oid-to-bytea.sql` (manuellt
  engångsskript) är `schema.sql` kopplad till `spring.sql.init.mode:
  always` och körs **automatiskt vid varje appstart**, inklusive i
  produktion. Medveten avvikelse: den här migreringen är ren schema-DDL
  utan datamigrering (Postgres beräknar kolumnvärdet automatiskt, ingen
  befintlig data behöver flyttas/konverteras som oid→bytea-fallet
  krävde), så automatisk/idempotent körning är säker på ett sätt en
  datamigrering inte hade varit. **`spring.jpa.defer-datasource-
  initialization: true` krävs** för att `schema.sql` ska köras EFTER
  Hibernates `ddl-auto: update` skapat `wines`-tabellen, inte innan
  (annars kraschar `ALTER TABLE` mot en tabell som inte finns än).
  Bekräftat fungera mot en riktig, helt ny Postgres via
  `WineListResponsiveIT` (Testcontainers, `@SpringBootTest`).
  `WineRepository.search(String)` implementeras olika i de två
  adaptrarna (`JpaWineRepository` mot riktig `tsvector`/`ts_rank`,
  `InMemoryWineRepository` mot en enkel skiftlägesokänslig
  delsträngsmatchning). Böjningsform-medvetenheten (stemming) verifierad
  manuellt mot en riktig Postgres: sökning på "kraftfull" hittade ett
  vin vars tasting notes bara innehöll "Kraftfulla".
  **Testfälla:** sökfältets `placeholder`-text ("Systembolagets
  beskrivning") kolliderade med en BEFINTLIG `WineControllerTest`-
  assertion (`not(containsString("Systembolagets beskrivning"))` i
  `skaDöljaProduktnummerOmBeskrivningSaknas`, som förutsatte att den
  frasen bara syns när ett visst vin faktiskt har fältet satt) -
  placeholder-texten förkortades till "Systembolaget" istället. Värt
  att komma ihåg: ny statisk UI-text (placeholders, etiketter) kan
  råka kollidera med `containsString`/`not(containsString(...))`-
  assertions som antog att en fras bara förekommer villkorligt.
- **Druvor (`grapes`) lades till i sökuttrycket (2026-07-22), viktat
  med namn/producent - `schema.sql` gick från "`ADD COLUMN IF NOT
  EXISTS`" till att DROPPA och ÅTERSKAPA `search_vector`-kolumnen (och
  dess GIN-index) vid varje appstart.** Postgres kan inte ändra en
  genererad kolumns uttryck på plats (inget `ALTER COLUMN ... SET
  EXPRESSION`), och `IF NOT EXISTS` hade gjort en redan existerande
  produktionskolumn permanent fastlåst vid sin gamla definition (utan
  druvor) - ALTER-satsen hade aldrig körts igen. Med drop+återskapa är
  `schema.sql` istället den enda sanningskällan för kolumnens FAKTISKA
  definition just nu; varje appstart konvergerar databasen mot filens
  innehåll, oavsett vad som fanns innan. Kostnaden (hela
  `search_vector` räknas om för alla rader, indexet byggs om) är
  försumbar för samlingsstorleken.
- **Sökning ignorerar diakritiska tecken (WINE-7, 2026-07-24)** - en
  sökning på "albarino" hittar nu druvan "Albariño". Två separata
  fixar, en per `WineRepository`-adapter (se ADR 0007):
  - `JpaWineRepository`: ny textsökkonfiguration `swedish_unaccent` i
    `schema.sql` (kopia av `'swedish'` med `unaccent`-ordboken kedjad
    före `swedish_stem`), använd i både `search_vector`s uttryck och
    `plainto_tsquery(...)`-anropen. **Fälla undviken:** en vanlig
    `unaccent(text)`-funktion hade INTE fungerat direkt i
    `GENERATED ALWAYS AS`-uttrycket - Postgres kräver `IMMUTABLE` där,
    och `unaccent()` är bara `STABLE`. En namngiven textsökkonfiguration
    (`to_tsvector('swedish_unaccent', ...)`) räknas däremot som
    `IMMUTABLE` oavsett vilka ordböcker den kedjar internt. Verifierat
    manuellt mot en fristående Postgres-container: en rad med
    `grapes = 'Albariño'` matchades faktiskt av
    `plainto_tsquery('swedish_unaccent', 'albarino')`, en rad med
    `grapes = 'Nebbiolo'` gjorde det inte.
  - `InMemoryWineRepository`: normaliserar bort diakritiska tecken med
    `java.text.Normalizer` (NFD-normalisering + ta bort Unicode-
    kategorin `\p{M}`, kombinerande tecken) på både sökterm och
    fältvärden, utöver den befintliga skiftlägesnormaliseringen. Till
    skillnad från böjningsform-medvetenhet (en genuint Postgres-
    specifik nyans) är diakritikborttagning billig och exakt att
    återskapa i Java, så här finns ingen anledning att låta adaptrarna
    bete sig olika.
- **Chips (byggt 2026-07-22) - vanliga `<a href>`, inte htmx.** En chip
  per aktivt filter-/sökvärde, med en borttagningslänk
  (`WineController.Sökvy.urlUtan(facett, värde)`, `UriComponentsBuilder`)
  som bygger om hela URL:en minus det enskilda värdet. Medvetet INTE
  htmx-drivet: en borttagning måste uppdatera hela verktygsraden
  (kryssrutor, sökfält), inte bara `#vinlista`-fragmentet en htmx-swap
  annars hade varit begränsad till.
- **`DELETE /wines/{id}` (`taBortVin`) kraschade när `chips`/
  `antalTotalt` blev ovillkorliga referenser i `#vinlista`-fragmentet
  (fångat av testsviten, inte manuellt).** Fixat genom att sätta båda i
  `taBortVin` också.
  **Begränsningen (borttagning återställde till standardvyn) fixad
  2026-07-22, på användarens begäran.** `WineController.
  fyllIVinlistaModell(...)` delas nu av både `GET /` och
  `DELETE /wines/{id}`. Löst utan `hx-include`: "Ta bort"-knapparnas
  `hx-delete`-URL byggs nu med `@{...}`-länkuttrycket och alla sju
  queryparametrarna direkt i `vinkallare.html`. Verifierat med
  Playwright mot en riktig körande app: ta bort ett rött vin medan
  "Rött"-filtret är aktivt lämnar filtret aktivt och det kvarvarande
  röda vinet synligt efteråt.
- **`Wine` har 23 fält** (växte från ursprungliga sju via Excel-importen)
  - en positionell record-konstruktor med den längden vore oläsbar.
  Använd `Wine.builder()...build()` (och `vin.toBuilder()...build()` för
  with-metoder) på alla anropsplatser. Motsvarande i `WineEntity`:
  no-arg-konstruktor + paketprivata settrar. **Status:** alla fält är
  redigerbara i webb-UI:t via `vin-formular.html` - en egen sida, inte
  ett htmx-fragment i listan, eftersom 23 fält i en radform vore
  ohanterligt. **Samma mall och i praktiken samma sida används för
  både tillägg och redigering** (`GET /wines/nytt` respektive
  `GET /wines/{id}/redigera`). `POST /wines` (tillägg) och
  `POST /wines/{id}/redigera` delar en privat
  `tillämpaFormulärfält(...)`-metod i `WineController`.
  Kontrollermetoderna tar emot alla valfria fält som rå `String` och
  tolkar dem själva (blankt fält → `null`) istället för att låta Spring
  binda direkt till `Rating`/`LocalDate`/`BigDecimal`. Formuläret är
  `multipart/form-data` och tar emot en valfri `MultipartFile bild` i
  samma anrop - `medBildOmVald(...)` sätter bara `image`/
  `imageMimeType` om en fil faktiskt valdes.
  **Vinlistan visar alla icke-tekniska fält (byggt 2026-07-19, fältfördelningen
  justerad samma dag efter användarfeedback):** översikten i tabell/kort
  visar bild, namn, typ, producent, land, region, underregion, druvor,
  årgång, flaskor, eget betyg, Munskänkarnas betyg och Vivino-betyg -
  geografi- och betygsfälten flyttades hit från detaljvyn eftersom
  användaren vill se dem utan att fälla ut något extra. Resterande fält
  är infällda under en `<details>`-baserad "Detaljer"-sektion per
  rad/kort. Ett delat Thymeleaf-fragment
  (`th:fragment="detaljfalt(vin)"` i `vinkallare.html`) återanvänds av
  både tabell- och kortvyn.
  **Fälla:** `th:fragment` döljer inte elementet från normal
  toppnedrendering av sidan - fragmentet ligger som ett syskon till
  `th:fragment="lista"`-diven, utanför alla `th:each`, så utan en extra
  vaktklausul (`th:if="${vin != null}"` på fragmentets rotelement)
  kraschar helsideslaster (`GET /`) med `EL1007E: Property or field
  'region' cannot be found on null`.
  **Tabellvyns detaljrad fick egen `<tr>` (fixat 2026-07-19):** den
  ursprungliga varianten la `<details>` i tabellradens sista `<td>`, så
  det uppfällda innehållet klämdes in i den smala kolumnens bredd även
  på en stor skärm. Fixat genom att låta varje vin rendera **två**
  `<tr>` (huvudrad + `<tr class="detaljrad">` med en enda `<td
  colspan="14">`), grupperade med `<th:block th:each="vin :
  ${viner}">`.
  **Kortmallen designad om efter en PNG-mockup (2026-07-19), avgränsad
  till kortvyn.** `.vinkort` gick från ett vertikalt stack med
  `<dl>`-fältetiketter till en tvådelad layout: `.vinkort-topp` är en
  flex-rad med en smal bildkolumn (`.vinkort-bildyta`, `flex: 0 0
  5.5rem`) och en textkolumn, medan betygen, `<details>` och
  `.vinkort-fot` ligger som egna block direkt under `.vinkort`. Betygen
  fick etiketten *ovanför* värdet (`.betyg-label`/`.betyg-varde`) efter
  att en första version med etikett/värde på samma rad gav radbrytning
  mitt i långa betygstexter. Antal flaskor löstes som en badge i
  kortets övre högra hörn (`.flaskor-badge`).
  **Redigera/Ta bort flyttade in i Detaljer, högerjusterade (2026-07-19,
  gäller både tabell- och kortvyn).** Ligger nu sist i den infällda
  `<details>`-sektionen i en delad `.detalj-atgarder`-`<div>`. Eftersom
  hela åtgärdskolumnen försvann ur tabellens `<thead>` och huvudrad
  sänktes `colspan` på detaljraden från `14` till `13`.
  **Fälla att komma ihåg för nästa kolumnändring:** `colspan` måste
  alltid matcha exakt antalet `<th>` i `<thead>`, annars blir
  detaljradens `<td>` fel bred - lätt att missa eftersom det inte ger
  något kompilatorfel, bara ett tyst layoutproblem som bara syns
  visuellt.
  **Detaljer-fältens ordning omarbetad, scopead till bara kortvyn
  (2026-07-19).** Ny ordning: Inköpsdatum, Pris, Plats, Varför köpt,
  Tasting notes, Systembolagets beskrivning, Munskänkarnas bedömning,
  Annan referens. De fyra sista visar värdet under etiketten istället
  för bredvid. Medvetet **inte** löst genom att ändra `detaljfalt`-
  fragmentets DOM-ordning - varje `dt`/`dd`-par fick en `fd-*`-klass,
  och CSS `order` sätts på dessa klasser **scopeat under `.vinkort
  dl`**. Tabellvyns `.detaljlista-bred` har ingen matchande
  `order`-regel och behåller därför sin egen dokumentordning.
  **Systembolagets produktnummer slogs ihop med beskrivningsraden
  (2026-07-19), i BÅDA vyerna.** `fd-sb-beskrivning`s `dt` bygger nu sin
  text villkorligt: `th:text="${vin.systembolagetProductNumber !=
  null} ? |Systembolagets beskrivning (${vin.systembolagetProductNumber})|
  : 'Systembolagets beskrivning'"`. **Om `systembolagetDescription` är
  `null` visas produktnumret inte alls**, även om det är satt.
  **Tabellvyns designomgång (2026-07-19/20)** - styrd av en PNG-mockup
  och en Artifact-jämförelse som itererades i flera omgångar: dämpade
  labels, betygsraden flyttad upp bredvid bilden, fältordning, labels
  linjerade på samma höjd, fasta betygskolumnbredder. Beslutet var
  uttryckligen **ingen infälld Detaljer på desktop**.
  - `#vinlista-tabell` innehåller nu `.vinkort-bred`-kort, inte en
    `<table>`. `vk-`-prefixet är medvetet skilt från kortvyns
    `vinkort-`-prefix.
  - Fyra kolumner delas av `.vk-topp`/`.vk-info-rad`/`.vk-text-rad` via
    `grid-template-columns: 6rem 1fr 18rem 18rem`. **Varje fält har ett
    explicit `grid-column`** - utan det skulle CSS Grids auto-placering
    fylla nästa lediga cell i dokumentordning, och ett vin utan
    `purchaseDate` skulle få Pris att hoppa in i fel kolumn.
  - Betygsraden är en egen `grid-row: 2` i `.vk-topp`, bredvid bilden
    (`.vk-bildyta`, `grid-row: 1 / 3`).
  - `.vk-munskankarna`/`.vk-egetbetyg` har fast bredd (`18rem`, inte
    `fr`) - måste rymma det längsta möjliga betygsvärdet (~41 tecken)
    oavsett vilket av de två fälten som råkar ha ett långt värde.
  - Sidan höjdes i bredd: `body`s `max-width` från `48rem` till
    `70rem`, brytpunkten mellan bred kortvy och mobil kortvy från
    `640px` till `960px`.
  - **Testkonsekvens:** `WineListResponsiveIT` fick
    `skaVisaRedigeraOchTaBortDirektPåDesktop` (inget klick behövs
    längre) plus `skaVisaAllaFältDirektPåDesktopUtanAttFällaUtNågot`.
    `WineControllerTest` fick `skaRenderaBredaKortMedAllaFältSynliga`.
  **Bildens storlek/position justerad i fyra... egentligen sex omgångar
  (2026-07-20)**, efter att användaren tyckte den var onödigt stor och
  sedan ville ha under- och till sist överkanten linjerad. Kolumnbredden
  (`6rem`) rördes **inte** i någon omgång - bara bilden/platshållarens
  `max-width`/`max-height` justerades.
  1. Första försöket: `max-width: 3.5rem; max-height: 5rem`,
     `grid-row: 1` (`align-self: start`) - lämnade tomrum under bilden
     ner till betygsraden. Fälla undviken i efterhand: att krympa
     `max-width`/`max-height` utan att ändra `grid-row` gör bilden
     mindre men lämnar kolumnen lika hög.
  2. Andra omgången: `max-width: 5.5rem; max-height: 8rem` - matchar
     kortvyns kolumnbredd, fortfarande upplevt som för litet.
  3. Tredje omgången: `grid-row: 1 / 3` igen men `align-self: end` +
     `max-width: 6rem; max-height: 9rem`. Skillnaden mellan `stretch`
     och `end`: `stretch` fyller hela ytan oavsett höjd (för stort),
     `end` positionerar en begränsad bild vid nederkanten (liten, men
     linjerad mot betygsradens underkant).
  4. Fjärde omgången: användaren ville ha BÅDA kanterna linjerade. Går
     bara med `align-self: stretch` tillbaka. `height: 100%` (fortsatt
     `max-width: 6rem`) + `object-fit: contain`. Ny fälla: `<a>`-taggen
     runt `<img>` är `display: inline` som standard och saknar en egen
     resolverbar höjd - fixat med `.vk-bildyta a { display: block;
     height: 100% }`.
  5. Femte omgången: `object-position: center bottom` - en riktig
     flaskbild (till skillnad från "Ingen bild"-platshållaren) centrerar
     sitt innehåll som standard och lämnade tomrum både ovanför och
     under. **Testfälla att komma ihåg:** platshållaren och en riktig
     bild beter sig olika med `object-fit`/`object-position` - verifiera
     alltid mot en faktiskt uppladdad bild, inte bara "Ingen bild".
  6. Sjätte omgången: `position: absolute` - den verkliga boven.
     Återskapades bara med **både** en smal/hög testbild (200×1000)
     **och** ett vin med lite text samtidigt - med lite text blir
     bildens naturliga bildförhållande-höjd den dominerande faktorn,
     och en smal/hög bild kunde tvinga upp hela radens höjd trots
     `height: 100%` (grid-/flex-item har `min-height: auto` som
     standard). Ett försök med `min-height: 0` på `.vk-bildyta` räckte
     INTE. Den robusta lösningen: `position: absolute` (`inset: 0`)
     tar bilden helt ur dokumentflödet - absolutpositionerade element
     kan aldrig bidra till förälderns/gridradens auto-storlek.
     **Lärdom om testmetodik:** verifiera alltid med både en ovanligt
     smal/hög testbild och ett vin med minimal text samtidigt, inte
     bara mot "Ingen bild" eller en enda "typisk" kombination.
  **Kortvyns (mobil) label-stil enhetligad med de breda korten
  (2026-07-20).** `.vinkort-betyg .betyg-label` och `.vinkort dt`/`dd`
  fick samma deklarationer som `.vk-label`/`.vk-value` - kopierade
  deklarationer på egna klasser, inte samma klassnamn återanvänt.

## Säkerhet - historik (superseded av formulärinloggning, se CLAUDE.md)

- **Hela appen krävde HTTP Basic-inloggning** via `SecurityConfig`
  (`.anyRequest().authenticated()` som fallback) - appen hade ingen
  separat publik läsvy, så varje route lät i grunden en besökare ändra
  vinsamlingen, och appen var redan nåbar från nätet innan detta beslut
  togs. ADMIN-kontot hette `admin`, lösenord från
  `winecellar.admin.password`/miljövariabeln
  `WINECELLAR_ADMIN_PASSWORD` (default `admin` bara lokalt).
- **READONLY-kontot (byggt 2026-07-19):** `readonly`/`readonly` - både
  användarnamn och lösenord hårdkodade i `SecurityConfig`, eftersom
  kontot medvetet var tänkt att vara ett känt, delbart
  "titta men inte ändra"-konto. Fick GET `/` och GET `/wines/{id}/bild`
  (`hasAnyRole("ADMIN", "READONLY")`), men nekades allt annat.
  `WineController.vinkällare`/`taBortVin` satte en
  `kanRedigera`-modellattribut som `vinkallare.html` använde för att
  dölja "Lägg till vin"-länken och Redigera/Ta bort för READONLY - bara
  ett extra UI-lager, inte den faktiska åtkomstkontrollen.
- CSRF var avstängt globalt: htmx-formulären skickade ingen
  CSRF-token, och autentiseringen var stateless Basic-auth per anrop -
  inte en inloggad session som CSRF-skyddet är till för.
- **`WINECELLAR_ADMIN_PASSWORD` var satt i Clever Cloud-konsolen och
  verifierad (2026-07-12)**: standardlösenordet `admin`/`admin` gav 401
  mot produktionsappen, ett riktigt lösenord gav 200. Clever Cloud
  läser miljövariabler vid processstart, så en sparad variabel kräver
  en omstart/redeploy för att slå igenom.

Hela HTTP Basic-modellen (inklusive ADMIN/READONLY) är ersatt av
formulärinloggning med session, se ADR 0013/0009 och avsnittet "Flera
användare" nedan.

## Etikettskanning (LLM)

**Byggd 2026-07-24 (WINE-5).** Appens första beroende av en extern
tjänst (Anthropic) utöver Postgres - se
[ADR 0012](adr/0012-label-scanning-llm-integration.md) för
motiveringen bakom de arkitektoniska valen (port/adapter,
`RestClient` istället för den officiella SDK:n, konfiguration via
miljövariabler, testuppdelningen mellan Cucumber/MockMvc/Playwright).
Punkter värda att komma ihåg utöver ADR:n:

- **`LabelInterpreter.interpret(...)` returnerar `Optional<InterpretedLabel>`,
  inte ett värde-objekt med en egen "misslyckades"-flagga.** `empty()` =
  total misslyckning (nätverksfel, LLM-fel, eller alla fem fälten blev
  `null`) - ett `InterpretedLabel` med enstaka `null`-fält är fortfarande
  ett LYCKAT resultat (bara namnet gick t.ex. att läsa).
- **`LabelInterpretationService.interpretedFields()` räknas ut från
  vilka av de fem fälten som är icke-`null` i svaret** - ingen separat
  boolesk flagga per fält behövdes.
- **Etikettskanningens formulärfält döljs helt vid redigering
  (`th:if="${wine.id == null}"` i `vin-formular.html`)** - att skanna om
  ett redan sparat vin är inte en del av WINE-5:s scope.
- **`th:classappend`, inte `th:class`, för `tolkat-falt`-markeringen** -
  `th:class` hade skrivit över hela `class`-attributet.
- **Klientsidans nedskalning (Canvas, före uppladdning) är projektets
  första mer-än-triviala JavaScript** - `DataTransfer`/`File`-tricket
  för att ersätta `<input type="file">`s valda fil efter nedskalning är
  standardmönstret för detta.
- **`LabelScanFormIT` (Playwright) mockar `LabelInterpreter`
  (porten), inte `LabelInterpretationService`** - den riktiga tjänsten
  körs alltså i det testet, till skillnad från `WineControllerTest`
  (`@WebMvcTest`) som mockar `LabelInterpretationService` direkt.
- **Playwrights `setInputFiles(...)` med en riktig, avkodningsbar
  1x1-PNG, inte godtyckliga bytes** - klient-JS:en laddar bilden i ett
  `Image`-element för att läsa dess bredd/höjd inför nedskalningen.

**Statusinfo under skanningen (byggt 2026-07-24, WINE-8).** Två separata
statusmeddelanden, inte ett:
- **"Analyserar etikett..."** sätts synkront i JS direkt när filen
  väljs, INNAN Canvas-nedskalningen eller nätverksanropet ens startar.
  Fungerar utan htmx/fetch eftersom hela sidan navigerar bort när
  formuläret skickas in.
- **"Fyllde i: ..."** byggs server-side i `WineController.
  interpretedFieldLabels(...)` från en FAST fältordning
  (`INTERPRETED_FIELD_ORDER`), inte `interpretedFields`s egen
  iterationsordning (ett `HashSet`) - annars hade meddelandet blivit
  icke-deterministiskt mellan körningar.
- **Testfälla:** `th:text` på ett separat `<span>` inuti `<p>`-taggen
  bryter sönder texten med en tagg mitt i - `containsString(...)`-style
  MockMvc-assertions matchar då INTE. Löst med Thymeleafs
  literalsubstitution på hela `<p>`-elementet.
- **Playwright-testet för "Analyserar etikett..." kräver en konstgjord
  fördröjning i den mockade `LabelInterpreter`** (`Thread.sleep(800)`)
  - annars hinner mock-svaret komma tillbaka och sidan navigera bort
  innan assertionen läser statusraden.

## Flera användare (multi-user) - Fas 1, WINE-9 till WINE-18

**Beslutet skrivet ner som [ADR 0013](adr/0013-multi-user-accounts.md)
INNAN implementationen**, motiverat av att omställningen är stor nog
att sträcka sig över flera separata stories. Kort sammanfattning av
besluten (fullständig motivering i ADR:n): öppen självregistrering,
formulärbaserad inloggning med session (ersätter HTTP Basic helt - CSRF
slås på igen), varje användares vinlista är helt privat, en ny `User`-
entitet plus `owner_id`-kolumn på `wines`, och befintliga
produktionsviner (~30 st) knyts till det första riktiga kontot via en
engångsmigrering. Import/export via webben blev en separat, senare fas.

Stories, länkade med "depends on" i den tänkta byggordningen: WINE-9
(ADR:n) → WINE-10 (datamodell) → WINE-12 (formulärinloggning) →
WINE-11 (registrering) och WINE-13 (scopead vinlista) → WINE-16/WINE-18
(testinfrastruktur) → WINE-14 (dataisolering) → WINE-15 (ta bort
ADMIN/READONLY, sist av säkerhetsskäl) → WINE-17 (produktionsmigrering,
sist).

**WINE-10 byggd (2026-07-24): `User`-entitet + `owner_id`-koppling.** Ny
`User`/`User.UserId` (`domain/`), tunt precis som `Wine`/`WineId`, en
`UserRepository`-port och två adaptrar. `WineEntity` fick en
`@ManyToOne owner`-relation mot `owner_id` (nullable, `ddl-auto: update`
skapade både tabellen och FK-constraintet automatiskt). Medvetet inget
annat kopplat än så här - själva scopingen kom i WINE-13.

**Deploy-fälla upptäckt 2026-07-24/25, kopplad till WINE-10:s
`owner_id`-kolumn.** Produktionsdeployen kraschade med
`org.postgresql.util.PSQLException: cannot alter type of a column used
by a generated column` (`grapes`, blockerad av `search_vector`). Orsak:
`WineEntity.grapes`/`tastingNotes`/`systembolagetDescription`/
`munskankarnaReview` hade haft `@Column(columnDefinition = "text")` ett
tag, men Hibernates `ddl-auto: update` hade aldrig tidigare haft ett
skäl att röra `wines`-tabellen och därför aldrig försökt bredda dem från
`varchar(255)` till `text` förrän `owner_id`-kolumnen gav den ett skäl
att göra en fullständig kolumngenomgång av tabellen - Postgres tillåter
inte den breddningen så länge `search_vector` refererar till kolumnen.
Löst med en engångsmigrering som bara droppar `search_vector` -
`schema.sql` återskapar den automatiskt vid nästa lyckade appstart.
Kördes manuellt mot produktionsdatabasen via en engångs-`docker run
postgres:16 psql ...`-container. **Lärdom:** `ddl-auto: update` kan
dölja den här sortens konflikt i flera deployer på rad om inget annat
ger Hibernate skäl att röra samma tabell.

**Uppföljning (2026-07-25): den första migreringen var inte tillräcklig -
samma "cannot alter type"-fel kom tillbaka på en senare deploy, trots att
en deploy däremellan hade lyckats starta.** Grundorsaken var mer
lömsk än först trott: Hibernates schemamigrering kör flera ALTER-satser
i samma transaktion, i en ordning som styrs av `HashMap`-iteration - inte
garanterat stabil mellan körningar. Om `grapes`-breddningen misslyckas
kan Postgres transaktionsavbrott antingen tystas bort av Hibernates
icke-fatala DDL-felhantering (appen startar ändå, breddningen uteblir
tyst) eller få en SENARE sats i SAMMA transaktion att också fejla på
ett sätt som väl kraschar hela starten. Löst genom att göra breddningen
SJÄLV, direkt i SQL - drop search_vector, `ALTER COLUMN ... TYPE text`
på alla fyra kolumnerna, utan att förlita sig på att Hibernate lyckas
med det vid nästa uppstart. **Lärdom:** lita inte på att en enskild
lyckad deploy bevisar att en `ddl-auto: update`-driven ALTER faktiskt
gick igenom - transaktionsbeteendet vid ett DDL-fel kan dölja att den
tyst uteblev.

**Andra deploy-fällan, samma rotorsak (2026-07-25): sökningen kraschade
i produktion efter att schemat väl gick igenom.** `WineJpaRepository.
search(...)` är en native query med en HÅRDKODAD, explicit kolumnlista
- den listan uppdaterades aldrig när `owner_id` lades till som ett
mappat fält på `WineEntity`, så Hibernate kraschade vid hydrering.
Fixat genom att lägga till `owner_id` sist i kolumnlistan. **Ingen
befintlig automatisk test fångade det här** - täppt igen med ett nytt
scenario, `sokning-mot-postgres.feature`, som kör `WineRepository.
search(...)` mot en riktig Postgres.

**Tredje deploy-fällan, samma symptom igen (2026-07-25) - den slutgiltiga,
strukturella lösningen.** Trots två raka manuella migreringar kom exakt
samma fel tillbaka på nästa deploy (WINE-11, som inte ens rörde
`WineEntity`). Grundorsaken kunde aldrig fastställas med säkerhet -
istället för att fortsätta jaga symptomet togs beslutet att ta bort
själva MÖJLIGHETEN att krascha.
- **Lösning: `search_vector` underhålls nu via en TRIGGER
  (`wines_update_search_vector()` + `wines_search_vector_trigger`),
  inte `GENERATED ALWAYS AS ... STORED`.** En vanlig `tsvector`-kolumn
  har ingen Postgres-begränsning mot att ALTER:a kolumner den beror på.
- **Ny fälla:** Spring Boots `ScriptUtils` delar upp `schema.sql` i
  separata JDBC-anrop genom enkel strängsökning efter `;` - den
  förstår inte PL/pgSQL:s `$$...$$`-citerade funktionskroppar och
  kapade `CREATE FUNCTION ... AS $$ BEGIN ... END; $$` mitt i vid det
  första `;` inuti funktionen. Löst med `spring.sql.init.separator:
  ";;"` i `application.yml`.
- **Verifierat lokalt på det mest realistiska sättet möjligt:** en
  lokal databas fick manuellt återskapa exakt produktionens trasiga
  tillstånd, appen startades om mot det - `\d wines` bekräftade
  beteendet var opålitligt/svårförutsägbart snarare än en konsekvent
  bugg att fixa vid källan. `db/migrations/2026-07-25-search-vector-
  trigger-instead-of-generated.sql` kördes sedan mot produktionsdatabasen
  FÖRE deployen. **Lärdom om testmetodik:** de två tidigare migreringarna
  verifierades bara genom att pusha och se om produktionen råkade
  fungera - den här gången återskapades det FAKTISKA trasiga tillståndet
  lokalt först, vilket är vad som borde ha gjorts från början.

**WINE-12 byggd (2026-07-24): formulärinloggning ersätter HTTP Basic,
med en viktig avvikelse från ursprungsplanen.** `SecurityConfig` bytte
`.httpBasic(...)` mot `.formLogin(...).loginPage("/login").permitAll()`
+ `.logout(...)`. CSRF slogs på igen: `thymeleaf-extras-springsecurity6`
injicerar automatiskt CSRF-fältet i varje `th:action`-formulär, och
`vinkallare.html` fick en `htmx:configRequest`-lyssnare som lägger till
CSRF-headern på htmx-anrop. Ny `LoginController` (`GET /login`) +
`login.html`.
- **Fälla i `<head>`:** `document.body.addEventListener(...)` i ett
  inline-`<script>` i `<head>` kraschar - `document.body` finns inte
  förrän `<body>` har parsats. Löst med `document.addEventListener(...)`.
- **Avsiktlig avvikelse från WINE-12s ursprungliga story-text:**
  `UserDetailsService` var KVAR som den hårdkodade
  `InMemoryUserDetailsManager` (admin/readonly), INTE bytt till att läsa
  från den nya `UserRepository`n - annars hade admin/readonly-
  inloggningen slagits ut direkt (ingen rad i `users`-tabellen ännu).
  Konsekvens: en oautentiserad förfrågan svarade nu 302 till `/login`
  istället för 401.
- **Testfälla, `@MockBean`-läckage:** ett första försök löste
  CSRF-i-tester generellt via en `@TestConfiguration`
  (`MockMvcBuilderCustomizer`) - fungerade isolerat, men fick
  `@MockBean`-mockarna att INTE nollställas mellan tester när HELA
  testklassen kördes i ett svep. Bytt till att lägga `.with(csrf())`
  explicit på varje POST/DELETE/multipart-anrop istället - bevisat
  säkert. Värt att komma ihåg: undvik
  `MockMvcBuilderCustomizer`/`defaultRequest`-mönstret för
  `@WebMvcTest` i det här projektet tills orsaken är förstådd.

**WINE-11 byggd (2026-07-25): öppen självregistrering.** Ny
`GET/POST /registrera` (`RegistrationController` + `registrera.html`),
`RegistrationService` och `RegistrationResult`
(`Registered`/`UsernameTaken`).
- **`SecurityConfig.userDetailsService` slog nu ihop två källor** - de
  gamla hårdkodade `admin`/`readonly`-kontona (kollas först) och
  `UserRepository`n (fallback). Databasen blev inte den enda
  sanningskällan förrän WINE-15.
- **Nyregistrerade användare fick `ROLE_ADMIN` hårdkodat** - en
  medveten temporär förenkling. Praktisk konsekvens just då: alla
  inloggade användare delade i praktiken samma enda vinlista tills
  WINE-13 landade.
- **Auto-inloggning direkt efter registrering** byggdes manuellt
  (`UsernamePasswordAuthenticationToken`s 3-argumentskonstruktor +
  `HttpSessionSecurityContextRepository.saveContext(...)`).
- **Fälla:** `WineControllerTest` slutade kunna bygga sin
  `ApplicationContext` efter `userDetailsService`-beanens nya
  `UserRepository`-beroende - fixat med ett nytt `@MockBean
  UserRepository`. Värt att komma ihåg: varje ny bean-parameter på en
  `@Bean`-metod i `SecurityConfig` måste speglas i ALLA
  `@WebMvcTest`-klasser som `@Import(SecurityConfig.class)`.

**WINE-13 byggd (2026-07-25): vinlistan scopeas per användare.** Den mest
genomgripande storyn i Fas 1. `Wine` fick ett nytt fält, `owner`
(`User.UserId`, nullable), som en vanlig record-komponent. `WineService.
save(Wine)` fick medvetet INGET owner-argument - all ägarlogik sitter i
anropande kod (`WineController`).
- **Alla läsande metoder scopeas, med `null` som "oscopeat" (inte "ägs av
  ingen")**: `WineRepository.findAllByOwner/findByIdAndOwner/
  searchByOwner`. `deleteById` scopeas INTE på repository-nivå -
  `WineService.removeWine` verifierar ägarskap via `findByIdAndOwner`
  FÖRST (no-op annars, inte ett fel).
- **Beslut, avstämt med användaren innan kodning: admin/readonly förblev
  HELT oscopeade fram till WINE-15.** Motiverat av produktionsrisk - att
  kräva ett `UserId` för admin hade antingen låst ute den riktiga
  produktionsanvändaren eller krävt en `users`-rad i förväg.
- **Två separata testfällor hittade under verifiering:**
  1. `WineControllerTest`s globala sök-/ersätt-fix blandade en rå
     parameter med en Mockito-matcher i samma anrop -
     `InvalidUseOfMatchersException`. Fixat med `eq(...)`.
  2. **Allvarligare, hade nästan missats:** `WineEntity.owner` var
     `@ManyToOne(fetch = FetchType.LAZY)`. `open-in-view: false`
     stänger Hibernate-sessionen så fort ett repository-anrop
     returnerar, och `JpaWineRepository.toDomain(...)` läser
     `entity.getOwner().getId()` EFTER det -
     `LazyInitializationException`, kraschade varenda sida som
     listade viner. Upptäcktes INTE av `mvn verify` - bara av en
     manuell, verklig flerkonto-rundtur lokalt. Fixat genom att byta
     till `FetchType.EAGER`. **Lärdom:** `mvn verify`s
     Testcontainers-scenarier bevisar att en enskild sparning/hämtning
     fungerar, inte att en hel lista av flera repository-anrop i följd
     fungerar utanför en enda transaktion.
- **Verifierat manuellt, end-to-end, mot en riktig lokal Postgres innan
  push:** två konton (alice, bob), var och en ser bara sitt eget vin,
  den andras vin ger 404, ett borttagningsförsök mot någon annans vin
  är ofarligt, admin ser båda vinerna.

**WINE-18 (2026-07-25): uppfylld utan kod.** WINE-13:s null-betyder-
oscopeat-design gjorde att alla befintliga Cucumber-stegklasser förblev
opåverkade.

**WINE-14 byggd (2026-07-25): dataisolering, ett eget automatiskt test
för det som redan verifierats manuellt under WINE-13.** Splittat över
två testlager: listans osynlighet (`flera-anvandare.feature`, ny
`MultiUserSteps`) och direkt URL-åtkomst (ny svit i
`WineControllerTest`, webblagret - "kan inte komma åt ett annat vin via
URL" är i grunden ett HTTP-koncept). Ingen ny produktionskod.

**WINE-17 körd (2026-07-25): befintliga produktionsviner (~30 st) knutna
till kontot "Testus".** En `DO $$ ... $$`-sats som slår upp `Testus`s
`UserId` och sätter `owner_id` på alla rader där det fortfarande var
`NULL`, med en explicit `RAISE EXCEPTION` om användarnamnet inte skulle
hittas. Bekräftat i produktionen.
- **Backupförsöket innan migreringen misslyckades, medvetet övergivet
  av användaren.** `pg_dump` gav `permission denied for table
  pg_database`, och en äldre klient gav `server version mismatch`.
  `psql` drabbades INTE av samma problem. Användaren valde medvetet att
  köra migreringen utan backup.
- **Deltillägget "gör owner_id NOT NULL" flyttades till WINE-15** - kan
  inte göras förrän admin/readonly är borttagna.

**WINE-15 byggd (2026-07-25): ADMIN/READONLY och de hårdkodade kontona
borttagna - sista storyn i Fas 1.** `SecurityConfig` skriven om i
grunden: `UserDetailsService` läser numera bara från `UserRepository`,
`authorizeHttpRequests` är bara `.requestMatchers("/registrera").
permitAll()` + `.anyRequest().authenticated()`. `WINECELLAR_ADMIN_
PASSWORD` borttagen ur `application.yml`. `WineController.
hasAdminRole(...)` och modellattributet `canEdit` borttagna helt.

- **`owner_id` gjord `NOT NULL` i `schema.sql`**, inte via
  `@JoinColumn(nullable = false)` - samma lärdom om Hibernates
  `ddl-auto: update` som `search_vector`-sagan ovan, fast i motsatt
  riktning (skärpa en begränsning istället för att lätta på en).
- **Testsviten krävde en större omskrivning eftersom den bara kunde
  logga in som de nu borttagna kontona.** `WineControllerTest`s hela
  `ReadonlyKontot`-testklass (7 test) togs bort. `InloggningOchUtloggning`
  bytte till en `@BeforeEach` som stubbar `userRepository.
  findByUsername(...)`. `WineListResponsiveIT`/`LabelScanFormIT` fick
  istället registrera ett riktigt konto via `RegistrationService`.
- **Ny testfälla, hittad av `mvn verify`:** `WineListResponsiveIT` hade
  tidigare TVÅ separata `@BeforeEach`-metoder - slogs ihop till EN,
  eftersom JUnit 5 inte garanterar körordning mellan flera
  `@BeforeEach` på samma klass, och vinets `.owner(testkontoId)` kräver
  att kontot redan är skapat.
- **Den allvarligaste fällan: en klassöverskridande `@Before`-hook-krock
  i Cucumber, som bara `mvn verify` avslöjade - i tre separata
  omgångar.** `PersistenceSteps` sparar viner via `wineService.
  save(...)`, vilket nu kräver en riktig ägare eftersom `owner_id` är
  `NOT NULL`. Men `RegistrationSteps` har en egen `@Before`-hook som gör
  `userRepository.deleteAll()` - och Cucumber-JVM kör **alla**
  `@Before`-hooks från **alla** laddade stegklasser för **varje**
  scenario, inte bara från klasser vars steg faktiskt förekommer i
  scenariot. Tre omgångar krävdes för att hitta rätt ordning:
  1. Första försöket: `PersistenceSteps` registrerade ett testkonto
     direkt i sin befintliga `@Before`, utan explicit ordning mot
     `RegistrationSteps`. Kraschade med en FK-överträdelse mot `users`.
  2. Andra försöket: `PersistenceSteps` fick `@Before(order = 1)` och
     `RegistrationSteps` `@Before(order = 0)`. Kraschade istället med
     en ANNAN FK-överträdelse, på `users` från `wines`-sidan.
  3. **Lösningen:** dela upp `PersistenceSteps`s enda `@Before`-metod i
     TVÅ - `raderaAllaViner()` (`order = -1`) och
     `registreraTestkonto()` (`order = 1`) - med `RegistrationSteps.
     reset()` (`order = 0`) i mitten. Den tredelade ordningen (viner →
     users → nytt testkonto) är den enda som är FK-säker i båda
     riktningarna. **Lärdom:** när två stegklassers globala
     `@Before`-hooks rör samma tabeller i motsatta riktningar, räcker
     det inte att bara tvinga EN inbördes ordning mellan de två
     metoderna - en delad resurs som både måste tömmas OCH fyllas på i
     rätt ordning kan kräva att en av metoderna delas upp så att
     delarna interfolieras med den andra klassens hook.
- **Verifierat lokalt end-to-end mot en riktig, färsk lokal Postgres
  innan push:** `admin`/`admin` och `readonly`/`readonly` ger båda
  `/login?error`, ett nytt konto kan registreras och loggas in
  automatiskt, ett andra registrerat konto varken ser det första
  kontots vin i listan eller kommer åt det via direkt URL (404).

Detta avslutade Fas 1 (WINE-9 till WINE-18) - appen stödjer flera
oberoende användare, var och en med sin egen, helt privata vinsamling.

## Excel-import (ursprungligt CLI-verktyg, senare ersatt - se Fas 2 nedan)

`tools/import-excel/` var ursprungligen ett **fristående**
engångsprogram (Apache POI), inte en del av den körande applikationen -
egen `pom.xml`, inte ett `<module>` av rot-pom.xml. Modulen är nu
borttagen (se Fas 2, WINE-20) - det här avsnittet beskriver hur den en
gång fungerade.

**Status: byggt och verifierat lokalt (2026-07-17).** Berodde på
`com.example:winecellar` (rotens artefakt) för att återanvända
`Wine`/`WineType`/`Rating`. Krävde en ändring i rotens `pom.xml`:
`spring-boot-maven-plugin` fick `<classifier>exec</classifier>` (senare
borttagen i WINE-20) - utan den skriver `repackage` (bunden till
`package`-fasen) över den vanliga jaren med en Boot-fatjar, vilket gör
den oanvändbar som ett vanligt Maven-beroende.

Skrev direkt via JDBC mot `wines`-tabellen, inte via `WineService`/HTTP.
Bild-kolumnen i själva Excel-filen (Excels "bild i cell", inbäddad rich
data) importerades aldrig - se `VinradParser`/`ImportExcel`.

**Etikettimport från en bildmapp (byggt 2026-07-19, miljövariabeln döpt
om till `WINECELLAR_LOCAL_IMAGE_FOLDER` 2026-07-22 när ExportExcel
började skriva till samma mapp).** `Bildmatchare` matchade filer i en
mapp mot varje vins `name`-fält, exakt filnamnsmatchning. `ImportExcel.
main` kopplade bilden på varje `Wine` via `withImage(...)` **innan**
insert. Två tvetydighetsfall hanterades explicit med utskrivna
varningar: samma filnamnsstam med flera ändelser (hoppas över) och
flera viner med exakt samma namn i Excel-filen (samma bild kopplas till
alla).

**Systembolagets produktnummer fick en egen Excel-kolumn (2026-07-20).**
Källfilen hade tidigare produktnumret hopklistrat som första raden i
samma cell som beskrivningen, delat på den första radbrytningen.
Användaren lade till en ny kolumn direkt efter "Eget betyg", vilket
flyttade alla kolumner efter den ett steg åt höger.

**Exportskript tillagt, samma modul (byggt och verifierat 2026-07-22).**
`ExportExcel` läste `wines`-tabellen och skrev en `.xlsx` i exakt samma
kolumnlayout som `VinradParser` förväntade sig. `VinradSkrivare` gjorde
radskrivningen och delade `VinradParser`s `COL_*`-konstanter.
`Databaskoppling` extraherades ur `ImportExcel` för anslutnings-
uppslagning.
- **Rundtursbegränsningen (VinradParser krävde vintyp/land/producent/namn
  vid återimport, trots att webb-UI:t bara kräver namn) löstes samma
  dag, på användarens uttryckliga begäran om en fullständig rundtripp.**
- **Fälla som dök upp vid den manuella verifieringen:** `pom.xml`s
  `exec-maven-plugin` hade `<mainClass>` hårdkodat direkt till
  `ImportExcel` (inte via en `${...}`-property) - `-Dexec.mainClass=...
  ExportExcel` gjorde alltså ingenting. Fixat med en `exec.mainClass`-
  property.

**Bildexport tillagd (byggt 2026-07-22), sedan utökad till en
fullständig rundtripp samma dag.** Första omgången: `VinradSkrivare.
bild(...)` ankrade varje vins `image` som en vanlig POI-`Picture`.
**MIME-typstöd:** JPEG/PNG/GIF - inte WEBP (inget OOXML-bildformat
finns för det, hoppas över med varning).

**Andra omgången (samma dag): full rundtripp, tre samverkande
ändringar.** 1) `VinradParser` lättades till samma regel som webb-UI:t.
2) `Bildmatchare.ÄNDELSE_PER_MIME` lades till. 3) `ExportExcel.
skrivBildfiler(...)` skrev varje vins bild som en riktig fil i
`WINECELLAR_LOCAL_IMAGE_FOLDER`, döpt exakt som vinets namn.

**Fälla som dök upp under den manuella rundtrippsverifieringen:**
`ImportExcel.bindParametrar` band tidigare `wine_type`/`producer`/
`country` direkt utan null-koll, eftersom `VinradParser` tidigare
GARANTERADE att de aldrig var `null`. Så fort `VinradParser` lättades
kraschade en återimport av ett namn-bara vin med
`NullPointerException` istället för att spara `null`. **Lärdom:** en
ändring i en delad parser/valideringsregel måste spåras till ALLA
anropsplatser som förlitat sig på den gamla garantin.

**Körd mot produktionsdatabasen (2026-07-17), 30 viner sparade utan fel.**
Klever Cloud har inget CLI/konsol att köra verktyget *på* - det kördes
lokalt och pratade med Postgres-tillägget över nätverket. Ingen
dedupliceringslogik i verktyget - kör inte en gång till mot samma
databas.

## Fas 2 (import/export via webben) - WINE-19 till WINE-35

**Beslutet är skrivet ner som [ADR 0014](adr/0014-web-based-excel-import-export.md)
innan implementationen** - avstämt med användaren i en diskussion
(retirera CLI-verktyget helt, återanvänd WINE-6:s dubblettidentitet,
torrkörning/förhandsgranskning före commit, EN gemensam dubblettstrategi
per import, bildnamngivning `<producent>_<namn>_<årgång>` med fallback,
export som xlsx+zip). Stories WINE-19 (ADR) till WINE-26, länkade med
"depends on": WINE-19 → WINE-20 (flytta parser/writer in i huvudappen,
ta bort CLI-modulen) → WINE-21 (bildnamngivning) → WINE-22
(webbexport xlsx)/WINE-24 (webbimport torrkörning) → WINE-23
(bildexport zip)/WINE-25 (webbimport commit) → WINE-26
(acceptanstest/Playwright).

**WINE-20 byggd (2026-07-25): `tools/import-excel/` (hela modulen,
inklusive `pom.xml`, `ImportExcel`, `ExportExcel`, `DatabaseConnection`)
är borttagen.** `WineRowParser`, `WineRowWriter`, `ImageMatcher` (och
deras enhetstester) flyttades **oförändrade i beteende** till
`infrastructure/excel/` i huvudappen - bara paketnamnet ändrades, plus
att klasserna gick från paketprivata till `public`.
- **`ImageMatcher`s matchning var fortfarande namn-bara** i den här
  storyn - bytet till `<producent>_<namn>_<årgång>` med fallback var
  medvetet WINE-21:s jobb.
- **`DatabaseConnection`, `ImportExcel`, `ExportExcel` flyttades INTE**
  - de var CLI-specifika och ersattes av riktiga webbcontrollerroutes i
  WINE-22 till WINE-25, som skriver via `WineService.save(...)`.
- **Apache POI (`poi-ooxml`) lades till som ett vanligt beroende i
  rotens `pom.xml`** - första gången POI blir ett riktigt
  runtime-beroende av den deployade jaren.
- **`<classifier>exec</classifier>` togs bort** - fanns bara för att
  `tools/import-excel` skulle kunna bero på huvudartefakten som ett
  vanligt Maven-bibliotek. Verifierat efteråt: `mvn package` producerar
  återigen en enda `winecellar-0.1.0-SNAPSHOT.jar`, fortfarande en
  riktig Spring Boot-fatjar.
- **`ADR 0010` markerad Superseded av `ADR 0014`** i den här storyn.
- Verifierat: `mvn verify` grön, plus en manuell `mvn package`-kontroll
  av jar-strukturen.

**WINE-21 byggd (2026-07-25): bildnamngivning `<producent>_<namn>_<årgång>`
med fallback.** `ImageMatcher.findImage(...)` bytte signatur från
`findImage(String wineName)` till `findImage(String producer, String
name, Integer vintage)` - försökte i första hand slå upp den
fullständiga identitetsstammen om BÅDE `producer` och `vintage` var
satta, och föll då ALLTID tillbaka till namn-bara uppslagning om det
första försöket inte gav träff. **Denna bredare fallback-logik ändrades
senare i WINE-35, se nedan - fallbacken är INTE längre ovillkorlig.**
- **`identityFileNameStem(producer, name, vintage)`** var en ny `public
  static`-metod på `ImageMatcher`, tänkt att återanvändas av WINE-23.
  Togs senare bort som dödkod i WINE-30 (se nedan).
- **Mellanslag i producent/namn ersattes med understreck** i den
  beräknade stammen - upptäckt under testskrivningen: ett första
  testfall skrev filen som `Pio_Cesare_Barolo_2018.jpg` men
  `identityFileNameStem` hade byggt `"Pio Cesare_Barolo_2018"`
  (bokstavligt mellanslag kvar). Löst med en `withoutSpaces(...)`-
  hjälpare. **Denna regel ändrades senare i WINE-30 - mellanslag bevaras
  nu, se nedan.**
- **`WineRowWriter` rördes INTE** i den här storyn - den skrev bara
  ankrade xlsx-bilder, inte separata bildfiler.

**WINE-22 byggd (2026-07-25): webbaserad export av vinlistan (xlsx).**
Ny `GET /export/xlsx` (`ExportController`) - skriver bara den inloggade
användarens egna viner (`WineService.listWines(owner)`), sorterade på
namn, via `WineRowWriter`.
- **`CurrentUser` extraherad ur `WineController.currentOwner(...)`** -
  andra verkliga anropsplatsen gjorde det värt det.
- **`WineRowWriter` fick `SHEET_NAME`/`writeHeaderRow(Sheet)`** -
  flyttat hit från den borttagna CLI-klassen `ExportExcel`.
- **`ExportControllerTest`** öppnar de faktiska svarsbytes:en med POI:s
  `WorkbookFactory` och läser tillbaka celler, eftersom svaret är
  binärt (xlsx).
- Verifierat manuellt mot en riktig lokal Postgres, `mvn verify` grön.

**WINE-23 byggd (2026-07-25): bildexport som zip-nedladdning.** Ny
`GET /export/bilder.zip` (samma `ExportController`) - en fil per vin
med sparad bild hos den inloggade användaren, byggd i farten med
`java.util.zip.ZipOutputStream`.
- **`ImageMatcher.EXTENSION_BY_MIME` breddad till `public`.**
- **Ny `ImageMatcher.fileNameStem(producer, name, vintage)`** -
  skrivsidans motsvarighet till läsningens `findImage`-fallback.
- **En namnkrock hittad under designarbetet:** två viner med exakt
  samma namn och utan fullständig identitet skulle råka få samma
  beräknade filnamnsstam. `ZipOutputStream.putNextEntry(...)` tillåter
  INTE två poster med samma namn. Löst genom att hoppa över en
  krockande bilds post nummer två och framåt (`Set<String>` håller
  reda på redan använda postnamn). Ingen varning visas för användaren.
- Verifierat manuellt: `unzip -l` visade exakt en fil, namngiven
  `Pio_Cesare_Barolo_2018.png`, byte-identisk med originaluppladdningen.

**WINE-24 byggd (2026-07-25): webbaserad import - torrkörning/
förhandsgranskning, INGET sparas.** Ny `GET/POST /import`
(`ImportController`) och `application.ImportPreviewService`
(kategoriserar redan tolkade `Wine`-kandidater mot `WineService.
checkForDuplicate`). Fem sammanfattningstal (rader totalt, hoppade-över,
fullständiga/partiella dubbletter, rena nya).

**En design-diskussion innan kodningen ändrade lösningen väsentligt.**
Ursprungsplanen (lagra uppladdade bilder rakt i HTTP-sessionen mellan
torrkörning och commit) ifrågasattes av användaren: "kommer det att
fungera med 100 bilder som kanske inte är särskilt komprimerade?". Två
verkliga problem identifierade innan någon kod skrevs:
1. `application.yml`s multipart-gräns var redan `max-request-size: 5MB`
   - en enda bulk-request med ~100 okomprimerade telefonfoton hade
   avvisats direkt.
2. HTTP-sessionen är Tomcats vanliga in-minnet-lagring - tiotals-
   hundratals MB bilddata per pågående import hade legat kvar i
   JVM-heapen så länge sessionen levde.

**Lösning:**
- **Klientsidans Canvas-nedskalning** (`import.html`) - utökad till att
  hantera POTENTIELLT MÅNGA filer via `Promise.all(...)`, med
  skicka-knappen inaktiverad och ett statusmeddelande medan
  nedskalningen pågår.
- **`max-file-size`/`max-request-size` höjda till 10MB/50MB.**
- **Uppladdad xlsx + bildmapp skrivs till en temporär mapp PÅ DISK**
  (`Files.createTempDirectory("winecellar-import-")`) - bara
  mappsökvägen hålls i `HttpSession`.
- **WINE-27 skapad och länkad** - städning av övergivna temp-mappar
  medvetet UPPSKJUTEN, egen story.
- **Upptäckt under den manuella verifieringen:** `ImportControllerTest`
  skapar riktiga temp-mappar på disk vid varje testkörning - bekräftar
  att WINE-27 är ett verkligt, nära förestående behov.
- **Varje radfel räknas som "hoppas över" via ett brett `catch
  (RuntimeException e)`** runt varje rads parsning - medvetet bredare
  än storyns bokstavliga "saknar namn"-formulering.
- Verifierat: `mvn verify` grön, plus en manuell end-to-end-rundtur.

**WINE-25 byggd (2026-07-26): webbaserad import - commit-steget som
faktiskt sparar.** Ny `POST /import/commit`. Läser tillbaka den
torrkörda filen/bildmappen från temp-mappen, tillämpar den valda
dubblettstrategin per rad, sparar via `WineService.save(...)`/
`increaseQuantity(...)`, städar bort temp-mappen efteråt.
- **Post-Redirect-Get med flash-attribut, inte en direkt rendering av
  resultatet** - annars hade en siduppdatering (F5) orsakat en NY,
  dubblerande import-körning.
- **`parseRows` refaktorerad till att ta emot en `InputStream` direkt**
  - delas nu mellan torrkörningen och commit-steget.
- **Två nya enum:er, `FullDuplicateStrategy`/`PartialDuplicateStrategy`**
  (paketprivata nästlade enum:er i `ImportController`).
- **Testfälla hittad av `mvn test`:** två nya MockMvc-tester antog fel
  att `wineService.save(...)` skulle anropas NOLL respektive EN gång -
  testfilens fjärde rad var medvetet en ren, icke-dubblett rad i ALLA
  scenarier och sparades alltså ALLTID.
- **`ImportControllerTest`s dubblettmockning fick riktiga
  `Wine`-fixturer MED `id`** istället för att eka tillbaka
  kandidatvinet självt som "existing".
- Verifierat manuellt, end-to-end: exporterade, laddade upp samma fil,
  valde "öka antal" för fullständiga dubbletter, committade - resultatet
  var korrekt, flaskantalet hade verkligen ökat i databasen.

**WINE-26 byggd (2026-07-26): Playwright-täckning för hela import-/
exportflödet - och en riktig bugg hittad av just det.** Ny
`ImportExportFlowIT`: konto A lägger till ett vin med bild, exporterar
både `.xlsx` och bildzip, konto B laddar upp samma filer via `/import`,
kör torrkörningen, bekräftar, och kontot B:s vinlista verifieras
innehålla vinet med en fungerande bild efteråt.
- **Ingen Cucumber-scenario byggdes för de återstående
  dubblettstrategikombinationerna** - den faktiska logiken bor i
  `ImportController`, ingen application-lagers-tjänst att skriva ett
  Cucumber-scenario MOT. Lades istället till som tre nya `@Test`-
  metoder i `ImportControllerTest`.
- **Playwrights `setInputFiles` på en `webkitdirectory`-input KRÄVER en
  mappsökväg, inte en lista med enskilda filsökvägar.** Löst genom att
  packa upp zip-filen till en EGEN temporär mapp.
- **Riktig produktionsbugg hittad: klientsidans Canvas-nedskalning
  skrev alltid om bildinnehållet till JPEG, men behöll bildens
  URSPRUNGLIGA filnamn (inklusive dess ursprungliga ändelse, t.ex.
  `.png`).** `ImageMatcher.findImage(...)` bestämmer MIME-typ utifrån
  filens ÄNDELSE, inte dess faktiska innehåll - en fil som fortfarande
  hette `....png` men vars bytes nu var JPEG fick alltså MIME-typen
  `image/png` felaktigt rapporterad. **Ingen tidigare verifiering kunde
  ha hittat den här buggen** - bara en RIKTIG webbläsare som faktiskt
  kör den riktiga nedskalnings-JS:en avslöjade missmatchningen. Fixat i
  `import.html`: filnamnets STAM behålls, men ändelsen byts uttryckligen
  till `.jpg`.
- **Testets bildjämförelse är medvetet INTE byte-identisk** - eftersom
  klientsidans nedskalning ALLTID skriver om bilden till en komprimerad
  JPEG, är en förlustfri rundtripp genom `/import` inte ens avsedd.

**[ADR 0015](adr/0015-bulk-import-images-lossy-jpeg.md) skriven
2026-07-26, på användarens initiativ** - fångar formellt beslutet
(redan byggt i WINE-24/verifierat av WINE-26) att bulkimportens bilder
medvetet INTE rundtrippar bit-exakt.

**WINE-29 (2026-07-27): transparens bevaras vid bulkimport - ADR 0015
uppdaterad, inte reverserad.** En bild med transparent bakgrund tappade
sin transparens helt vid bulkimport (rapporterad bugg) - en direkt,
förutsägbar konsekvens av att ADR 0015:s ursprungliga beslut alltid
skrev om till JPEG. Avstämt med användaren innan kodning.
- **`import.html`s Canvas-kod skannar nu alfakanalen** (`getImageData`)
  efter nedskalningen, innan `toBlob` anropas. Helt ogenomskinliga
  bilder är HELT oförändrade - bara bilder med minst en transparent/
  halvtransparent pixel begär `'image/webp'` istället.
- **Filändelsen läses av EFTER `toBlob`, från blobbens FAKTISKA
  `type`** - eftersom en webbläsare som inte kan koda WebP MÅSTE falla
  tillbaka till PNG (aldrig JPEG). Samma klass av bugg som WINE-26 en
  gång fixade skulle annars kunna återuppstå.
- **Verifiering krävde en RIKTIG webbläsare, inte Java-avkodning** -
  JVM:ens `ImageIO` saknar inbyggt WebP-stöd. `ImportExportFlowIT` kör
  istället `Page.evaluate(...)` i webbläsaren själv.
- **Ny testbild krävdes:** den befintliga `EN_PIXEL_PNG`-fixturen visade
  sig vid närmare granskning vara grayscale+alfa men med alfavärde 255
  - triggar inte den nya kodvägen. En ny `HALVTRANSPARENT_PIXEL_PNG`-
  fixtur byggdes istället.

**WINE-32 byggd (2026-07-27): "Bild"-kolumnen i Excel-import/export
borttagen helt - ADR 0011 markerad Deprecated.** Kolumnen lästes redan
aldrig vid import - den enda kvarvarande användningen var att
`WineRowWriter` skrev en ankrad POI-`Picture` dit vid export, en ren
visuell bekvämlighet som aldrig var en del av den faktiska
bildrundtrippen (den går via `/export/bilder.zip`).
- **Kolumnen togs bort helt ur layouten, inte bara tömdes** - layouten
  gick från A-V (22 kolumner) till A-U (21).
- **`WineRowWriter`:** `image(...)`-metoden, `"Bild"` ur `HEADERS`,
  `POI_PICTURE_TYPE_BY_MIME`-kartan och `Drawing<?> drawing`-parametret
  togs bort helt.
- **ADR 0011 markerad Deprecated, med en konkret motivering skriven in
  i ADR:n själv** - båda mekanismerna beslutet en gång beskrev är nu
  borta, och det finns ingen efterträdande ADR.

**WINE-27 byggd (2026-07-28): övergivna temp-importmappar städas nu.**
[ADR 0017](adr/0017-login-triggered-temp-import-cleanup.md) fångar det
arkitektoniska valet: en lyckad inloggning
(`InteractiveAuthenticationSuccessEvent`) triggar ett svep av alla
`winecellar-import-*`-mappar äldre än 2 timmar i OS-temp-katalogen.
- **En andra, mer akut läcka hittades under kodgranskningen:**
  `ImportController.preview()` (torrkörningen) skapade tidigare en
  HELT NY temp-mapp vid varje anrop, även om sessionen redan hade en
  overkommitterad från en tidigare torrkörning. Fixat genom att ta bort
  en eventuell tidigare, ej committerad temp-mapp INNAN en ny skapas.
- **Ny klass `PendingImportCleanup`** (`web`-paketet) - tar emot
  `tempRoot`/`now` injicerat för testbarhet.
- **Testfälla hittad under testskrivningen:** ett första försök satte
  en testmapps ändringstid till 3 timmar bakåt och skrev SEDAN en fil i
  den - vilket i praktiken uppdaterade mappens mtime tillbaka till "nu"
  igen. Fixat genom att skriva filen FÖRST och sätta `FileTime` sist.

**WINE-30 byggd (2026-07-29): bildnamngivning använder partiell
identitet, inte bara fullständig identitet eller namn-ensamt.**
Buggen: `ImageMatcher.findImage` försökte tidigare bara den fullständiga
identitetsstammen när BÅDA `producer` och `vintage` var satta - annars
föll den direkt tillbaka till namn-bara matchning. Två viner med samma
namn men OLIKA partiell identitet förväntade sig då båda samma
namn-bara bildfil.
- **Ny regel (senare skärpt ytterligare i WINE-35):** `fileNameStem`/
  `findImage` byggde stammen av VILKA fält som faktiskt var satta,
  provade den mest specifika stammen vinets satta fält tillåter först,
  och föll tillbaka till namn-bara matchning om det inte gav träff.
- **Kodgranskning (av Claude, på användarens begäran) hittade två saker
  i den första implementationen som fixades i en uppföljande commit:**
  `ImageMatcher.identityFileNameStem` hade blivit dödkod och togs bort.
  README.md:s exportavsnitt beskrev fortfarande den GAMLA regeln och
  uppdaterades.
- **Uppföljningen gick längre än granskningens frågor också:**
  mellanslag inom producent-/vinnamn bevaras nu (tidigare ersattes de
  med understreck) - bara separatorn MELLAN fälten är understreck, t.ex.
  `Château Margaux_Pauillac Rouge_2015`.

**WINE-35 byggd (2026-07-29): bild-fallback till namn-bara matchning
togs bort för rader med känd identitet - upptäckt av användaren efter
att WINE-30 redan var mergad, inte av granskningen.** WINE-30:s
`ImageMatcher.findImage` föll ALLTID tillbaka till namn-bara matchning
om den specifika stammen inte gav träff - oavsett om producent/årgång
faktiskt var kända för raden. Konsekvens: två viner med samma namn men
olika identitet kunde fortfarande råka dela en namn-bara bildfil så
snart bildmappen inte råkade innehålla den mer specifika filen - exakt
den ursprungliga WINE-30-buggen, bara med lägre sannolikhet.
- **Ny regel (nuvarande, gällande):** ingen fallback alls för en rad med
  MINST ett identitetsfält (producent och/eller årgång) satt - hittas
  ingen fil som matchar den specifika stammen exakt kopplas ingen bild.
  En rad helt utan identitet (bara namnet känt) är opåverkad.
- **Fixen förenklade `findImage` dramatiskt** - hela den villkorade
  fallback-grenen blev överflödig och togs bort helt. Metoden är nu bara
  `return findByStem(fileNameStem(producer, name, vintage));`.
- **Tre tester i `ImageMatcherTest` som testade den gamla (nu
  felaktiga) fallback-logiken skrevs om till att förvänta `null`** -
  en riktig fälla att komma ihåg: en bugfix som gör kod ENKLARE kan
  ändå kräva att flera befintliga, tidigare gröna tester medvetet
  vänds till sin motsats.
- **ADR 0014 punkt 5 uppdaterad** - beskrev tidigare fallbacken som
  ovillkorlig, vilket inte längre stämmer.

## E-post som användarnamn, verifiering och "glömt lösenord" - WINE-59 (2026-10-09)

Beslutet står i [ADR 0026](adr/0026-email-username-verification-and-password-reset.md);
nuläget i `CLAUDE.md` ("E-postverifiering och glömt lösenord - nuläge"). Det som
inte är arkitektur men värt att veta:

- **Cucumber-scenarierna körs mot riktig Postgres och den riktiga
  säkerhetskedjan (MockMvc), med en flyttbar testklocka och en mail-fake**
  (`AcceptanceTestBeans`). Tidsregler (24 h / 1 h) testas alltså utan att
  vänta. Rate-limitarna är singleton i minnet och hade läckt mellan
  scenarier; i stället för en test-only-nollställning i produktionskoden
  flyttas klockan 2 h framåt före varje scenario.
- **Ordningen på "enabled"-kontrollen:** Spring Securitys standard kontrollerar
  `enabled` FÖRE lösenordet, vilket hade avslöjat "kontot finns men är
  overifierat" utan att kunna lösenordet. Därför en egen `DaoAuthenticationProvider`
  med kontrollen som post-check. Bieffekt: en WARN vid uppstart om att
  `UserDetailsService`-beanen inte används av den globala AuthenticationManager
  (den används av providern, varningen är kosmetisk).
- **Befintliga tester:** de ~12 testklasser som registrerade konton via
  `RegistrationService` byttes till `TestAccounts` (verifierat konto direkt via
  repositoryt) - annars hade alla behövt e-postformade namn och ett
  verifieringssteg. `DeletedUserAccessTest` loggar numera in via `/login` i
  stället för via registreringens (borttagna) auto-inloggning.
- **Verifiering av migreringen mot gammal data:** `EmailVerificationMigrationIT`
  bygger en scratch-databas med en users-tabell i det gamla formatet och riktiga
  rader, kör migreringsfilen (två gånger) och kontrollerar backfill, NOT NULL och
  att ett nytt overifierat konto inte rörs av omkörningen.

### WINE-59 - granskningsrundor på PR #50 (2026-10-09)

- **Runda 1:** (a) pre-hijacking: `register` för en overifierad adress skriver över
  lösenordshashen och utfärdar nytt token (svar som för ny adress); verifierad adress =>
  "upptaget". (b) `RequestRateLimiter` förbrukas först när ett mail ska skickas, okända
  adresser rör aldrig kartan, hårt tak på kartan. (c) atomär token-inlösen och transaktionell
  `issue` med unikt index. (d) `MailConfigGuard` (uppstartsvarning på Clever Cloud). (e)
  `SmtpMailSender` fångar Throwable, kö på 100. (f) åttaargumentskonstruktorn på `User`
  borttagen (-> `support/TestUsers`). (g) `userDetailsService` trimmar användarnamnet.
- **Runda 2:** överskrivning + revokering vid omregistrering gjordes oberoende av mailkvoten
  (en angripare kunde annars tömma kvoten och göra offrets omregistrering till en no-op).
  `DataIntegrityViolationException` från `issue` fångas och ger tyst neutralt svar.
- **Runda 3:** separata kvoter för omregistrering respektive "ny länk" (en tömd resend-kvot
  hindrade annars ersättningsmailet); överskrivning + revokering atomärt via `AccountWriter`
  med mail efter commit; WARN-loggning i catch-blocken; samtidig förstagångsregistrering
  fångas som "upptaget"; `TokenIssueRaceIT` bevisar mot riktig Postgres vilken exception ett
  förlorat race ger. Tidsskillnaden i `resendVerification` (känd overifierad adress =
  DB-skrivning + mail, okänd = bara hash) accepterades medvetet, se ADR 0026.
- **Runda 4 (designändring):** lösenordsbytet vid omregistrering av en overifierad adress blev
  "pending" och bundet till verifieringstokenet (`pending_password_hash`) i stället för att
  skriva över kontoraden. Det löste tre fynd samtidigt: utelåsning via kvoten, stale-write av
  hela User-raden och att en angripare som bara känner till ett lösenord aldrig kan aktivera
  något. Följder: flera verifieringstokens per användare (tak 3), partiellt unikt index bara för
  PASSWORD_RESET, EN gemensam kvot för verifieringsmail, `AccountWriter` ändrad från
  "skriv över" till atomär aktivering. `TokenIssueRaceIT` skrevs om till ett deterministiskt
  race (tråd A håller en öppen transaktion med ett återställningstoken, tråd B misslyckas alltid)
  med en riktig användare. Tidigare påståenden i kod/CLAUDE.md/ADR om att "omregistrering
  skriver över lösenordet" och "egen kvot för omregistrering" gäller inte längre.
- **Runda 5 (alternativ A, användarens beslut):** lösenordet i registreringen togs bort helt.
  Registreringen frågar bara efter e-postadressen; ett overifierat konto får en slumpmässig,
  kastad lösenordshash, och lösenordet väljs på verifieringslänken (POST förbrukar tokenet,
  sätter lösenordet och markerar kontot verifierat i en transaktion, bara om kontot ännu är
  overifierat). Alla pending-hash-varianter (round 3-4) övergavs: ingen `pending_password_hash`,
  ingen ärvd hash i resend, ingen överskrivning av konton. Omregistrering = "skicka ny länk" under
  en gemensam kvot (hasCapacity före ändring, förbrukning efter lyckad utfärdning). Tillbaka till
  ett token per användare och syfte (unikt constraint över `(user_id, purpose)`); `TokenService`
  förenklades. Migreringen och schema.sql städar nu övergivna varianter av `user_tokens` som
  Hibernate kan ha skapat från tidigare versioner av grenen (UK_-constraint, pending-kolumn,
  partiellt index, dubbletter) och bevisas av `EmailVerificationMigrationIT` mot scratch-databaser.
  Eftersom ett overifierat konto aldrig har ett användbart lösenord kan "måste verifieras"-
  meddelandet inte längre visas efter lösenordskontrollen; alla inloggningsfel ger i stället
  samma svar och inloggningssidan erbjuder en länk till ny verifieringslänk. Den egna
  `DaoAuthenticationProvider`-beanen och `/login?unverified` togs bort.
- **Runda 6:** (1) den egna `DaoAuthenticationProvider`-beanen kom tillbaka (utan failure-handler): `enabled`
  kontrolleras efter lösenordsjämförelsen, så ett overifierat konto kostar samma bcrypt-arbete som fel
  lösenord och svarstiden avslöjar inte kontostatus (bevisat i `LoginVerificationTest` med en spion på
  `PasswordEncoder`). Alla fel ger fortfarande `/login?error`. (2) Städningen av övergivna
  `user_tokens`-varianter flyttades ur `schema.sql` (som körs vid varje start) till enbart den fristående
  migreringsfilen; `schema.sql` ger bara slutläget för en färsk databas. Entitetens `@UniqueConstraint` och
  `schema.sql`:s `CREATE TABLE IF NOT EXISTS` kolliderar inte: Hibernate skapar tabellen först och
  `CREATE ... IF NOT EXISTS` är då ett no-op.

### WINE-65 - uppföljning av WINE-59:s granskning (2026-10-17)

Se ADR 0026 ("Uppföljning") och CLAUDE.md för nuläget. Det som inte är arkitektur:

- **Ingen schemaändring** - därför ingen migrering; allt är kod och konfiguration.
- **`hasCapacity` + `tryAcquire` är inte atomärt** - den gamla `sendNewLink` kontrollerade kvoten först och
  förbrukade den efter utfärdandet, så samtidiga anrop kunde släppa igenom fler än tre. Byttes till
  `tryAcquire` före utfärdande + `release` om något felar. Bevisat med ett trådtest (`RegistrationServiceTest`).
- **Platshållarhashen får inte bli en ogiltig sträng.** En första tanke var en uppenbart ogiltig hash;
  men `DelegatingPasswordEncoder` kastar för ett okänt prefix (500 vid inloggning) och bcrypt avvisar en
  felformad hash direkt (snabbt, vilket avslöjar kontostatus via svarstiden). Lösningen är en fast, korrekt
  formad bcrypt-hash av ett kasserat slumptal.
- **Spring översätter exceptions i transaktionsgränsen** - `PasswordResetAtomicityIT` fick först fel
  undantagstyp (DataAccessException i stället för det kastade); testet kollar meddelandet.
- **Städfelsscenariot** använder en tillfällig databastrigger som avvisar DELETE på `user_tokens` (droppas i en
  `@After`-hook) - ett riktigt fel i stället för en mock i en Cucumber-kontext där alla bönor är äkta.
- **Punkt 8 (full nyckelkarta):** i stället för att ändra kartans beteende begränsas orsaken - det globala
  timtaket klipps till en bråkdel av nyckeltaket (`MailBudget`), så att levande poster inte kan fylla kartan.

### WINE-79 - datumceller måste vara datumformaterade (2026-12-30)

Importen tolkade ett oformaterat tal i datumkolumnen som Excels löpnummer (2024 blev 1905-07-16, 0
blev 1899-12-31), och text försvann tyst. Nu är allt utom en tom cell och ett tal med ett datumvärde i en
datumformaterad cell ett radfel. Vilka tal som är datum beror på arbetsbokens datumsystem (i
1900-systemet minst 1; i 1904-systemet är även 0 ett datum, 1904-01-01). Formatet måste visa år
eller dag: ett rent klockslagsformat avvisas, fast POI räknar det som datumformat. Känd, äldre begränsning: POI skriver ett datum före 1900 som -1,
så ett sådant exporterat datum kan inte importeras igen. 1899-12-31 skrivs som 0 och kunde
importeras tidigare, men avvisas nu.

### WINE-83 - inköpsdatum från 1900-01-01 (2026-12-30)

Formuläret godtog år 1 och uppåt, så en export kunde innehålla ett datum som importen avvisar.
Nu gäller samma gräns (`WineLimits`) i formuläret och vid import. Redan sparade äldre datum
migreras inte: de rättas vid nästa redigering. "Öka antal" vid dubblett validerar inte om vinet
och lämnar datumet orört. Datumfältet har inget `min`-attribut, så att felet kommer från servern
på svenska och inte som webbläsarens egen bubbla.

## Flyttat från CLAUDE.md (WINE-84)

Texten nedan stod i CLAUDE.md fram till WINE-84 och är flyttad ordagrant, under den story den
handlar om. "Nedan", "ovan" och "Kända fällor" syftar på CLAUDE.md som den såg ut då. Texten
speglar läget när den skrevs - nuläget står i CLAUDE.md.

### WINE-4 - engelska i koden (ur CLAUDE.md)

- **Språket i koden är engelska, rakt igenom - inte bara i domänlagret
  (byggt 2026-07-23, WINE-4).** Gäller `domain/`, `application/`,

### WINE-9 till WINE-18 - fleranvändarmigreringen (ur CLAUDE.md)

Den fulla migreringsresan (Fas 1, WINE-9 till WINE-18: datamodell,
formulärinloggning, registrering, scopead vinlista, borttagning av
ADMIN/READONLY, produktionsmigrering av ~30 befintliga viner) finns i
`docs/devlog.md` - flera produktionsdeployer kraschade under vägen på
grund av Hibernate `ddl-auto: update`-begränsningar, se Kända fällor
nedan för den generella lärdomen.

### WINE-10 och WINE-15 - ddl-auto och search_vector (ur CLAUDE.md)

- **Hibernates `ddl-auto: update` är opålitligt för ALTER av en
  redan existerande kolumn** (typbreddning, NOT NULL-tillägg) **så fort
  en genererad kolumn (`GENERATED ALWAYS AS ... STORED`) beror på den
  kolumnen.** Flera produktionsdeployer kraschade i tur och ordning
  (`cannot alter type of a column used by a generated column`) när
  Hibernate fick skäl att göra en fullständig kolumngenomgång av
  `wines` - beteendet visade sig opålitligt/svårförutsägbart
  (styrs av intern `HashMap`-iterationsordning), inte en konsekvent
  bugg att fixa vid källan. Lärdomar, i tur och ordning: (1) gör en
  nödvändig typbreddning/skärpning SJÄLV via en explicit engångs-SQL-
  migrering, lita inte på att en enskild lyckad deploy bevisar att
  Hibernates ALTER faktiskt gick igenom; (2) om en genererad kolumn
  (som `search_vector`) riskerar att blockera framtida ändringar av de
  kolumner den beror på, underhåll den istället via en TRIGGER
  (vanlig `tsvector`-kolumn + `BEFORE INSERT OR UPDATE`-trigger) - en
  vanlig kolumn har ingen Postgres-begränsning mot att ALTER:a det den
  "hör ihop med". Se `docs/devlog.md` (WINE-10/WINE-15) för den
  fullständiga, tre rundor långa resan fram till den här slutsatsen.

### WINE-15 - ADMIN/READONLY borttagna (ur CLAUDE.md)

- Öppen självregistrering på `/registrera` - vem som helst kan skapa
  ett konto (med en e-postadress som användarnamn, som måste verifieras via
  mail innan inloggning - sedan WINE-59, se nästa avsnitt). Varje användares vinlista är helt privat (`owner_id` på
  `wines`, `NOT NULL`) - ingen delning. Det finns en enda adminroll (WINE-61, ADR 0025) - se
  "Flera användare - nuläge". De tidigare
  hårdkodade `admin`/`readonly`-kontona och `WINECELLAR_ADMIN_PASSWORD`
  är helt borttagna.

### WINE-20 - CLI-verktyget ersatt (ur CLAUDE.md)

Webbaserad (Fas 2), inte längre ett fristående CLI-verktyg - det gamla
`tools/import-excel/`-verktyget (se
[ADR 0010](docs/adr/0010-excel-tool-standalone-module.md), Superseded)
är borttaget. `WineRowParser`/`WineRowWriter`/`ImageMatcher` lever kvar
i `infrastructure/excel/`.

### WINE-25 - importens dubblettstrategi (inaktuell text, ersatt av ADR 0018) (ur CLAUDE.md)

- **Import** sker i två steg: `POST /import` (torrkörning - parsar och
  dubblettkontrollerar, sparar INGENTING) och `POST /import/commit`
  (sparar faktiskt, enligt vald dubblettstrategi per dubbletttyp).

### WINE-32 - "Bild"-kolumnen (ur CLAUDE.md)

- "Bild"-kolumnen i själva `.xlsx`-filen finns inte längre (borttagen i
  WINE-32, se [ADR 0011](docs/adr/0011-excel-image-roundtrip-dual-mechanism.md),
  Deprecated) - all bildhantering går via `/export/bilder.zip`/
  mappuppladdningen, inte via kalkylbladet.

### WINE-36 - skrivregler för ADR:er (ur CLAUDE.md)

- **`docs/adr/`** - bindande arkitektur-/designbeslut, en fil per
  beslut. Mall och skrivregler (bl.a. att undvika citerade metod-/
  klassnamn, felmeddelanden och kodsnuttar i löptexten - tillagt
  WINE-36, 2026-08-06, efter att ADR:erna hade driftat mot att bli
  kod-dokumentation) finns i `docs/adr/README.md` - läs den innan du
  skriver en ny ADR eller ändrar en befintlig.

### WINE-37 - toast och länkflytt (ur CLAUDE.md)

- **UI-testfälla att komma ihåg:** `WineListResponsiveIT`/
  `ImportExportFlowIT` klickar länkar där de faktiskt sitter i UI:t.
  Flyttas en länk till en annan sida (som export gjorde i WINE-37) går
  testet i timeout, inte ett tydligt "hittade inte elementet" - och
  Surefire-sviten ensam avslöjar det INTE. Kör `mvn verify`, inte bara
  `mvn test`, efter varje ändring av navigationen.

- **`z-index` gör att ett `position: fixed`-element ritas OVANPÅ annat
  innehåll, inte att det undviker det.** Toasten flyttades från botten
  till högst upp/mitten (WINE-37, efter att bottenplaceringen visade sig
  för lätt att missa) - ett första försök med `top: 1rem` gav ett
  uppmätt ~9px 2D-överlapp mot toppradens titeltext ("Vinkällaren"), som
  toasten då hade ritats rakt ovanpå i stället för bredvid. Lösningen är
  att placera den under toppraden (`top: 4.5rem`), inte att finjustera
  mot en specifik textbredd - särskilt eftersom `fragments/topprad.html`
  delas av flera sidor med olika (och på formulärsidan dynamisk) titel.

- **Blanda aldrig `animation` (`@keyframes`) och `transition` på SAMMA
  CSS-egenskap på samma element.** `.toast` gjorde det först för
  `transform` (in-animation via keyframes, uttoning via transition) -
  gav ett kort men mätbart felläge exakt när animationen tog slut och
  elementet föll tillbaka till basregelns värde, särskilt märkbart när
  keyframes använde `translate(-50%, Ypx)` men basregeln `translateX(-50%)`
  (två syntaktiskt olika sätt att uttrycka "samma" transform, som
  webbläsaren inte alltid behandlar som likvärdiga vid övergången).
  Lösning: låt `transform` (centrering) vara en helt konstant basregel
  som varken animation eller transition rör - animera bara `opacity`.

### WINE-41 och WINE-42 - "Antal flaskor minst" (ur CLAUDE.md)

**`User.defaultMinQuantityFilter` (WINE-41, semantiken ändrad från
"fler än" till "minst" i WINE-42)** är vinlistans sparade "Antal flaskor
minst"-standardval - default 1 för ett nytt konto (se
`RegistrationService`), redigerbart i Inställningar
(`SettingsController`/`installningar.html`, `POST /installningar/
antal-flaskor-filter`). `WineController.wineCellar(...)` faller
tillbaka till det sparade värdet när `GET /` saknar en explicit
`minQuantity`-queryparameter - en explicit parameter (bokmärke, delad
länk, eller ett ändrat filterpanelsvärde för sessionen) åsidosätter
alltid det sparade valet, samma princip som `sort`/`direction`.
`SearchCriteria.minQuantity` är ett tröskelvärde (`wine.quantity() >=
criteria.minQuantity()` i `WineService.search(...)`, inklusive
tröskelvärdet självt - **ändrad från strikt "fler än" till "minst" i
WINE-42** efter att ett negativt värde visade sig vara ett obekvämt sätt
att se utdruckna viner igen; ett filter satt till 0 visar numera även
0-antal-viner, vilket gjorde 0 till byggarens naturliga "ingen
begränsning"-default), inte en facett som de övriga fälten i recorden.
Kolumnen `users.default_min_quantity_filter` lades till som NULLABLE i
`UserEntity`s annotering och skärptes till NOT NULL DEFAULT 1 (ändrad
från 0 i WINE-42, se `db/migrations/2026-09-08-bump-default-min-
quantity-filter-to-one.sql` för engångsmigreringen av redan existerande
kontons sparade värde) i `schema.sql` i stället - samma mönster som
`wines.owner_id`/`wines.quantity` (se Kända fällor om Hibernates
`ddl-auto: update`).
Filterpanelens "antal aktiva filter"-badge räknar bara med det här
filtret när det faktiska värdet (URL-parameter eller sparad default)
AVVIKER från användarens sparade default - annars hade badgen alltid
visat minst 1 för varje inloggad användare, även utan något aktivt val
i den aktuella sessionen.

### WINE-43 - Secure-flaggan på cookies (ur CLAUDE.md)

- **Session-/remember-me-cookiens `Secure`-flagga förutsätter att appen
  faktiskt VET att anropet gick över HTTPS (WINE-40, kodgranskningsfynd,
  löst i två steg i WINE-43 - se ADR 0020).**
  Spring Security sätter `Secure` baserat på om requesten "är säker"
  enligt servletcontainern, vilket bara stämmer om appen själv
  terminerar TLS. Clever Cloud terminerar TLS i en framförliggande
  reverse proxy/load balancer och vidarebefordrar ett vanligt HTTP-anrop
  internt, med det ursprungliga protokollet signalerat via en
  `X-Forwarded-Proto`-header - bekräftat av Clever Clouds egen
  dokumentation (deras plattformsdokumentation för applikationsruntimes
  beskriver load balancern framför appen och anger explicit att
  `X-Forwarded-Proto` alltid är satt på plattformen; deras tekniska
  blogg beskriver samma sak för JVM-baserade ramverk specifikt).
  `server.forward-headers-strategy: framework` är därför satt i
  `application.yml` - ramverkets (Spring Framework/spring-web, inte
  Spring Security) `ForwardedHeaderFilter` läser headern.
  **Automatiskt bekräftat av `ForwardedHeadersIT` (WINE-43) mot en
  riktig inbäddad servletcontainer, med ett verkligt, förvånande
  resultat i två delar, inte en:** remember-me-cookien (skriven av
  Spring Securitys eget applikationslager, som läser requestens
  "är säker"-status via samma request som filtret satte upp) FÅR
  `Secure` satt korrekt. Den vanliga sessionscookien (JSESSIONID) FÅR
  DET INTE, trots samma header - Tomcat skapar och skriver den cookien
  via sin egen, interna request-hantering, som ligger utanför/före den
  Spring-nivå-wrappring `ForwardedHeaderFilter` sätter upp; bara en
  servletcontainer-nivå-lösning (den "native"-strategin, som kräver
  Clever Clouds interna proxy-IP-intervall - se nästa stycke för varför
  den avvisades) hade åtgärdat även sessionscookien via samma mekanism.
  Den ursprungliga WINE-43-dokumentationen påstod felaktigt att båda
  cookies skyddades av `framework`-strategin ensam, ett antagande som
  aldrig var testat förrän detta automatiska test skrevs.
  **Löst (samma story, efter eskalering till arkitekt och användaren):**
  sessionscookien tvingas nu säker explicit via
  `server.servlet.session.cookie.secure: true`, men BARA i en ny
  `application-prod.yml`-profil - inte i huvudkonfigurationen, eftersom
  en generell inställning hade gjort lokal `mvn spring-boot:run` över
  vanlig HTTP obrukbar (en webbläsare skickar aldrig en säkert flaggad
  cookie tillbaka över en osäker anslutning, så inloggningen hade sett
  ut att fungera men aldrig hållit i sig mellan requester). **Kräver ett
  manuellt steg i drift: miljövariabeln `SPRING_PROFILES_ACTIVE=prod`
  måste sättas i Clever Cloud-konsolen** för att profilen faktiskt ska
  aktiveras - den slår inte på sig själv bara för att appen körs i
  produktionsmiljön, och ingen tidigare story har satt den. Utan den
  miljövariabeln fortsätter sessionscookien vara osäker i produktion,
  precis som innan den här fixen. Verifierat av `ForwardedHeadersIT`
  under båda profilerna: sessionscookien blir säker med `prod`-profilen
  aktiv (och det stående `X-Forwarded-Proto`-behovet för remember-me-
  cookien kvarstår oförändrat), och förblir osäker i default-profilen så
  att lokal HTTP-utveckling inte går sönder.
  **Medvetet accepterad risk (samma story, se ADR 0020):**
  `framework`-strategin litar på `X-Forwarded-Proto` från VILKEN
  källa som helst, utan någon motsvarighet till den käll-IP-allowlist
  som servletcontainerns egen ("native") strategi hade haft. Skulle
  Clever Clouds proxy någon gång inte strippa en klients egen sådan
  header, eller skulle appen bli nåbar förbi proxyn, kan en förfalskad
  header i teorin få `Secure`-flaggan att sättas felaktigt - men
  webbläsare avvisar ändå en `Secure`-flaggad cookie som tas emot över
  ett faktiskt osäkert (HTTP) svar, vilket begränsar den praktiska
  skadan. Bedömt som en rimlig avvägning för appens nuvarande skala
  och avsaknad av känsliga data, inte en brist som ska åtgärdas senare.
  **Kompletterande, separat accepterad risk (upptäckt vid en
  uppföljande kodgranskning, samma story, se ADR 0020).**
  `ForwardedHeaderFilter` litar på samma sätt på `X-Forwarded-Host`/
  `-Port`/`-Prefix`, utan källbegränsning - vilket i teorin kan påverka
  Spring Securitys omdirigeringsmål direkt efter en lyckad inloggning
  (`DefaultSavedRequest`). Täcks INTE av föregående styckes
  cookie-specifika resonemang, så det är ett separat, kompletterande
  beslut, inte en förlängning av det. Bedömd praktisk skada är ändå
  LÄGRE än cookie-risken - exploatering kräver att angriparen
  kontrollerar headrarna i offrets egen förfrågan, inte bara en klickad
  länk som ett klassiskt öppet omdirigeringsproblem. Medvetet
  accepterat, samma avvägning som ovan.

### WINE-44 - redigera-ikon och "Ta bort" (ur CLAUDE.md)

- **Redigera-ikonen (WINE-44, ersatte en textlänk) ligger inne i
  "Detaljer" på mobil, men direkt synlig på desktop** -
  `.detalj-atgarder` är samma delade `<div>` i båda fallen, och
  återanvänder `.topprad-ikonlank` (tema.css) för själva ikonlänkens
  utseende trots namnet - en generisk "ikonknapp"-stil, inte något
  topprad-specifikt. **"Ta bort" finns inte längre i vinlistan alls**
  (samma WINE-44) - se `vin-formular.html`s "Farlig zon" nedan.
- **Tabellhuvudets `colspan` på mobilens gamla tabellrad**-mönstret
  finns inte längre (desktopvyn är kort-baserad, inte en `<table>`) -
  se Kända fällor nedan om `.vk-bildyta`s bildjustering om den CSS:en
  någonsin behöver röras igen.

- **Återkoppling efter spara/redigera/ta bort** (`.toast` i tema.css,
  `${feedback}` i vinkallare.html): lägg till/redigera/ta bort (den
  sistnämnda flyttad till en POST+redirect i WINE-44, se nedan)
  redirectar, så meddelandet MÅSTE sättas via `RedirectAttributes.
  addFlashAttribute` (ett vanligt Model-attribut vore borta redan innan
  GET / körs). **`event.detail.target` i en `htmx:afterSwap`-lyssnare är
  INTE en pålitlig referens till det nya innehållet vid
  `hx-swap="outerHTML"`** - target-elementet ersätts ju självt. Sök i
  `document` i stället för att lita på den referensen, annars körs
  aldrig bortfoningen efter en htmx-swap (upptäcktes bara av ett
  Playwright-test som faktiskt väntade ut hela 3-sekunderstimern, inte
  av att toasten syntes - den syntes fint, den försvann bara aldrig).
  Lärdomen gäller fortfarande om ett framtida state-ändrande htmx-anrop
  läggs till, men är sedan WINE-44 inte längre den vägen toasten
  faktiskt visas - se nästa punkt.
- **"Ta bort" flyttades från vinlistan till redigera-sidan i WINE-44**
  ("Farlig zon" i `vin-formular.html`, `POST /wines/{id}/radera`) -
  vinlistans htmx-baserade `DELETE /wines/{id}` (en direkt render av
  `#vinlista`-fragmentet i samma request, ingen redirect) finns inte
  längre. Motiveringen: redigera-sidan är ingen htmx-fragmentkontext, så
  en vanlig POST+redirect med flash-feedback (samma mönster som
  lägg till/redigera) är den naturliga formen där, snarare än att bygga
  ut htmx dit. Bekräftelsen inför raderingen är ett native
  `<dialog>`-element (öppnas/stängs med ett par rader JS,
  `showModal()`/`close()`), medvetet INTE `window.confirm()` - vissa
  webbläsarinställningar blockerar `confirm()` som en popup, vilket hade
  gjort raderingen obrukbar utan tydligt fel i just de lägena. `dialog`/
  `dialog::backdrop`-baststilen ligger i tema.css (`.knapp-farlig` för
  den destruktiva knappstilen, samma dämpade ram-i-stället-för-fylld-yta-
  princip som `.knapp-sekundar`), sidspecifikt innehåll i
  `vin-formular.html`.

- **CSRF är påslaget.** `thymeleaf-extras-springsecurity6` injicerar
  automatiskt CSRF-token i varje `th:action`-formulär; `vinkallare.html`
  har en `htmx:configRequest`-lyssnare som lägger till CSRF-headern på
  htmx-anrop (`hx-delete`), läst från två `<meta>`-taggar i `<head>`.

### WINE-47 - Clever Cloud-variabler och uppstartsvakter (ur CLAUDE.md)

- Clever Cloud-deployen: `clevercloud/maven.json` pekar ut
  `spring-boot:run`, PostgreSQL-tillägget måste länkas till den
  specifika appen (länken följer inte med automatiskt om appen skapas
  om), och HikariCP-poolstorleken behöver hållas rimlig mot Clever
  Clouds instansstorlek. Miljövariabler som måste sättas i Clever
  Clouds konsol för att respektive funktion ska vara säker/fungera i
  produktion: `WINECELLAR_ANTHROPIC_API_KEY` (etikettskanning, se
  "Säkerhet - nuläge"), `WINECELLAR_REMEMBER_ME_KEY` (signerar
  "håll mig inloggad"-cookien, se `SecurityConfig` - saknas den är
  remember-me bara avstängt, inte osäkert, men funktionen fungerar då
  inte i produktion. **Sedan WINE-47 loggar `RememberMeKeyGuard`
  (`web`-paketet) en varning vid uppstart** om Clever Cloud-drift känns
  igen (samma `POSTGRESQL_ADDON_HOST`-signal som `ProdProfileGuard`
  redan litar på) men nyckeln ändå saknas/är blank - byggd efter att
  nyckeln visade sig faktiskt saknas i produktion, vilket gjorde "håll
  mig inloggad" helt overksamt utan att något syntes för användaren
  förutom att bli utloggad efter sessionens vanliga timeout. Samma
  "billigt säkerhetsnät, inte en fix i sig"-princip som
  `ProdProfileGuard` nedan - nyckeln sätts fortfarande inte automatiskt)
  och `SPRING_PROFILES_ACTIVE=prod` (aktiverar `application-prod.yml`,
  som tvingar sessionscookien säker - se Kända fällor nedan om varför
  det inte kan vara på som standard; saknas den här variabeln är
  sessionscookien osäker i produktion. **Sedan WINE-43 loggar
  `ProdProfileGuard` (`web`-paketet) en varning vid uppstart** om Clever
  Cloud-drift känns igen (samma signal som datasource-URL:en redan
  litar på, `POSTGRESQL_ADDON_HOST`) men `prod`-profilen ändå inte är
  aktiv - ett billigt säkerhetsnät mot just den här
  fail-insecure-fällan, inte en fix i sig; profilen aktiveras
  fortfarande inte automatiskt). **Sedan WINE-59 (ADR 0026) krävs även
  `WINECELLAR_BASE_URL` (appens publika HTTPS-adress, byggs in i
  länkarna i verifierings-/återställningsmail - saknas den pekar mailen på
  localhost) och SMTP-variablerna `WINECELLAR_MAIL_HOST`/`_PORT`/
  `_USERNAME`/`_PASSWORD`/`_FROM`** (se "E-postverifiering och glömt
  lösenord - nuläge"; saknas `WINECELLAR_MAIL_HOST` startar appen ändå men
  inga mail skickas, så inga nya konton kan aktiveras; `MailConfigGuard` (`web`) loggar
  en varning vid uppstart om Clever Cloud-drift känns igen men någon av dem saknas, eller
  om `WINECELLAR_MAIL_STARTTLS=false` - samma säkerhetsnät-princip som `RememberMeKeyGuard`.
  Valfria, har defaultvärden: STARTTLS och de fyra mailtaken `WINECELLAR_MAIL_MAX_PER_*`/
  `WINECELLAR_MAIL_RESET_MAX_PER_*`, se README och WINE-65-stycket nedan).

### WINE-48 - hamburgarmenyn (ur CLAUDE.md)

- **Navigationen:** hamburgarmeny i toppraden (WINE-48, ersatte en
  direkt kugghjulslänk) → `/installningar` (som i sin tur samlar import
  `/import`, export `/export` och Logga ut) och `/chatt`. Import/export
  ligger alltså INTE längre som knappar på vinlistan, och chatten är
  aldrig det heller. `fragments/topprad.html` delas av alla inloggade
  sidor (menyn när `tillbakaLank` är null, annars tillbaka-pil) - ett
  `<details>/<summary>`-par utan egen JS, samma no-JS-mönster som
  filterpanelen och mobilkortens "Detaljer". Ingen "stäng vid klick
  utanför"-logik - en meny-navigering stänger den ändå indirekt.

### WINE-50 - eget betyg som fritext (ur CLAUDE.md)

  fortfarande validerat via `Rating.fromLabel`). En engångsmigrering
  (`db/migrations/2026-09-16-own-rating-to-freetext.sql`, speglad i
  `schema.sql` för nya databaser) konverterar redan lagrade korta
  konstantnamn (`"R16"`) till sina fulla etiketter och släpper
  CHECK-constrainten INNAN kolumnen breddas - `own_rating` ingår inte i
  `search_vector`-uttrycket, verifierat explicit (inte antaget) innan
  migreringen skrevs, så den kända "cannot alter type of a column used
  by a generated column"-fällan (se Kända fällor) gäller inte här.

- **`SortField`-fälla att undvika vid ändring:** varje konstants
  comparator bygger `nullsLast(...)` **efter** att riktningen redan
  avgjort om ordningen ska vara `.reversed()`, inte tvärtom - annars
  hamnar `null`-värden överst vid fallande sortering istället för sist.
  Betygsfälten sorteras via `Rating.ordinal()` (deklarerad i fallande
  betygsordning), inte etikettens bokstavsordning -
  `Comparator.comparing(Rating::ordinal).reversed()` är "stigande" för
  ett betygsfält. Se `docs/devlog.md` för de Gherkin-scenarier som
  ursprungligen avslöjade båda varianterna av felet. **Gäller sedan
  WINE-50/[ADR 0022](docs/adr/0022-own-rating-freetext.md) bara
  `MUNSKANKARNA_RATING`** - `OWN_RATING` blev fri text (se ovan) och har
  ingen betygsordning kvar att sortera efter. Fältet behölls ändå som
  sorteringsalternativ (arkitektbeslut efter eskalering - varken en
  Rating-igenkänning av texten eller en borttagning ur
  sorteringsalternativen byggdes). `SortField.OWN_RATING` sorterar i
  stället på en ren, skiftlägesokänslig strängjämförelse - EXAKT samma
  mönster och riktningssemantik som NAME/PRODUCER/COUNTRY, ingen
  specialbehandling av riktningen (bekräftat av användaren: "stigande"/
  "fallande" ska följa den vanliga alfabetiska ordningen, precis som för
  alla andra textfält). Ingen tolkning/parsning av texten byggs för att
  efterlikna en numerisk ordning - fältet ger alltså INTE en riktig
  betygsrangordning (till skillnad från `MUNSKANKARNA_RATING`): "10 ..."
  hamnar t.ex. FÖRE "9 ..." i stigande ordning, eftersom "1" < "9"
  bokstavsordning. Ett medvetet accepterat beteende för ett fält som är
  fri text per design, inte en bugg att fixa.

- **En handskriven datamigrering som både KONVERTERAR data och LÄTTAR
  PÅ/TAR BORT en begränsning måste göra det i rätt ordning: släpp/lätta
  på begränsningen FÖRE konverteringen, inte efter (WINE-50, hittat av
  användaren mot en riktig, långlivad lokal databas med gamla data -
  hade kraschat en riktig produktionsdeploy).** `own_rating`s
  engångsmigrering (både `schema.sql` och den fristående SQL-filen)
  körde ursprungligen en `UPDATE ... CASE`-sats som skrev fulla
  betygsetiketter INNAN den gamla `CHECK`-constrainten (som bara
  tillät de 29 korta koderna) togs bort - `UPDATE`-satsen kraschade
  alltså mot sitt eget, ännu inte borttagna villkor. **En vanlig
  Postgres `CHECK`-constraint valideras per statement, inte vid
  `COMMIT`** - att slå in hela migreringen i en transaktion räddar
  INTE den här klassen av fel, till skillnad från vad man kan tro.
  **Varför `mvn verify` inte fångade det:** alla Testcontainers-baserade
  tester kör mot en FÄRSK, tom databas, där en sådan `UPDATE ... WHERE
  <kolumn> IS NOT NULL` blir ett ofarligt no-op (inga rader matchar) -
  statement-ordningen mellan konvertering och begränsningsändring syns
  alltså aldrig i testsviten, oavsett hur grön den är. Samma
  grundklass av fälla som `ddl-auto: update`/`search_vector`-sagan
  ovan (ett schema-relaterat ordningsproblem som bara en databas med
  FAKTISKA, redan existerande data avslöjar) - fast för en handskriven
  migrering den här gången, inte Hibernates auto-DDL. **Verifieringsmetod
  värd att återanvända för framtida liknande migreringar:** starta en
  riktig lokal databas, sätt in en rad som representerar det GAMLA
  tillståndet (t.ex. via en tillfällig, manuellt återskapad gammal
  begränsning + ett gammalt värde), kör migreringen mot den, och
  bekräfta både att den lyckas OCH att datat konverterades korrekt -
  en tom Testcontainers-databas bevisar ingetdera.

### WINE-51 - taggar (ur CLAUDE.md)

  måste uppdatera hela verktygsraden (kryssrutor, sökfält), inte bara
  vinlistans htmx-fragment. Sedan WINE-51 återanvänds SAMMA `.chips`/
  `.chip`-grundstil (flyttad från `vinkallare.html` till `tema.css`,
  ADR 0019) av tre olika saker som alla ser likadana ut men beter sig
  olika: filterchipsen ovan (länkar), vinformulärets valda taggar
  (`<span>`/`<input type="checkbox">`-par, kryssrutan ÄR "ta bort"-
  kontrollen - se nedan) och vinlistans egna, rent informativa
  tagg-chips på korten (varken länk eller kontroll).
- **`Wine.tags` (WINE-51) är en egen junction-tabell (`wine_tags`,
  `wine_id`/`tag`), INGEN separat taggar-uppslagstabell** - samma "fri
  text, normalisera inte i onödan"-princip som `location`/`grapes`.
  `Wine.tags()` är ALDRIG `null` (till skillnad från de flesta andra
  fälten) - `Wine.Builder.tags(...)` normaliserar `null` till en tom
  `TreeSet` och lagrar VARJE tilldelning som en ny `TreeSet`, så
  iterationsordningen är alfabetisk och deterministisk överallt
  (vinlistans kort, vinformulärets chips, filterpanelen) utan att någon
  anropsplats behöver sortera själv. `WineEntity.tags` är en
  `@ElementCollection(fetch = FetchType.EAGER)` - EAGER av exakt samma
  skäl som `owner` (se nedan): `open-in-view: false` stänger Hibernate-
  sessionen så fort ett repository-anrop returnerar, och en lat samling
  hade kastat `LazyInitializationException`. Ett eget Cucumber-scenario
  (`vin-persistens.feature`) verifierar detta mot en RIKTIG Postgres,
  inte bara `InMemoryWineRepository` - taggar lever i en helt annan
  tabell än resten av vinet, så en tyst trasig mappning hade annars
  bara synts i produktion. `WineService.distinctTags(owner)` härleder
  filterpanelens kryssrutor OCH vinformulärets autocomplete-förslag från
  samma källa (samtliga av ägarens vinets distinkta taggar) - ingen
  cachning, precis som `originTree()`. **Autocompleten byggdes
  ursprungligen (WINE-51) som en ren HTML `<datalist>` kopplad via
  `list="..."` - visade sig i produktion (WINE-52) inte fungera alls i
  mobila webbläsare** (iOS Safari saknar helt stöd för `<datalist>` på
  textinputs, ett långvarigt, aldrig åtgärdat WebKit-beteende; Android
  Chrome har historiskt haft inkonsekvent/opålitligt stöd). Ersatt av en
  egen, enkel JS-dropdown (`vin-formular.html`) som beter sig identiskt
  oavsett plattform - `<datalist id="tagg-forslag">` finns kvar i DOM:en,
  men bara som en enkel, serverrenderad DATAKÄLLA som skriptet läser
  `<option>`-värdena ur; inputen har inte längre ett `list`-attribut, så
  webbläsaren renderar aldrig sin egen, opålitliga variant.

### WINE-52 - tagg-autocompleten och synlighetstester (ur CLAUDE.md)

  **Den EGNA dropdownen hade i sin tur ett eget klippningsfel, hittat av
  en riktig användare EFTER att WINE-52 redan var mergad** (mvn verify
  och samtliga Playwright-test var gröna ändå - se Kända fällor för den
  generella lärdomen om `Locator.isVisible()`). `<ul id=
  "tagg-forslagslista">` byggdes ursprungligen inne i "Taggar"-fältet,
  positionerad `position: absolute` relativt fältet - men fältet är
  sista raden i sin `.kort`, och `.kort` har `overflow: hidden` (för att
  klippa runda hörn), vilket klippte bort större delen av listan oavsett
  antal träffar. Löst genom att flytta `<ul>`:en till `<body>` i JS
  (en gång vid sidladdning) och positionera den `position: fixed`,
  beräknat från inputens `getBoundingClientRect()` vid varje visning
  samt vid scroll/resize medan den är öppen - `position: fixed` klipps
  inte av någon förälders `overflow`. Listan "flippar" dessutom till att
  visas OVANFÖR inputen i stället för nedanför om utrymmet nedanför inte
  räcker (vanligt eftersom "Taggar" ofta hamnar nära nederkanten av den
  synliga ytan, särskilt på mobil) - höjden mäts genom att tillfälligt
  visa listan och läsa dess faktiska (eventuellt max-height-begränsade)
  höjd, ingen uppskattning.
  **Tredje rundan på samma ställe (användarrapport efter att även den
  fixen mergats: "visar bara 1 tagg"): listans höjd begränsades bara av
  en FAST `max-height` (12rem), aldrig av det faktiskt lediga
  utrymmet.** Rymdes listan varken ovanför eller nedanför renderades den
  ändå i full höjd nedanför och spillde ut under skärmkanten/
  tangentbordet - och `overflow-y: auto` hjälpte inte, eftersom den
  scrollar inuti listans egen 12rem-box, inte inom resten av den synliga
  ytan. `positioneraFörslag()` sätter därför numera också en DYNAMISK
  `maxHeight` utifrån utrymmet på den valda sidan (med 12rem kvar bara
  som tak), och väljer den sida som har MEST plats när ingen av dem
  rymmer hela listan. Listans egen scrollposition sparas över
  ompositioneringen (annars rycks användaren tillbaka mot listans början
  varje gång sidan scrollas), och listans EGNA inre scroll-händelser
  triggar inte en ompositionering alls.
  **Förslag visas dessutom bara när användaren skrivit något** som
  matchar en befintlig tagg - tidigare öppnades hela tagglistan redan på
  fokus, vilket både var något annat än vad "autocomplete" utlovar
  (användarens egna ord) och gjorde höjdproblemet värst möjligt: alla
  taggar på en gång, på den minsta möjliga ytan.
  **Två efterföljande granskningsfynd på samma funktion**, båda
  åtgärdade: (1) bredden sätts numera FÖRE höjdmätningen i
  `positioneraFörslag()` - listan ligger i `<body>` och är
  shrink-to-fit mot viewporten tills bredden sätts, så en lång tagg som
  ryms på en rad vid den bredden men radbryts vid inputens smalare bredd
  mättes en rad för kort vid den allra första visningen (uppmätt:
  296px mot 211px, en rad mot två). (2) Begränsningen sätts numera som
  BARA det lediga utrymmet i stället för `min(uppmätt höjd, utrymmet)`,
  via CSS-variabeln `--forslag-tillgangligt` som `max-height:
  min(12rem, var(...))` läser - 12rem-talet finns därmed bara i CSS:en,
  och en felmätt höjd kan inte längre klämma ihop boxen: mätningen styr
  numera bara VILKEN SIDA listan öppnas åt, aldrig hur mycket som syns.
  **Just det - att begränsningen numera är strukturellt oberoende av
  mätningen - avslöjade i sin tur att `VinFormularIT`s ursprungliga
  regressionstest för (1) i praktiken bara skyddar (2)**, hittat vid en
  uppföljande granskning (PR #37) med en riktad negativ kontroll (bara
  ordnings-fixen (1) återinförd, begränsnings-fixen (2) kvar - testet
  förblev grönt). Testet döptes om
  (`skaInteKlämmaIhopListanNärHöjdenMätsFelVidFörstaVisningen`) för att
  spegla vad det FAKTISKT bevisar, och ett eget test tillkom för (1):
  `skaVäljaDenSidaSomFaktisktRymmerListanVidEttGränsläge` verifierar
  SIDVALET (inline `style.top`) vid ett uppmätt gränsläge där en felmätt
  höjd väljer fel sida utan att det syns som avklippt innehåll (eftersom
  (2) ändå begränsar till den valda sidans lediga utrymme) - en
  påminnelse om att en förbättrad felhantering på ETT ställe kan tysta
  ett annat tests förmåga att bevisa vad det påstår sig bevisa.
  `markera()` (ArrowDown/ArrowUp) scrollar dessutom fram den markerade
  posten med `scrollIntoView({block: 'nearest'})` - "scrolla inuti
  listan" är ingen väg för den som navigerar med tangentbordet, och utan
  det kunde användaren trycka Enter på en post hen aldrig sett.
  **Samma story (WINE-52) gav taggchipsen (span/kryssruta-paret för en
  redan tillagd tagg) samma stil som filterchipsen ovan** - den faktiska
  skillnaden var INTE `.chips`/`.chip`-grundstilen (som redan delades,
  se ADR 0019) utan att chippen renderade webbläsarens vanliga, synliga
  kryssruta i stället för "tagg ×" som ren text. Chippen är numera en
  `<label>` (inte en `<span>`) med kryssrutan visuellt dold via SAMMA
  clip-teknik som `.filval`-inputen (tema.css) använder för sin dolda
  `<input type="file">` - kryssrutan är fortfarande den faktiska "ta
  bort"-kontrollen (kvar i tabbordningen, postas normalt), bara inte
  synlig som en kryssruta; hela pillen är klickbar eftersom `<label>`
  toggle:ar sin ihopkopplade kryssruta när den klickas var som helst.
  Vinformulärets "Lägg till"-knapp för en ny tagg heter medvetet
  **"Ny tagg", INTE någon text som innehåller "Lägg till"** - en
  Playwright-strict-mode-krock mot huvudformulärets egen submit-knapp
  (`ImportExportFlowIT`, som redan hade ett textbaserat
  `button:has-text("Lägg till")`-locator-beroende) avslöjade att
  Playwrights `has-text` är en delsträngsmatchning, inte en exakt
  matchning - en första variant ("Lägg till tagg") löste INTE
  kollisionen av det skälet.

- **`Locator.isVisible()` är LIKA fel verktyg för ett element som klipps
  bort av en FÖRÄLDERS `overflow: hidden`** - en annan variant av samma
  grundproblem som föregående punkt, hittad av en riktig användare EFTER
  att WINE-52 redan var mergad (mvn verify och alla Playwright-test hade
  varit gröna). Ett `position: absolute`-barn som visuellt klipps bort av
  en förälders `overflow: hidden` (t.ex. `.kort`, som använder det för
  att klippa runda hörn) behåller sin egen, fullt normala,
  icke-noll `getBoundingClientRect()` - `isVisible()` ser alltså
  fortfarande "synlig" ut trots att ingen pixel av elementet faktiskt
  målas för en riktig användare. Upptäck den klassen av fel genom att
  fråga webbläsaren vad som FAKTISKT ritas på elementets egen
  mittpunkt: `document.elementFromPoint(cx, cy)` ska vara elementet
  själv (eller en anfader/ättling till det) - inte bara att elementets
  bounding box har en area. Se `VinFormularIT.geometriskSynlig` för en
  återanvändbar implementation. Den robusta FIXEN för själva klippningen
  (inte bara testet som upptäcker den) är att flytta det klippta
  elementet ur den klippande förälderns DOM-delträd (t.ex. till
  `<body>` via JS) och positionera det `position: fixed`, beräknat från
  källelementets `getBoundingClientRect()` - `position: fixed` klipps
  inte av NÅGON förälders `overflow`, till skillnad från `absolute`.
- **Ett flytande element (dropdown/popover) behöver en maxhöjd som
  följer det LEDIGA utrymmet, inte bara en fast `max-height` i CSS - och
  ett UI-test i en rymlig viewport kan aldrig avslöja att den saknas.**
  Taggförslagens lista hade `max-height: 12rem` + `overflow-y: auto` och
  såg därför korrekt ut i alla tester (som alla körde i rymliga
  viewports): först när varken ytan ovanför eller nedanför rymde hela
  listan renderades den i full höjd och spillde ut under skärmkanten,
  med de överskjutande posterna helt oåtkomliga (listans overflow
  scrollar inuti dess EGEN box, inte inom resten av skärmen). Testa den
  här klassen av fel i en medvetet LÅG viewport, och scrolla dessutom
  fram fältet till vyns MITT först: Playwrights egen
  scroll-into-view lägger annars elementet vid vyns kant, där ena sidan
  råkar ha gott om plats och buggen inte syns (verifierat: testet var
  grönt mot den trasiga koden tills centreringen lades till). Två
  följdfällor värda att komma ihåg när samma mönster byggs igen: en
  ompositionering som nollställer `maxHeight` för att mäta om måste
  spara och återställa elementets `scrollTop` (webbläsaren klämmer ihop
  det när boxen tillfälligt växer), och en `scroll`-lyssnare i
  capture-läge på `window` fångar även elementets EGNA inre scroll -
  filtrera bort den, annars positioneras listan om mitt under att
  användaren scrollar i den.
- **`Locator.fill(...)` kan dölja ett fel som bara drabbar den FÖRSTA
  gången något visas.** `fill` fokuserar fältet och skriver sedan
  värdet, vilket ger TVÅ omgångar av fältets egna `focus`- och
  `input`-hanterare - den andra omgången kör mot det tillstånd den
  första hann sätta upp. Ett fel som bara finns vid den allra första
  visningen (taggförslagens bredd-före-höjd-mätning) självläkte därför
  innan assertionen ens hann köra, och testet var grönt mot den trasiga
  koden. Uppmätt med en tillfällig probe som loggade varje
  positionering: `bredd=296 styleWidth=` följt av `bredd=211
  styleWidth=210.5px`. Öppna i stället med EN enda tangenttryckning
  (`press("q")` på ett tecken som bara den avsedda posten innehåller) -
  det är dessutom vad en riktig användare gör. Generellt: när ett fel
  bara uppstår i ett elements första livscykel, kontrollera hur många
  gånger hanterarna faktiskt kördes innan du litar på ett grönt test.

### WINE-53 - markdown i chatten (ur CLAUDE.md)

- **Assistentens svar tolkas som markdown och renderas som riktig HTML
  (WINE-53)** - `WineChatAssistant.reply(...)` returnerar fri text som i
  praktiken kommer kodad som markdown-syntax (rubriker, listor, fetstil,
  kod) från Anthropics API; utan tolkning visades den rå syntaxen rakt av.
  Ny `ChatMarkdownRenderer` (paketprivat, `web`-paketet,
  [commonmark-java](https://github.com/commonmark/commonmark-java)) gör
  själva omvandlingen; `ChatController.show(...)` bygger en egen,
  paketprivat `ChatMessageView(role, content, html)` per meddelande
  (samma "beräkna rendering-klara värden i controllern, inte i
  mallen"-princip som `WineController`s fältetiketter) - `html` är bara
  satt (icke-`null`) för ASSISTANT-meddelanden. **Användarens EGNA
  meddelanden renderas medvetet INTE som markdown** - `chatt.html` visar
  dem oförändrat som ren, escapad text (`th:text`) - bara assistentens
  svar går via `th:utext` mot den förtolkade HTML:en.
  **Säkerhetsaspekt, inte bara "installera ett markdown-bibliotek":**
  assistentens svar är i grunden opålitlig indata (en extern tjänsts
  textsvar, i teorin även påverkbar av en användares egna
  chattmeddelanden via prompt-injektion) - CommonMark-specifikationen
  tillåter annars rå HTML i källtexten (t.ex. en bokstavlig
  `<script>`-tagg) att passera rakt igenom till utdatan oförändrad.
  `ChatMarkdownRenderer` sätter både `escapeHtml(true)` (rå HTML i
  källan blir escapad text i stället för körbar HTML - påverkar inte
  den riktiga HTML:en renderaren själv genererar för rubriker/listor/
  fetstil) och `sanitizeUrls(true)` (spärrar farliga länkscheman, t.ex.
  `javascript:`, i markdown-länkar/-bilder) - verifierat både i ett
  fristående enhetstest (`ChatMarkdownRendererTest`) och i
  `ChatControllerTest`. **En egen `UrlSanitizer` ersätter dessutom
  CommonMarks `DefaultUrlSanitizer` rakt av** (samma story, tillagt
  efter en oberoende granskning som pekade ut kvarvarande `data:`-
  länkar EFTER att den ursprungliga XSS-hårdningen redan var
  verifierad) - `DefaultUrlSanitizer` tillåter annars även
  `data:`-scheman (rimligt för ett allmänt markdown-bibliotek, t.ex.
  inbäddade base64-bilder), vilket här bara är en kvarvarande, svag
  nätfiskevektor (`data:text/html,<falsk inloggningssida>`, öppnad i
  webbläsarens egen unika opaka origin - ingen session-/XSS-risk i sig,
  eftersom den inte kan komma åt appens riktiga cookies/session) utan
  någon motsvarande legitim användning i just den här chatten
  (assistenten är rent textbaserad, renderar aldrig bilder) att väga
  mot. `data:` spärras därför helt, för både länkar och bilder. Bara
  kärnspecifikationen används (ingen GFM-tabellextension) - tillräckligt
  för det assistenten faktiskt skriver, och håller det nya beroendet
  minimalt i linje med projektets övriga, medvetet få beroenden.
  `chatt.html` fick egna, scopeade CSS-regler för det renderade
  innehållet (`.meddelande-innehall h1-h3/p/ul/ol/li/blockquote/pre/
  code`) - `white-space: pre-wrap` (som tidigare låg på hela `.meddelande`
  och bevarade användarens egna radbrytningar) flyttades till en egen
  `.meddelande-text`-klass som bara ligger på användarens meddelande-
  `<span>`, eftersom assistentsvarets riktiga HTML-block redan hanterar
  sina egna radbrytningar.
  **Ytterligare ett granskningsfynd (samma story, PR #38): en "soft
  break" (en enskild `\n` UTAN blankrad - ett mycket troligt
  LLM-svarsmönster, t.ex. flera vinförslag på var sin rad utan
  markdown-punktlista) renderades av CommonMark som en bokstavlig `\n`
  rakt i HTML-källkoden, inte som `<br>`.** Utan `.meddelande-innehall`s
  `white-space: pre-wrap` (borttagen enligt föregående stycke) kollapsade
  webbläsarens standardläge (`white-space: normal`) då flera på varandra
  följande textrader till EN sammanhängande mening - en funktionell
  regression jämfört med läget innan WINE-53, inte bara en kvarstående
  brist. Fixat med `.softbreak("<br />\n")` i `ChatMarkdownRenderer`s
  `HtmlRenderer`-builder. **Testfälla värd att komma ihåg om samma
  mönster (radbrytning måste synas visuellt, inte bara i markupen)
  byggs igen:** `Element.getClientRects()` ger bara EN rektangel för ett
  block-element som `<p>` (dess egen border box, oavsett hur många
  visuella rader innehållet faktiskt bryts över) - fel verktyg för att
  verifiera att en `<br>` faktiskt syns som en radbrytning. En `Range`
  som spänner över elementets INNEHÅLL
  (`document.createRange(); range.selectNodeContents(el)`) ger däremot
  en rektangel per visuell radbox, samma teknik webbläsare själva
  använder för textmarkeringar - `ChattFormIT.
  skaVisaFleraTextraderPåSkildaYPositionerEfterMjukRadbrytningUtanBlankrad`
  visar mönstret. Ge även akt på att flera boxfragment (text OCH den
  efterföljande `<br>`) kan dela exakt samma Y-position inom en och
  samma rad - `distinct()` på den avlästa listan innan den jämförs,
  annars ger jämförelsen falska antal.

### WINE-55 (med uppföljning i WINE-56) - minnet för filtrering (ur CLAUDE.md)

**Vinlistans ÖVRIGA filtrering (sökterm, sortering, vintyp, ursprung,
taggar - INTE `minQuantity`, se ovan) minns sig kvar för HELA
webbläsarsessionen sedan WINE-55/[ADR 0023](docs/adr/0023-session-scoped-filter-memory.md),
i `HttpSession` - inte i databasen.** `WineController.resolveFilter(...)`
avgör hur en `GET /`-request ska tolkas: en request som bär `sort`
och/eller `direction` (vilket verktygsradens formulär och chipsens
borttagningslänkar ALLTID gör, se ADR 0008, oavsett vilket enskilt fält
som egentligen ändrades) betraktas som en FULLSTÄNDIG, avsiktlig
beskrivning av hela filtreringen och ERSÄTTER hela det ihågkomna
tillståndet på en gång - annars hade det varit omöjligt att avmarkera
den sista kryssrutan i en facett (en tom uppsättning kryssrutor går
inte att skilja från "facetten nämns inte alls" i en vanlig HTML-
formulärinskickning). En request UTAN `sort`/`direction` (en bar `/`,
t.ex. efter `redirect:/` från addWine/saveEdit/deleteWine, eller en
klickad "Avbryt"-länk) slår i stället ihop varje enskilt fält FÖR SIG:
ett explicit satt fält åsidosätter bara sitt eget ihågkomna värde
(exakt samma princip som `minQuantity` redan följer), ett frånvarande
fält faller tillbaka på sessionens minne. `/?reset=true` (satt av
"Rensa filter"/"Rensa sökning och filter"-länkarna i vinkallare.html,
i stället för en bar `/` de tidigare pekade på) tömmer minnet helt -
utan den signalen hade länkarna bara återställt exakt det filter de
skulle ta bort, eftersom en bar `/` annars läser minnet i stället för
att tömma det. En ny session (ny inloggning) startar alltid om från
kodens vanliga standardvärden, precis som innan WINE-55.
**Granskningsfynd från WINE-55, åtgärdat i WINE-56:** `reset=true`
tömde tidigare minnet och returnerade rakt av standardvärdena, UTAN att
tillämpa några explicita queryparametrar som skickades med på SAMMA
request - vilket gjorde det omöjligt att kombinera en nollställning med
en egen, explicit parameter i ett och samma anrop. `resolveFilter`
behandlar numera `reset=true` som "utgå från standardvärdena i stället
för sessionens minne" och applicerar därefter övriga explicita
parametrar på exakt samma sätt som den vanliga fält-för-fält-grenen -
de två befintliga "Rensa"-länkarna (som aldrig bär några andra
parametrar) beter sig oförändrat. Se
[ADR 0024](docs/adr/0024-chat-wine-mention-links.md) för den
konkreta anropsplatsen som krävde det (AI-chattens "visa dessa viner"-
länk, se nedan).

### WINE-56 - vinnamnslänkar i chatten (ur CLAUDE.md)

- **Assistentsvaret länkar till nämnda viner i vinlistan (WINE-56, se
  [ADR 0024](docs/adr/0024-chat-wine-mention-links.md)).** Ny
  `ChatWineMentionLinker` (paketprivat, `web`-paketet) körs MELLAN
  markdown-parsning och HTML-rendering (`ChatMarkdownRenderer` fick
  `parse`/`render` uppdelade som två steg för det, delar samma
  `Parser`/`HtmlRenderer`-instanser som `toSafeHtml` för att inte drifta
  isär säkerhetsinställningarna) - matchar den inloggade ägarens
  FAKTISKA vinnamn (`WineService.listWines(owner)`, hämtade av
  `ChatController.show`) mot det redan tolkade syntaxträdet, EXAKT
  (skiftlägesokänsligt, ordgränsmedvetet, längsta match vinner vid
  överlapp). Går via en `AbstractVisitor` som medvetet INTE descenderar
  in i en redan existerande länk - text som redan är en del av en länk
  eller ett kodstycke i svaret länkas alltså aldrig om (ett kodstycke
  har ingen egen textnod att träffa över huvud taget). Varje matchning
  slås in i en riktig länknod; nämns minst ett vin läggs en avslutande
  stycke-nod till sist i syntaxträdet med en samlingslänk
  (`/?reset=true&name=<vinnamn>...`, en per DISTINKT nämnt vin,
  alfabetiskt) till den nya `names`-facetten (se ovan). Kräver att
  `reset=true` faktiskt tillämpar medskickade `name`-parametrar på
  samma request - se granskningsfyndet i "Vinlistans filtrering minns
  sig kvar" ovan.
  **Två buggar hittade av en riktig användare EFTER att WINE-56 redan
  var mergad, båda åtgärdade utan eskalering (samma mönster mergad
  funktionalitet, ny buggfixrunda):**
  1. **Den enskilda mention-länken byggde ursprungligen en
     fritextsökning (`/?reset=true&search=<vinnamn>`), inte samma
     `names`-facett som samlingslänken.** Gav en missvisande,
     "+"-mellan-orden-uppdelad filterchip (`WineController.
     searchTermLabel`, en etikett avsedd för det allmänna sökfältets
     OCH-semantik) för flerordiga vinnamn, i stället för samma rena chip
     som samlingslänken redan visade för exakt samma vin. Fixat genom
     att byta `ChatWineMentionLinker.searchLinkFor` till att bygga
     `/?reset=true&name=<vinnamn>` - vinnamnet är redan känt EXAKT, så
     det finns ingen anledning att gå via den bredare sökningen.
  2. **Matchningen missade en fullständig, längre frasmatchning när
     assistentens svarstext skrev en apostrof i en ANNAN Unicode-variant
     än den som faktiskt låg lagrad i `Wine.name`** (typografisk `’`
     U+2019 kontra rak `'` U+0027 - ett vanligt LLM-textgenererings-
     beteende) - den exakta `regionMatches`-jämförelsen misslyckades då
     redan vid startpositionen för den fullständiga frasen, och en
     kortare, oavsiktlig delfras länkades i stället. Fixat med en egen
     `normalizeApostrophes` (en snäv, uppräknad grupp apostrofvarianter,
     INTE ett brett Unicode-normaliseringsschema) som BARA används för
     själva jämförelsen (en normaliserad kopia av både text- och
     kandidatsträngarna, tecken-för-tecken så positionerna förblir
     oförändrade) - den TEXT som faktiskt visas i länken hämtas alltid
     ur den ONORMALISERADE originaltexten, så assistentens ordagranna
     formulering syns oförändrad.
  3. **Kodgranskningsfynd på fix 2, innan den ens hunnit mergas:** javadoc-
     kommentaren som motiverade att ordgränskontrollen kunde köras mot den
     ONORMALISERADE texten påstod att "apostrofvarianter är aldrig
     bokstäver/siffror" - fel för `ʼ` (U+02BC, "modifier letter
     apostrophe"), vars Unicode-kategori är "Letter, modifier" och som
     alltså RÄKNAS som en bokstav av `Character.isLetterOrDigit(...)`,
     till skillnad från de andra fem apostrofvarianterna. Ett vinnamn som
     börjar med apostrof (t.ex. `"'a Rina Etna Rosso"`, ett riktigt vinnamn
     i samlingen) nämnt med just den varianten, direkt intill ett
     föregående ord utan mellanslag, klassades då felaktigt som "mitt i ett
     ord" och länkades aldrig, helt tyst. Fixat genom att låta
     gränskontrollen behandla en apostrofvariant som ett icke-ordtecken
     oavsett dess egen Unicode-kategori, konsekvent med hur
     `normalizeApostrophes` redan behandlar de sex varianterna som
     likvärdiga överallt annars.
  4. **Ett tredje buggfynd, återigen av en riktig användare efter merge:**
     ett kortare vinnamn som är ett exakt ORD-FÖR-ORD-PREFIX av ett längre
     (samma inledande ord, t.ex. `"Etna Bianco"` som inleder
     `"Etna Bianco Superiore"` - båda riktiga vinnamn i samlingen) kunde
     länkas felaktigt, avkortat, när assistentens text klistrade något
     direkt på slutet av det längre namnet utan mellanslag (en svensk
     böjningsändelse eller en hopklistrad årgång är typiska LLM-
     svarsmönster). `findMatches` provade tidigare kandidaterna längst
     först VID VARJE STARTPOSITION och föll, om den längsta kandidatens
     EGEN slutgräns misslyckades, tillbaka på nästa (kortare) kandidat i
     listan - men just när den kortare kandidaten råkar sluta exakt på det
     redan existerande mellanslaget mellan de två orden i det längre
     namnet fick DEN kandidaten en giltig gräns där, trots att hela
     sekvensen egentligen är samma sammanhängande omnämnande av det längre
     vinet. Fixat genom att ta bort just den reservlösningen:
     `findMatches` avgör nu, vid varje startposition, matchningen enbart
     utifrån den LÄNGSTA kandidat vars innehåll stämmer - om just den
     kandidatens egen gräns misslyckas skapas ingen länk alls för
     omnämnandet (samma "hellre ingen länk än en felaktig"-princip som
     redan gällde för fix 1/2 ovan), och skanningen hoppar förbi HELA den
     kandidatens längd innan den fortsätter - både korrekt och effektivare
     än den tidigare tecken-för-tecken-vidareskanningen genom en redan
     avvisad kandidats span.
  5. **Ett fjärde buggfynd i produktion, i praktiken olösligt att återskapa
     lokalt eller med syntetiska testdata förrän en riktig export av
     användarens faktiska data faktiskt inspekterades (`Vinlista-
     gällande.xlsx`s `xl/sharedStrings.xml`, `xml:space="preserve"`
     avslöjade ett avslutande mellanslag i det lagrade vinnamnet
     `"Contrada Volpare Etna Bianco Superiore "`).** Ett sådant
     skräp-mellanslag gjorde att den fullständiga, korrekta frasens EGEN
     slutgräns misslyckades så fort assistentens svarstext (helt naturligt)
     inte hade ett mellanslag före ett efterföljande skiljetecken -
     `findMatches` hittade då i stället en helt annan, kortare, men fullt
     giltig delsträng av frasen (`"Etna Bianco"`, ett eget, separat vinnamn
     i samlingen) och länkade fel vin. Notera att detta INTE är samma bugg
     som fix 4 ovan (den bygger på att en KORTARE kandidat råkar sluta på
     ett mellanslag som finns I den längre frasen - här är det den LÄNGRE
     kandidatens egen lagrade sträng som har ett extra tecken texten aldrig
     innehåller). Löst genom trimning på TRE ställen samtidigt, inte bara
     vid matchningen: `ChatWineMentionLinker.linkMentions` trimmar nu
     kandidatlistan (`wineNames`) innan den bygger `Candidate`-objekten -
     `Candidate.name()` (och därmed även länkens `name=`-värde) är alltså
     redan trimmat. `WineController.applyFormFields` trimmar `name` innan
     det sparas, så att nya skräp-mellanslag inte kan uppstå vid vanlig
     inmatning (Excel-importens `WineRowParser.text(...)` trimmade redan
     sedan tidigare). `WineService.search(...)`s namnfacett trimmar det
     LAGRADE `wine.name()`-värdet vid jämförelsen (och
     `SearchCriteria.Builder.names(...)` trimmar symmetriskt de inkommande
     värdena) - eftersom redan existerande, sparad data kan ha
     skräp-mellanslag oavsett hur väl framtida inmatning trimmas.
     Regressionstestet i `ChatWineMentionLinkerTest` återskapar det exakta
     produktionsscenariot (kandidatlistan innehåller det avslutande
     mellanslaget, texten gör det inte).

### WINE-63 - fail-closed i inställningarna (ur CLAUDE.md)

Settings-POST-vägarna använder numera `CurrentUser.find` (fail-closed, WINE-63; `FailClosedRoutesTest`), och `WineController.interpretLabel` slår upp användaren FÖRE det betalda LLM-anropet. Regel: ingen extern tjänst eller skrivning före första `CurrentUser`-uppslaget.

### WINE-64 - null-ägare (ur CLAUDE.md)

transaktion: `ConversationRepository.deleteAllByOwner` (meddelanden före
konversationer) -> `WineRepository.deleteAllByOwner` (via entiteterna, så
Hibernate tar `wine_tags`) -> `UserRepository.deleteById`. `deleteAllByOwner`
tar INTE null (kastar) - ett null hade raderat allas data. Sedan WINE-64
gäller det ALLA owner-metoder i `WineRepository`/`ConversationRepository`
(både in-memory- och JPA-adaptrarna): den gamla WINE-13-konventionen "null =
oscopeat = alla användares data" är borttagen, ett null-owner kastar
`NullPointerException`. Tester måste ha en riktig ägare (`StepSupport.OWNER`
i in-memory-scenarier) och städar per ägare - det finns medvetet ingen
oscopead väg på produktionsporten.

**`CurrentUser` är FAIL-CLOSED:** `owner`/`find` kastar
`AuthenticationCredentialsNotFoundException` (-> 302 till /login) om
användaren inte finns i databasen, i stället för det gamla `.orElse(null)`.
Före WINE-64 betydde ett null-ägarargument "oscopeat" (ALLA användares
viner) i service-/repositorylagret, så en tyst null från `CurrentUser` var
ett dataläckage; nu kastar repositoryna i stället (djupförsvar), men nya
anropsplatser får aldrig själva falla tillbaka på null.

### WINE-84 - historiken ut ur CLAUDE.md, README rättad (2026-12-30)

CLAUDE.md hade vuxit till drygt 100 kB, till stor del berättelser om enskilda buggar, och
importerade dessutom hela devloggen med `@`, trots att båda filerna sa att den inte laddades
automatiskt. Importen togs bort, berättelserna flyttades hit (se avsnittet ovan) och regeln
"historik hamnar i devloggen, aldrig i CLAUDE.md" skrevs in där och i utvecklar-agentens
instruktion. Några inaktuella uppgifter rättades på vägen (antalet fält i `Wine`, importens
dubblettstrategi, ett borttaget htmx-anrop). README:s datamodell kontrollerades mot kolumnerna i
en tom Postgres 16 efter en appstart. En äldre databas kan ha andra typer än en ny, eftersom
`ddl-auto: update` inte ändrar befintliga kolumner.

Devloggen bröts ursprungligen ut ur CLAUDE.md 2026-08-06. Två småsaker ströks ur chattavsnittet
utan att flyttas ovan: att EAGER-laddningen av ägare och konversation gjordes redan från början
eftersom fällan var känd, och att hamburgarmenyn ersatte en direkt kugghjulslänk till
Inställningar.
