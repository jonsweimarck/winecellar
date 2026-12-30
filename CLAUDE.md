# Kontext för Claude Code

Se @README.md för arkitektur, datamodell och arbetsprocess. Den här
filen beskriver **nuläget** per delsystem (uppdateras på plats när
något ändras), konventioner och en samlad lista över kända fällor som
är värda att komma ihåg om man rör samma kod igen. Den innehåller ingen
historik - förloppet per story finns i `docs/devlog.md`, som inte
laddas automatiskt. Läs den vid behov.

## Dokumentation

Repot har fyra dokumentationslager med olika syften - blanda inte ihop
dem:

- **`README.md`** - nuläget för en människa som vill förstå/köra
  projektet. Ingen historik.
- **`CLAUDE.md`** (den här filen) - konventioner, nuläge per delsystem,
  kända fällor. Laddas automatiskt i varje session.
- **`docs/adr/`** - bindande arkitektur-/designbeslut, en fil per
  beslut. Mall och skrivregler (bl.a. att undvika citerade metod-/
  klassnamn, felmeddelanden och kodsnuttar i löptexten) finns i
  `docs/adr/README.md` - läs den innan du skriver en ny ADR eller
  ändrar en befintlig.
- **`docs/devlog.md`** - kronologisk story-för-story-logg: buggar,
  återvändsgränder, granskningsrundor och hur vi kom fram. Laddas INTE
  automatiskt - läs vid behov.

**Historik hamnar i devloggen, aldrig i den här filen.** Varje story
får sin post i `docs/devlog.md`. Hit hör bara det uppdaterade nuläget,
regler och - om storyn gav en generell lärdom - en kort fälla, utan
berättelsen om hur den hittades och utan story-nummer.

**Läs devloggen** (sök på område eller story-nummer, inte hela filen) när:

- du ska ändra något där nuläget ser konstigt eller onödigt krångligt ut,
  innan du förenklar eller tar bort det
- du felsöker något som kan ha hänt förut
- du ska pröva en lösning som kan ha prövats och förkastats
- en kodkommentar eller ADR hänvisar till förloppet

## Konventioner

- Hexagonal lagerindelning (`domain/`, `application/`, `infrastructure/`,
  `web/`), `record`/`sealed interface` framför ceremoni.
- Gherkin-scenario tillsammans med utvecklaren innan kod skrivs.
- Surefire/Failsafe-uppdelningen: `*Test.java` (enhetstest, Surefire) vs
  `*IT.java` (acceptans-/UI-test, Failsafe, kräver `mvn verify`).
- `@WebMvcTest` + `@MockitoBean` för webblagret, verifierar faktiskt renderad
  HTML - inte bara `Model`-attribut.
- Domänlagret är tunt - det här är i praktiken CRUD, ingen affärslogik
  att skydda (se [ADR 0001](docs/adr/0001-thin-domain-layer.md)). Bygg
  inte in skyddsmekanismer eller abstraktioner utan ett tydligt,
  konkret domänskäl.
- UI-komplexiteten ligger i responsiviteten, inte i affärslogiken - se
  [ADR 0002](docs/adr/0002-responsive-list-dual-layout.md).
  `WineListResponsiveIT` verifierar faktiskt CSS-/layoutbeteende
  (bred kontra smal vy), inte bara ett htmx-fragments textinnehåll.
- Clever Cloud-deployen: `clevercloud/maven.json` pekar ut
  `spring-boot:run`, PostgreSQL-tillägget måste länkas till den
  specifika appen (länken följer inte med automatiskt om appen skapas
  om), och HikariCP-poolstorleken behöver hållas rimlig mot Clever
  Clouds instansstorlek. Miljövariabler som måste sättas i Clever
  Clouds konsol för att respektive funktion ska vara säker/fungera i
  produktion:
  - `WINECELLAR_ANTHROPIC_API_KEY` (etikettskanning och chatt, se
    "Säkerhet - nuläge").
  - `WINECELLAR_REMEMBER_ME_KEY` (signerar "håll mig inloggad"-cookien,
    se `SecurityConfig`) - saknas den är remember-me bara avstängt, inte
    osäkert, men funktionen fungerar då inte i produktion.
    `RememberMeKeyGuard` (`web`) loggar en varning vid uppstart om
    Clever Cloud-drift känns igen (`POSTGRESQL_ADDON_HOST`) men nyckeln
    saknas/är blank.
  - `SPRING_PROFILES_ACTIVE=prod` (aktiverar `application-prod.yml`, som
    tvingar sessionscookien säker - se Kända fällor nedan om varför det
    inte kan vara på som standard) - saknas den är sessionscookien
    osäker i produktion. `ProdProfileGuard` (`web`) loggar en varning
    vid uppstart i det läget.
  - `WINECELLAR_BASE_URL` (appens publika HTTPS-adress, byggs in i
    länkarna i verifierings-/återställningsmail - saknas den pekar mailen
    på localhost) och SMTP-variablerna `WINECELLAR_MAIL_HOST`/`_PORT`/
    `_USERNAME`/`_PASSWORD`/`_FROM` (se "E-postverifiering och glömt
    lösenord - nuläge"). Saknas `WINECELLAR_MAIL_HOST` startar appen ändå
    men inga mail skickas, så inga nya konton kan aktiveras.
    `MailConfigGuard` (`web`) loggar en varning vid uppstart om Clever
    Cloud-drift känns igen men någon av dem saknas, eller om
    `WINECELLAR_MAIL_STARTTLS=false`.

  Vakterna är billiga säkerhetsnät, inte fixar - de sätter aldrig något
  automatiskt. Valfria, med defaultvärden: STARTTLS och de fyra
  mailtaken `WINECELLAR_MAIL_MAX_PER_*`/`WINECELLAR_MAIL_RESET_MAX_PER_*`,
  se README och "E-postverifiering och glömt lösenord - nuläge".

## Namngivning

- Tabell- och kolumnnamn på engelska, plural för tabellnamn (`wines`).
- **Undantag:** svenska egennamn som syftar på svenska institutioner
  behåller sitt svenska namn rakt av - `munskankarna_review`,
  `munskankarna_rating`, `systembolaget_product_number`,
  `systembolaget_description`. Översätt inte dessa till påhittade engelska
  motsvarigheter ("association_review" etc.) - det är fel typ av
  konsekvens; ett egennamn ska vara igenkännbart, inte översatt.
- **Språket i koden är engelska, rakt igenom - inte bara i domänlagret.**
  Gäller `domain/`, `application/`,
  `infrastructure/`, `web/` och testkoden (klassnamn, metodnamn, fält-/
  variabelnamn, enum-konstanter, Thymeleafs modellattributnycklar och
  URL-frågeparametrar som exponerar dem, t.ex. `sok→search`,
  `sortera→sort`, `riktning→direction`, `viner→wines`).
  **Tre undantag:**
  1. Kodkommentarer och Javadoc förblir på svenska (som hela den här
     filen visar).
  2. Cucumber-stegdefinitionernas `@Given`/`@När`/`@Så`/`@Och`-uttryck
     (den Gherkin-matchande textsträngen) och samtliga `.feature`-filer
     förblir på svenska - de är den del av testsviten som avsiktligt
     ska vara läsbar för icke-utvecklare. De underliggande Java-
     metodnamnen för själva stegdefinitionerna lämnas också oförändrade
     (t.ex. `attKällarenInnehållerFöljandeViner`) eftersom de är
     namngivna direkt efter Gherkin-frasen de matchar - men lokala
     variabler/fält/privata hjälpmetoder i samma stegklasser är på
     engelska, liksom själva klassnamnen.
  3. Egennamn som redan var etablerade undantag (Systembolaget,
     Munskänkarna, se ovan) förblir oöversatta.
  CSS-klassnamn, HTML-`id`/`class`-attribut och den svenska UI-texten
  användaren faktiskt ser (etiketter, knapptexter, `<title>` osv.) är
  INTE en del av den här regeln - det är produktens språk mot en
  svensk användare, inte kodens ubiquitous language.
  **OBS:** äldre kod/kommentarer som fortfarande använder svenska namn
  (`Sökkriterier`, `VinradParser`, `.harBild()` osv.) kan förekomma i
  historiska diskussioner - lita på `git log`/den faktiska koden för
  aktuella namn, inte på gamla loggposter i `docs/devlog.md`.

## Domänmodell - nuläge

- **`WineType`** (enum: RED, WHITE, ROSE, ORANGE, SPARKLING, FORTIFIED) och
  **`Rating`** (`domain/Rating.java`, enum med exakt de 29 värdena från
  källfilens `Listor`-flik) är medvetet begränsade till fasta, slutna
  mängder - både som Java-enum och som Hibernate-genererad
  `CHECK`-constraint (`@Enumerated(EnumType.STRING)`). Ingen
  uppslagstabell - 29 fasta strängar är overengineering att normalisera
  bort. `Rating` har korta konstantnamn (`R16`, `R14_5`) som är det
  Postgres faktiskt lagrar, med den fulla svenska etiketten som ett
  separat `label`-fält. `Rating.fromLabel(text)` normaliserar
  mellanslag innan matchning (källfilen har inkonsekvent dubbla
  mellanslag i några rader). **Gäller enligt [ADR 0022](docs/adr/0022-own-rating-freetext.md)
  bara `munskankarnaRating`** (Munskänkarnas egen bedömning av vinet) -
  `Wine.ownRating` (det egna, personliga betyget) är i stället ren
  fritext (`String`, ingen `CHECK`-constraint), se nästa punkt.
- **`Wine.ownRating` är fri text ([ADR 0022](docs/adr/0022-own-rating-freetext.md)),
  `munskankarnaRating` är en sluten `Rating`-skala.** En användare kan i
  Inställningar ("Välj eget betyg från munskänkarnas betygsskala",
  `User.ownRatingFromScale`, default avmarkerad/fritext för både nya och
  redan existerande konton) välja att fylla i "Eget betyg" via en
  dropdown med munskänkarnas 29 etiketter i stället för att skriva fritt
  - men **oavsett vilket sparas alltid bara den valda/skrivna
  textsträngen rakt av**, aldrig `Rating`-enumets korta konstantnamn.
  Inställningen styr bara vilket FORMULÄRELEMENT `vin-formular.html`
  renderar (`WineController.currentOwnRatingFromScale`/
  `CurrentUser.ownRatingFromScale`) - den påverkar aldrig hur ett
  inskickat värde tolkas eller sparas. Excel-import/export (kolumn O)
  läser/skriver `own_rating` som ren text, utan validering mot de 29
  kända etiketterna (till skillnad från "Munskänkarnas betyg",
  fortfarande validerat via `Rating.fromLabel`). En engångsmigrering
  (`db/migrations/2026-09-16-own-rating-to-freetext.sql`, speglad i
  `schema.sql`) konverterar redan lagrade korta konstantnamn (`"R16"`)
  till sina fulla etiketter och släpper CHECK-constrainten INNAN
  kolumnen breddas. `own_rating` ingår inte i `search_vector`-uttrycket.
- **`WineService` har en enda `save`-metod**, inte separata
  `addWine`/`updateWine` - ingen skillnad i validering/sidoeffekter
  mellan att skapa och uppdatera.
- **`name` och `quantity` är de enda obligatoriska fälten** (se
  [ADR 0005](docs/adr/0005-only-name-required.md) och
  [ADR 0016](docs/adr/0016-quantity-also-mandatory.md)). `Wine.quantity` är primitiv `int` (standardvärde 1 i
  webbformuläret, faller tillbaka till 1 server-side om det ändå
  skickas tomt); `vintage` och övriga fält är fortsatt nullable.
  Kontrollermetoderna tar emot fält som rå `String` och tolkar dem
  själva (blankt → `null`) istället för att låta Spring binda direkt
  till `Rating`/`LocalDate`/`BigDecimal`.
- **Filtrering/sökning/sortering orkestreras i `WineService`, inte i
  `WineController`** - se [ADR 0006](docs/adr/0006-search-orchestration-in-application-layer.md).
  Gherkin-scenarierna testar applikationslagret direkt, så
  orkestreringen måste ligga där för att kunna testas utan MockMvc/HTTP.
  `SearchCriteria` (Builder-record) kombinerar facetter (vintyp, land,
  region, underregion, taggar, vinnamn - se
  [ADR 0024](docs/adr/0024-chat-wine-mention-links.md)) med OCH
  sinsemellan, ELLER inom en facett. `names`-facetten matchar EXAKT
  (skiftlägesokänsligt) mot `Wine.name()`, till skillnad från den
  vanliga fritextsökningen (`searchTerm`) - byggd för AI-chattens "visa
  dessa viner i vinlistan"-länk (se "Chatt om vinsamlingen" nedan), som
  behöver peka på en exakt uppsättning namngivna viner.
- **`SortField`-fälla att undvika vid ändring:** varje konstants
  comparator bygger `nullsLast(...)` **efter** att riktningen redan
  avgjort om ordningen ska vara `.reversed()`, inte tvärtom - annars
  hamnar `null`-värden överst vid fallande sortering istället för sist.
  `MUNSKANKARNA_RATING` sorteras via `Rating.ordinal()` (deklarerad i
  fallande betygsordning), inte etikettens bokstavsordning -
  `Comparator.comparing(Rating::ordinal).reversed()` är "stigande" för
  ett betygsfält. `OWN_RATING` är fri text och sorteras som ren,
  skiftlägesokänslig strängjämförelse, med samma riktningssemantik som
  NAME/PRODUCER/COUNTRY. Fältet ger alltså INTE en riktig
  betygsrangordning ("10 ..." hamnar före "9 ..." i stigande ordning) -
  ingen tolkning av texten byggs. Ett medvetet accepterat beteende, inte
  en bugg att fixa.
- **Chips är vanliga `<a href>`, inte htmx** - se
  [ADR 0008](docs/adr/0008-filter-chips-plain-links.md). En borttagning
  måste uppdatera hela verktygsraden (kryssrutor, sökfält), inte bara
  vinlistans htmx-fragment. Samma `.chips`/`.chip`-grundstil (`tema.css`,
  ADR 0019) används av tre saker som ser likadana ut men beter sig
  olika: filterchipsen ovan (länkar), vinformulärets valda taggar
  (`<label>` med en visuellt dold kryssruta, som ÄR "ta bort"-kontrollen
  - dold med samma `clip`-teknik som `.filval`) och vinlistans rent
  informativa tagg-chips på korten (varken länk eller kontroll).
- **`Wine.tags` är en egen junction-tabell (`wine_tags`,
  `wine_id`/`tag`), INGEN separat taggar-uppslagstabell** - samma "fri
  text, normalisera inte i onödan"-princip som `location`/`grapes`.
  `Wine.tags()` är ALDRIG `null` - `Wine.Builder.tags(...)` normaliserar
  `null` till en tom `TreeSet` och lagrar VARJE tilldelning som en ny
  `TreeSet`, så iterationsordningen är alfabetisk och deterministisk
  överallt. `WineEntity.tags` är en
  `@ElementCollection(fetch = FetchType.EAGER)` (samma skäl som `owner`:
  `open-in-view: false`, annars `LazyInitializationException`).
  `vin-persistens.feature` verifierar mappningen mot en riktig Postgres.
  `WineService.distinctTags(owner)` är källan för både filterpanelens
  kryssrutor och formulärets autocomplete - ingen cachning.
- **Tagg-autocompleten är en egen JS-dropdown i `vin-formular.html`,
  inte `<datalist>`** (fungerar inte i mobila webbläsare). `<datalist
  id="tagg-forslag">` finns kvar bara som serverrenderad datakälla -
  inputen har inget `list`-attribut. Listan (`#tagg-forslagslista`)
  flyttas till `<body>` och positioneras `position: fixed` (`.kort` har
  `overflow: hidden`) och omplaceras vid scroll/resize, öppnas åt den sida
  som rymmer listan (annars den med mest plats), och visas bara när det
  skrivna matchar en befintlig tagg. I `positioneraFörslag()`:
  bredden sätts FÖRE höjdmätningen, höjden begränsas av det lediga
  utrymmet via `--forslag-tillgangligt` (`max-height: min(12rem,
  var(...))` - 12rem finns bara i CSS), listans scrollposition bevaras
  och listans egna scroll-händelser omplacerar inget. `markera()`
  scrollar fram den markerade posten.
- **Formulärets knapp för ny tagg heter "Ny tagg"** - ingen knapptext
  får innehålla "Lägg till" utöver huvudknappen, eftersom Playwrights
  `has-text` matchar delsträngar.
- **`location`** är fritext, inte en enum - lådor/förvaringsplatser
  förväntas läggas till över tid.
- **`quantity`** är en enkel räknare som ändras direkt vid redigering.
  Inget förbrukningslogg (datum när en flaska dracks) - om det blir
  aktuellt är det en ny, separat tabell, inte en ombyggnad av `wines`.
- **`target/` delas mellan Claude-sessioner som jobbar i samma
  checkout**, oavsett vilken gren var och en står på - ett grenbyte
  rensar bara `src/`, inte kompilerade klasser/resurser. En annan
  sessions `mvn`-körning på sin egen gren kan lämna kvar en stale
  `.feature`-fil (eller annan resurs) i `target/test-classes/` som
  Cucumber sedan plockar upp som om den hörde till DIN gren - ett
  `UndefinedStepException` för ett scenario som inte ens finns i `src/`
  är ett tecken på just det här, inte ett kodfel. `mvn clean verify`
  löser det.
- **Alla IT-klasser delar EN Postgres-container** (`support/
  SharedPostgres`, statiskt startad - inte `@Testcontainers`/`@Container`,
  som ger en container per klass). Den större vinsten är att identiska
  egenskapsvärden låter Spring återanvända testkontexten mellan klasser.
  Konsekvens: databasen delas, så varje test måste sätta upp sina egna
  data i `@BeforeEach` - lita inte på att något överlever mellan
  testmetoder. Ett null-ägarargument kastar - städa per ägare/testkonto,
  aldrig "alla viner".
- **Playwrights `isVisible()` är fel verktyg för `clip`-dolda element** -
  en 1x1-pixel-input räknas som synlig. Mät den renderade ytan i stället.
  `evaluate` returnerar dessutom `Integer` för hela tal och `Double`
  annars; casta via `Number`.
- **`Locator.isVisible()` är LIKA fel verktyg för ett element som klipps
  bort av en FÖRÄLDERS `overflow: hidden`** (t.ex. `.kort`) - elementet
  behåller en icke-noll `getBoundingClientRect()`. Fråga i stället vad
  som faktiskt ritas på mittpunkten: `document.elementFromPoint(cx, cy)`
  ska vara elementet själv (eller en anfader/ättling), se
  `VinFormularIT.geometriskSynlig`. Fixen för själva klippningen är att
  flytta elementet ur den klippande förälderns DOM-delträd (t.ex. till
  `<body>`) och positionera det `position: fixed` utifrån källelementets
  `getBoundingClientRect()`.
- **Ett flytande element (dropdown/popover) behöver en maxhöjd efter det
  LEDIGA utrymmet, inte bara en fast `max-height`** - testa i en
  medvetet LÅG viewport och scrolla fältet till vyns MITT först
  (Playwrights egen scroll-into-view lägger det vid kanten, där ena
  sidan har gott om plats). En ompositionering som nollställer
  `maxHeight` för att mäta om måste spara och återställa `scrollTop`,
  och en `scroll`-lyssnare i capture-läge på `window` måste filtrera
  bort elementets egen inre scroll.
- **`Locator.fill(...)` kan dölja ett fel som bara drabbar den FÖRSTA
  gången något visas** - `focus`/`input` körs två gånger. Öppna i
  stället med EN tangenttryckning (`press(...)`), och kontrollera hur
  många gånger hanterarna faktiskt kördes innan du litar på ett grönt
  test.
- **En förbättrad felhantering på ett ställe kan tysta ett annat tests
  förmåga att bevisa det den påstår** - kör en negativ kontroll (bara en
  fix i taget bortplockad) på regressionstest.
- **UI-testfälla att komma ihåg:** `WineListResponsiveIT`/
  `ImportExportFlowIT` klickar länkar där de faktiskt sitter i UI:t.
  Flyttas en länk till en annan sida går testet i timeout, inte ett
  tydligt "hittade inte elementet" - och
  Surefire-sviten ensam avslöjar det INTE. Kör `mvn verify`, inte bara
  `mvn test`, efter varje ändring av navigationen.
- **Bilder lagras direkt i `wines`-tabellen** (`image` bytea +
  `image_mime_type`) - se [ADR 0004](docs/adr/0004-images-in-bytea.md).
  `image_mime_type` sätts från `MultipartFile.getContentType()` vid
  uppladdning och används oförändrat som `Content-Type` vid visning.
  Vinlistan bäddar aldrig in bilddata i HTML-fragmentet - `<img>` pekar
  mot `GET /wines/{id}/bild`.
- **`Wine` har 26 fält, byggs alltid via `Wine.builder()...build()`**
  (eller `.toBuilder()...build()` för ändringar) - se
  [ADR 0003](docs/adr/0003-wine-builder-pattern.md). Samma mall/sida
  (`vin-formular.html`) för tillägg och redigering; `POST /wines` och
  `POST /wines/{id}/redigera` delar en privat
  `applyFormFields(...)`-metod i `WineController`.
- **Vinlistan visar alla icke-tekniska fält direkt** (bild, namn, typ,
  producent, land, region, underregion, druvor, årgång, flaskor, eget
  betyg, Munskänkarnas betyg, Vivino-betyg). Resten (plats, inköpsdatum,
  pris, inköpsanledning, tasting notes, Systembolagets
  produktnummer/beskrivning, Munskänkarnas bedömning, annan referens)
  visas infällt under "Detaljer" **bara på mobil/smal kortvy** - den
  breda desktopvyn (`.vinkort-bred`/`.vk-*`, >960px) visar allt direkt
  utan infällning, se
  [ADR 0002](docs/adr/0002-responsive-list-dual-layout.md).
  Delat Thymeleaf-fragment `th:fragment="detaljfalt(vin)"` i
  `vinkallare.html` återanvänds av båda vyerna - fältordning för
  mobilkortet styrs av CSS `order` på `fd-*`-klasser (scopeat under
  `.vinkort dl`), inte av fragmentets faktiska DOM-ordning; desktopvyns
  `.detaljlista-bred` har ingen sådan regel och behåller
  dokumentordningen. Om Systembolagets beskrivning saknas visas
  produktnumret inte alls, även om det är satt (medveten tradeoff).
- **Redigera-ikonen ligger inne i "Detaljer" på mobil, men direkt synlig
  på desktop** - `.detalj-atgarder` är samma delade `<div>`, och
  återanvänder `.topprad-ikonlank` (tema.css) trots namnet (en generisk
  "ikonknapp"-stil). **"Ta bort" finns inte i vinlistan** - se
  `vin-formular.html`s "Farlig zon" nedan.

## Designsystem och navigation - nuläge

Se [ADR 0019](docs/adr/0019-shared-theme-css-variables.md).

- **`static/css/tema.css` är den delade stilmallen** - färg, typografi
  och delade komponenter (`.knapp`/`.knapp-sekundar`, `.topprad`,
  formulärkontroller). Sidspecifik layout ligger kvar i respektive mall.
  **Hårdkoda aldrig ett färgvärde i en mall** - då följer den inte med i
  temaväxlingen. Använd variablerna (`--accent`, `--yta-1/2/3`, `--text`,
  `--ram`, `--fel` osv.).
- **Formulär byggs av `.sektionsrubrik` + `.kort` + `.falt`** (alla i
  tema.css), inte `<fieldset>`/`<legend>` - rubriken hamnar då utanför
  ramen, som på inställningssidan. `.faltrad` lägger två korta fält på
  samma rad över 32rem. **Fälten måste vara kortets DIREKTA barn** -
  ett mellanliggande `<form>` bryter `.kort > .falt:first-child` och ger
  en skiljelinje överst i kortet. Lägg `<form>` runt kortet i stället.
- **Filväljare byggs med `.filval`** (tema.css): inputen döljs visuellt
  och en `<label for=...>` fungerar som knapp. Webbläsarens egen
  filknapp går varken att styla eller översätta - texten ("Choose File")
  kommer från webbläsarens språk, inte sidans. Inputen döljs med
  `clip`, INTE `display: none`, så den finns kvar i tabbordningen och i
  formulärinskicket. En `<label class="falt">` kan inte innehålla
  filväljaren (label i label) - använd `<div class="falt">` där.
- **Accenten är reserverad för sidans primära handling.** "Ta bort" är
  medvetet dämpad (ram + felfärgad text), inte en fylld accentknapp -
  den upprepas en gång per vinkort.
- **Mörkt läge** väljs i Inställningar (Auto/Ljust/Mörkt), sparas i
  `localStorage` och sätts av skriptet i `fragments/tema.html`. Det
  skriptet **måste ligga i `<head>` och köras synkront** - annars
  blinkar sidan ljust innan den blir mörk vid varje sidladdning.
- **`/css/**` och `/js/**` är `permitAll` i `SecurityConfig`** -
  login/registrera är anonyma sidor och hade annars renderats helt
  ostylade.
- **Webbläsarens inbyggda valideringstexter är på webbläsarens språk,
  inte sidans** ("Please fill out this field"). `static/js/validering.js`
  ersätter dem via `setCustomValidity` och laddas av de sidor som har
  obligatoriska fält. **Fälla:** ett fält med satt custom-validity
  räknas som ogiltigt tills meddelandet nollställs - glöms det går
  formuläret aldrig att skicka, ens när det är korrekt ifyllt. Filen
  nollställer därför alltid först och sätter meddelandet efteråt.
- **Mallar och `static/`-filer serveras från den BYGGDA kopian** när
  appen körs via `spring-boot:run` (ingen devtools i projektet). En
  ändring i `src/main/resources` syns inte i en redan startad app, hur
  många gånger man än laddar om i webbläsaren - starta om servern.
- **Navigationen:** hamburgarmeny i toppraden → `/installningar` (som
  samlar import `/import`, export `/export` och Logga ut) och `/chatt`.
  Varken import/export eller chatten ligger som knappar på vinlistan.
  `fragments/topprad.html` delas av alla inloggade sidor (menyn när
  `tillbakaLank` är null, annars tillbaka-pil) - ett
  `<details>/<summary>`-par utan egen JS, samma no-JS-mönster som
  filterpanelen och mobilkortens "Detaljer". Ingen "stäng vid klick
  utanför"-logik.
- **`z-index` gör att ett `position: fixed`-element ritas OVANPÅ annat
  innehåll, inte att det undviker det.** Toasten ligger därför under
  toppraden (`top: 4.5rem`) - finjustera inte mot en specifik
  textbredd, `fragments/topprad.html` har olika titel på olika sidor.
- **Blanda aldrig `animation` (`@keyframes`) och `transition` på SAMMA
  CSS-egenskap på samma element** - det ger ett kort felläge när
  animationen tar slut. Låt `transform` (centrering) vara en konstant
  basregel och animera bara `opacity` (`.toast`).
- **Återkoppling efter spara/redigera/ta bort** (`.toast` i tema.css,
  `${feedback}` i vinkallare.html): alla tre redirectar, så meddelandet
  MÅSTE sättas via `RedirectAttributes.addFlashAttribute`.
- **Om ett tillståndsändrande htmx-anrop läggs till (inget finns i
  dag):** `event.detail.target` i en `htmx:afterSwap`-lyssnare är INTE en
  pålitlig referens till det nya innehållet vid `hx-swap="outerHTML"` -
  target-elementet ersätts självt. Sök i `document` i stället, och testa
  att toasten faktiskt försvinner, inte bara att den syns.
- **"Ta bort" sker på redigera-sidan** ("Farlig zon" i
  `vin-formular.html`, `POST /wines/{id}/radera`, POST+redirect med
  flash-feedback - sidan är ingen htmx-fragmentkontext). Bekräftelsen är
  ett native `<dialog>`, medvetet INTE `window.confirm()` (vissa
  webbläsarinställningar blockerar den). `dialog`/`::backdrop`-baststilen
  ligger i tema.css (`.knapp-farlig` är dämpad ram, inte fylld yta),
  sidspecifikt innehåll i `vin-formular.html`.
- **Vinlistan har två skilda tomma lägen**, styrda av `totalCount`
  (ofiltrerad): tom källare (inbjudan att lägga till/importera, och
  verktygsraden döljs HELT) kontra sökning utan träffar (verktygsraden
  måste vara kvar, annars går filtret inte att ta bort). Verktygsraden
  ligger utanför htmx-fragmentet, så den dyker upp/försvinner först vid
  nästa hela sidladdning - medvetet.
- **Två CSS-fällor i vinlistans mobilvy:** (1)
  `.sok-grupp` och `.falt-grupp` sitter på SAMMA element med samma
  specificitet - den sist deklarerade vinner, så ordningen i filen
  avgör; (2) `min-width: 0` måste sättas på själva flex-itemet, inte
  bara på kontrollen inuti - en `<select>` är annars så bred som sitt
  längsta alternativ och tvingar fram radbrytning.
- **"Lägg till vin" är två skilda element**, inte ett omformat: vanlig
  knapp på desktop, flytande rund knapp (FAB) nere till höger på mobil.
  Standardregeln `display: none` för FAB:en måste ligga FÖRE
  media-queryn - samma specificitet gör annars att den sist deklarerade
  regeln vinner och FAB:en förblir dold även på mobil.

## Säkerhet - nuläge

Se [ADR 0013](docs/adr/0013-multi-user-accounts.md) för den fulla
motiveringen. Formulärbaserad inloggning med session (ersätter den
tidigare HTTP Basic-modellen helt, se
[ADR 0009](docs/adr/0009-whole-app-http-basic-auth.md), Superseded).

- Öppen självregistrering på `/registrera` - vem som helst kan skapa
  ett konto (med en e-postadress som användarnamn, som måste verifieras via
  mail innan inloggning, se nästa avsnitt). Varje användares vinlista är helt privat (`owner_id` på
  `wines`, `NOT NULL`) - ingen delning. Det finns en enda adminroll (ADR 0025) - se
  "Flera användare - nuläge".
- `UserDetailsService` läser bara från `UserRepository` (databasen).
  `authorizeHttpRequests` är `.requestMatchers("/registrera").
  permitAll()` + `.requestMatchers("/admin/**").hasRole("ADMIN")` +
  `.anyRequest().authenticated()` - `/admin/**` är den enda rollspärrade
  delen (en enda adminroll, ADR 0025); övriga rutter kräver bara inloggning.
- **CSRF är påslaget.** `thymeleaf-extras-springsecurity6` injicerar
  automatiskt CSRF-token i varje `th:action`-formulär; `vinkallare.html`
  har en `htmx:configRequest`-lyssnare som lägger till CSRF-headern på
  htmx-anrop (inget av dem ändrar tillstånd i dag), läst från två `<meta>`-taggar i `<head>`.
- **Alla läsande `WineRepository`-metoder scopeas per ägare**
  (`findAllByOwner`, `findByIdAndOwner`, `searchByOwner`). `deleteById`
  scopeas INTE på repository-nivå - `WineService.removeWine` verifierar
  ägarskap via `findByIdAndOwner` FÖRST och är ett no-op (inte ett fel)
  om det inte matchar, samma "bete sig som att vinet inte fanns"-princip
  som gäller överallt annars i appen.
- `WINECELLAR_ANTHROPIC_API_KEY` krävs för etikettskanning - utan den
  startar appen ändå (tom lokal default), men skanningsanropet
  misslyckas. `WINECELLAR_ANTHROPIC_MODEL` är valfri (default
  `claude-sonnet-5`).
- **"Håll mig inloggad" (se ADR 0020)** - en kryssruta i
  `login.html` (postar som `remember-me`, Spring Securitys egen
  defaultparameter). Hash-baserad remember-me (`SecurityConfig`s
  `.rememberMe(...)`), INTE det databasbackade persistenta läget -
  medvetet, se ADR:n för avvägningen. 30 dagars giltighetstid, hårdkodad
  konstant (ingen hemlighet, ingen anledning att göra den
  miljöspecifik). Signeringsnyckeln läses från `winecellar.remember-me.
  key`/`WINECELLAR_REMEMBER_ME_KEY` - samma mönster som
  `WINECELLAR_ANTHROPIC_API_KEY` (ofarlig lokal default, en riktig
  hemlighet krävs i produktion - annars kan cookien förfalskas av vem
  som helst med tillgång till en lösenordshash). En utloggning kan bara
  instruera webbläsaren att KASTA sin egen cookie (`Max-Age: 0`) - det
  hash-baserade läget är helt tillståndslöst server-side, så en tidigare
  kopierad cookie-sträng förblir giltig till sin egen utgångstid
  oavsett; bara ett lösenordsbyte eller en nyckelrotation
  ogiltigförklarar redan utfärdade cookies i efterhand.

## E-postverifiering och glömt lösenord - nuläge

Se [ADR 0026](docs/adr/0026-email-username-verification-and-password-reset.md).
Användarnamnet är en e-postadress; kontot är overifierat tills
användaren öppnat verifieringslänken och valt sitt lösenord där.

- **Flöde:** `RegistrationService` (register/activateAccount/resendVerification) och
  `PasswordResetService` (requestReset/checkToken/resetPassword) i `application`,
  tokens i `TokenService` + `UserTokenRepository` (tabell `user_tokens`, JPA +
  InMemory), webb: `RegistrationController`, `EmailVerificationController`
  (`/verifiera`, `/verifiera/ny`), `PasswordResetController`
  (`/glomt-losenord`, `/aterstall-losenord`). Alla fem rutter är `permitAll`.
- **Tokens:** 256 bitar `SecureRandom` (`TokenHasher`), bara SHA-256-hashen lagras,
  konstant-tidsjämförelse, engångsbruk, verifiering 24 h / återställning 1 h
  (`TokenService`), ETT token per användare och syfte (unikt constraint över
  `(user_id, purpose)`; en ny utfärdning ersätter det gamla). GET på länken FÖRBRUKAR INTE
  (visar bara ett formulär) - POST gör det, annars förbrukar en mailskanner länken.
- **E-postvalidering är avsiktligt lös** (`EmailAddress`): ändra den inte till en
  strikt RFC-regex. Användarnamn sparas trimmade i gemener och
  `UserRepository.findByUsername` är SKIFTLÄGESOKÄNSLIG. Äldre konton kan ha icke-
  e-post-namn (eller blandade versaler) - de loggar in som förr men kan inte
  använda "glömt lösenord". Ingen DB-unikindex på lower(username) (äldre dubbletter
  som skiljer sig på versaler hade kunnat stoppa uppstarten).
- **Registreringen frågar BARA efter e-postadressen.** Ett overifierat konto får ett
  oanvändbart platshållarlösenord (en DELAD fast bcrypt-hash av ett kasserat slumpvärde på 256 bitar - säkerheten vilar på disabled + okänd klartext, hashen finns för tidsjämnhet; ingen bcrypt vid registrering) och är `disabled` i
  `UserDetails`. Ingen känner alltså till något lösenord för ett förhandsregistrerat konto, och
  bara den som kontrollerar brevlådan kan välja ett (på verifieringslänken). Alla inloggningsfel
  ger samma `/login?error` (en egen `DaoAuthenticationProvider` i `SecurityConfig` kontrollerar `disabled` EFTER
  lösenordsjämförelsen, så ett overifierat konto genomgår samma bcrypt-arbete som fel lösenord
  och svarstiden avslöjar inte kontostatus; ingen egen failure-handler) och inloggningssidans felmeddelande innehåller en
  länk till "begär ny verifieringslänk". Remember-me avvisar disabled-konton via UserDetailsChecker.
- **Neutralt svar vid glömt lösenord:** samma sida oavsett adress, rate limit
  (`RequestRateLimiter`, 3 mail/adress/timme, i minnet, även för okända adresser),
  okända adresser gör motsvarande lätt arbete, och `SmtpMailSender` skickar på en
  egen tråd så att svarstiden inte avslöjar skillnaden. Lösenordsbyte avslutar
  sessioner via porten `SessionTerminator` (`RegistrySessionTerminator`, SessionRegistry).
- **Mail:** porten `MailSender`; `MailConfig` väljer `SmtpMailSender` om
  `winecellar.mail.host` är satt, annars `LoggingMailSender` (loggar INNEHÅLLET
  - och därmed tokenlänken - bara om `WINECELLAR_MAIL_LOG_CONTENT=true`; default av,
  så att tokens aldrig hamnar i produktionsloggar). Boots egen mail-autokonfig används
  inte (en tom `spring.mail.host` hade ändå aktiverat den). `MailConfig` bär även
  `Clock`-beanen (UTC) som tjänsterna använder - en `@Configuration` laddas inte av
  `@WebMvcTest`, så en controller som beror på dem testas med `@MockitoBean` på tjänsterna.
- **Nuläge, registrering/token (fällor att minnas):** `AccountWriter.activate` är EN transaktion:
  kontot måste fortfarande vara overifierat (annars ändras inget, lösenordet rörs aldrig),
  tokenet raderas villkorat (`UserTokenRepository.deleteById` returnerar om raden faktiskt
  raderades - engångsgrinden), kontot får det valda lösenordet och markeras verifierat. Efter
  aktivering skickas användaren till `/login?verified` (ingen automatisk inloggning).
  Omregistrering av en overifierad adress = "skicka ny länk" (`sendNewLink`): det gamla
  verifieringstokenet ersätts och ett nytt mailas. EN kvot (3/h/adress, `RequestRateLimiter`)
  för verifieringsmail, gemensam för registrering och resend: `hasCapacity` kontrolleras
  FÖRE något ändras (slut kvot = inget ändras, neutralt svar) och kvoten förbrukas först efter
  lyckad utfärdning. Okända adresser rör aldrig kartan; kartan har tak. Förloraren i ett
  samtidigt token-race på det unika constraintet får `DataIntegrityViolationException` (bevisat
  deterministiskt för båda syftena av `TokenIssueRaceIT`), som tjänsterna fångar, loggar på WARN
  (utan token) och besvarar neutralt. Samtidig förstagångsregistrering behandlas som "upptaget".
  Tester skapar verifierade konton via `support/TestUsers`/`TestAccounts` - det finns
  ingen "verifierad som standard"-konstruktor på `User`.
- **Mailtak, honeypot och städning (se [ADR 0027](docs/adr/0027-mail-abuse-protection.md) och [ADR 0028](docs/adr/0028-stale-unverified-account-cleanup.md)).** `MailBudget`
  (`application`) är ett GLOBALT tak för utgående mail, timme (`WINECELLAR_MAIL_MAX_PER_HOUR`,
  default 30) och dygn (`WINECELLAR_MAIL_MAX_PER_DAY`, default 150), gemensamt för registrering och ny
  länk. "Glömt lösenord" har en EGEN, mindre budget (`WINECELLAR_MAIL_RESET_MAX_PER_HOUR`/`_PER_DAY`,
  default 10/50; två `MailBudget`-bönor i `MailConfig`, injicerade med `@Qualifier`) så att ett fullt
  registreringstak aldrig svälter återställning; i minnet. Det globala taket återbetalas INTE vid
  mailfel (bara per-adress-platsen), och platserna lämnas tillbaka i en `finally` om inget mail lämnas över. Slut tak = inget konto/ingen ändring/inget mail och samma
  neutrala svar (`RegistrationResult.Deferred` ger samma redirect som `Registered`). Timtaket klipps
  till under nyckeltaket i `RequestRateLimiter` så att per-adress-kartan aldrig kan fyllas av levande
  poster. Kvoterna tas ATOMÄRT med `tryAcquire` före utfärdande (aldrig `hasCapacity` + förbruka
  efteråt) och lämnas tillbaka med `release` om utfärdandet felar; felar själva (asynkrona) utskicket
  anropar `SmtpMailSender` felcallbacken i `MailSender.send(..., onFailure)` och den per-adress-platsen
  återbetalas (det globala taket räknar försöket). Honeypot = dolt fält `kampanjref` (loggas på INFO utan adress) i `registrera.html`;
  ifyllt = redirect till samma bekräftelsesida utan att tjänsten anropas. Platshållarlösenordet för
  ett overifierat konto är en FAST giltigt formad bcrypt-hash (`UNUSABLE_PASSWORD_HASH`), inte en
  ny hash per registrering - måste förbli bcrypt-formad (kostnad 10) så att en inloggning mot kontot
  gör en full jämförelse och svarstiden inte avslöjar kontostatus. `AccountWriter` gör både aktivering
  och lösenordsåterställning transaktionellt med RIKTADE skrivningar (`UserRepository.activateAccount`,
  `updateHashedPassword`) - spara aldrig hela `User` där. `StaleAccountCleanup` (+ lyssnaren
  `StaleAccountCleanupTrigger` i `web`, som `@WebMvcTest` inte laddar) raderar vid lyckad inloggning
  utgångna `user_tokens` och overifierade konton äldre än 7 dagar UTAN giltigt token (högst en gång per timme, i minnet);
  fel fångas och loggas utan meddelande. `MailConfig` sätter `mail.smtp.starttls.required` när
  STARTTLS är på. Cucumber-kontexten sätter höga globala tak (`CucumberSpringConfiguration`);
  scenarierna för taken bygger egna tjänster med små tak (`RegistrationSteps`), och scenariot för
  städfel provocerar ett riktigt databasfel med en tillfällig trigger på `user_tokens`.
- **Migrering:** `db/migrations/2026-10-09-add-email-verification.sql` (`schema.sql` har
  motsvarande rader för `email_verified`) lägger till `users.email_verified`, backfillar ALLA befintliga rader
  till `true` INNAN `NOT NULL` och skapar `user_tokens` (och städar övergivna tidigare varianter av den: kolumnen
  `pending_password_hash`, ett partiellt index, dubbletter, och säkerställer ETT unikt
  constraint över `(user_id, purpose)` oavsett namn via uppslag i `pg_constraint`). Backfillen rör bara rader som
  är NULL, så en omkörning vid varje appstart påverkar aldrig ett medvetet overifierat
  konto. `EmailVerificationMigrationIT` bygger scratch-databaser med en GAMMAL
  users-tabell och riktiga rader samt gamla `user_tokens`-lägen (Hibernate-namngivet UK_ +
  pending-kolumn, partiellt index + dubbletter) och kör migreringsfilen två gånger (städningen av övergivna `user_tokens`-lägen finns
  BARA i migreringsfilen, inte i `schema.sql`, som bara ger slutläget för en färsk databas och körs
  idempotent på varje start; mot en färsk databas testas även `schema.sql`) (en tom Testcontainers-databas bevisar inget om
  migreringsordning, se Kända fällor). `AdminService.deleteUser` raderar användarens
  tokens (ingen FK).
- **Testfällor:** (1) De flesta UI-/persistenstester skapar sina konton med
  `support/TestAccounts` (ett redan VERIFIERAT konto, direkt via `UserRepository`,
  fria användarnamn) - inte via `RegistrationService`, som kräver e-postformat och
  verifiering. (2) Cucumber-kontexten importerar `AcceptanceTestBeans`: en
  `@Primary` `MutableClock` (flyttbar tid) och `FakeMailSender`. `RegistrationSteps`
  flyttar klockan 2 h framåt före varje scenario så att rate-limitarna (singleton i
  minnet) inte läcker mellan scenarier. (3) Ett `@WebMvcTest` av en ny controller som
  `@Import`ar `SecurityConfig` behöver ingen extra bean för mail - bara `@MockitoBean` på
  den tjänst controllern använder.

## Etikettskanning (LLM) - nuläge

Se [ADR 0012](docs/adr/0012-label-scanning-llm-integration.md) för
arkitekturen (port/adapter, `RestClient`, konfiguration via
miljövariabler).

- **`LabelInterpreter.interpret(...)` returnerar
  `Optional<InterpretedLabel>`** - `empty()` = totalt misslyckande
  (nätverksfel, LLM-fel, eller alla fem fälten `null`). Ett
  `InterpretedLabel` med enstaka `null`-fält är fortfarande ett
  LYCKAT resultat.
- **`LabelInterpretationService.interpretedFields()`** räknas ut från
  vilka av de fem fälten (namn, producent, årgång, land, region) som är
  icke-`null` i svaret - ingen separat boolesk flagga per fält.
- Etikettskanningens formulärfält döljs helt vid redigering
  (`th:if="${wine.id == null}"`) - bara relevant vid tillägg.
- Klientsidans nedskalning (Canvas, före uppladdning) är den enklaste
  av projektets JS-flöden - jämför med bulkimportens (se nedan), som
  också behöver hantera formatval för transparens.
- Statusraden "Fyllde i: ..." byggs från en FAST fältordning
  (`INTERPRETED_FIELD_ORDER`), inte ett `HashSet`s iterationsordning -
  annars blir meddelandet icke-deterministiskt mellan körningar.

## Chatt om vinsamlingen (LLM) - nuläge

Se [ADR 0021](docs/adr/0021-wine-chat-conversational-llm-integration.md)
för arkitekturen. Egen konversationsdomän + egen LLM-port,
skild från etikettolkningen (ovan) trots att båda pratar med samma
externa tjänst - formen är fundamentalt olik (löpande konversation
kontra enstaka strukturerad extraktion).

- **`Conversation`/`ChatMessage`** (`domain/`) är tunna, som `Wine`/
  `User` - `ConversationRepository` (`application/`) är EN port för
  båda (aggregat, inte två separata repositories), med en JPA-adapter
  (`JpaConversationRepository`, produktion) och en in-memory-adapter
  (`InMemoryConversationRepository`, acceptanstester) - samma mönster
  som `WineRepository`.
- **`WineChatAssistant.reply(wines, history)` returnerar
  `Optional<String>`** - samma "tomt = totalt misslyckande"-konvention
  som `LabelInterpreter`. `ChatService` sätter INTE ett fel-läge om
  detta händer - den sparar ett vanligt assistentmeddelande med en fast
  standardtext (`ChatService.ASSISTANT_UNAVAILABLE_MESSAGE`) istället,
  eftersom användarens eget meddelande redan hunnit sparas och ett
  vanligt chattmeddelande är enklare att visa än ett särskilt felläge.
- **`AnthropicWineChatAssistant`** återanvänder samma `RestClient`-
  uppkoppling/nyckel/modell som `AnthropicLabelInterpreter` - men bygger
  en systemprompt av HELA den aktuella vinlistan (alla fält, inte bara
  vinlistans direkt synliga delmängd) och skickar med HELA
  konversationshistoriken som `messages`-arrayen, eftersom tjänsten är
  stateless mellan anrop.
- **Gränserna (`winecellar.chat.max-conversations`/
  `winecellar.chat.max-messages-per-conversation`, miljövariabler
  `WINECELLAR_CHAT_MAX_CONVERSATIONS`/
  `WINECELLAR_CHAT_MAX_MESSAGES_PER_CONVERSATION`, default 20/40)
  kontrolleras i `ChatService`, INNAN något meddelande sparas eller
  assistenten anropas** - en nådd gräns kostar alltså aldrig ett
  onödigt externt anrop. Blockerar med `ChatResult.LimitReached`
  (ett meddelande, inte ett kastat fel) - `ChatController` visar det som
  en flash-`fel`-attribut och navigerar INTE bort, samma
  Post-Redirect-Get-princip som resten av appens flash-meddelanden.
- **Ingen tom konversation finns någonsin** - `ChatService.
  startConversation(...)` skapar konversationen OCH skickar dess första
  meddelande i samma anrop (titeln avkortas från just det meddelandet).
  `ChatController` har därför bara EN `POST /chatt` (ny konversation +
  första meddelandet), inte en separat "skapa tom konversation"-rutt.
- **Radering (`POST /chatt/{id}/radera`) raderar meddelandena EXPLICIT
  före konversationen i samma transaktion** (`JpaConversationRepository.
  deleteByIdAndOwner`) - ingen `ON DELETE CASCADE` i schemat, bara det
  FK-constraint Hibernate genererar från `@ManyToOne`.
- **`ConversationEntity.owner`/`ChatMessageEntity.conversation` är
  `FetchType.EAGER`** - samma fix som `WineEntity.owner` (se Kända
  fällor). Verifieras av `chatt-persistens.feature` mot en riktig Postgres
  (Testcontainers).
- **Navigationsentry: hamburgarmenyn i toppraden** (se "Designsystem och
  navigation" ovan), inte en egen knapp på vinlistan.
- **Assistentens svar tolkas som markdown och renderas som riktig HTML**
  av `ChatMarkdownRenderer` (paketprivat, `web`,
  [commonmark-java](https://github.com/commonmark/commonmark-java)).
  `ChatController.show(...)` bygger en `ChatMessageView(role, content,
  html)` per meddelande - `html` är bara satt för ASSISTANT
  (rendering-klara värden beräknas i controllern, inte i mallen).
  **Användarens egna meddelanden renderas INTE som markdown** (escapad
  `th:text`, `.meddelande-text` med `white-space: pre-wrap`); bara
  assistentens går via `th:utext`.
  **Svaret är opålitlig indata** (även påverkbart via prompt-injektion):
  `escapeHtml(true)`, `sanitizeUrls(true)` och en egen `UrlSanitizer`
  som ersätter `DefaultUrlSanitizer` och även spärrar `data:`, för både
  länkar och bilder. Täckt av `ChatMarkdownRendererTest` och
  `ChatControllerTest`. Bara kärnspecifikationen (ingen
  tabellextension). `.softbreak("<br />\n")` behövs, annars flyter
  enkla radbrytningar ihop. Stilen är scopad under
  `.meddelande-innehall`.
  **Testfälla:** `getClientRects()` ger EN rektangel för ett
  block-element - använd en `Range` över innehållet för att räkna visuella
  rader, och `distinct()` på Y-positionerna (se `ChattFormIT`).
- **Assistentsvaret länkar till nämnda viner i vinlistan**
  ([ADR 0024](docs/adr/0024-chat-wine-mention-links.md)).
  `ChatWineMentionLinker` (paketprivat, `web`) körs MELLAN
  markdown-parsning och HTML-rendering (`ChatMarkdownRenderer.parse`/
  `render`, samma `Parser`/`HtmlRenderer`-instanser som `toSafeHtml`) och
  matchar ägarens faktiska vinnamn (`WineService.listWines(owner)`)
  mot syntaxträdet: exakt, skiftlägesokänsligt, ordgränsmedvetet. Den
  går inte in i befintliga länkar, och kodstycken träffas inte. Både den
  enskilda länken och samlingslänken (en `name` per distinkt nämnt vin,
  alfabetiskt, sist i svaret) går mot `names`-facetten
  (`/?reset=true&name=...`), inte fritextsökningen.
  Regler som måste bevaras:
  - Vid varje startposition avgör bara den LÄNGSTA kandidat vars innehåll
    stämmer. Faller dess gräns skapas ingen länk (hellre ingen än fel),
    och skanningen hoppar förbi hela kandidaten.
  - `normalizeApostrophes` (sex varianter) används bara för jämförelsen;
    den visade texten är originalet. En apostrofvariant räknas som
    icke-ordtecken även om Unicode kallar den bokstav (`ʼ`, U+02BC).
  - Vinnamn kan ha skräp-mellanslag i lagrad data: kandidatlistan,
    `applyFormFields`, namnfacetten i `WineService.search(...)` och
    `SearchCriteria.Builder.names(...)` trimmar alla.

## Flera användare - nuläge

**Senaste login.** `User.lastLoginAt` = `users.last_login_at`
(nullable i `UserEntity`, NOT NULL DEFAULT now() i `schema.sql` efter backfill;
fristående `db/migrations/2026-10-08-add-user-last-login-at.sql`).
- Sätts av `LastLoginRecorder` (`web`) på `InteractiveAuthenticationSuccessEvent`:
  publiceras vid formulär- OCH remember-me-inloggning, INTE vid registreringen
  (där sätts värdet till `createdAt` i `RegistrationService`; man loggas inte
  in direkt efter registrering).
- Skrivs via riktade `UserRepository.updateLastLogin`; fel fångas och loggas,
  en inloggning fälls aldrig. Snävt race: `SettingsController`/
  `AdminService.makeAdmin` läser och sparar hela `User` och kan i teorin ge ett
  något äldre värde - nästa inloggning rättar det.
- Fällor: varje kopia av en `User` måste bära vidare fältet;
  `LastLoginRecorder` är en `@Component` som `@WebMvcTest` inte laddar - `@Import`
  den (`LastLoginRecorderTest`, som också täcker remember-me; Cucumber-kontexten
  saknar remember-me-nyckel).
- Adminsidan visar Skapad/Senaste login som `yyyy-MM-dd HH:mm` i UTC
  (`AdminUserView`), rubrikerna säger "(UTC)".

**Auditlogg (se [ADR 0032](docs/adr/0032-audit-log.md)).** Tabell `audit_events`, domänobjekt
`AuditEvent`, port `AuditLogRepository` (JPA + InMemory), skrivs via `AuditLog` (application), som sväljer
alla fel. Anropen ligger i webblagret (`WineController`, `ImportController`, `LoginAuditRecorder`) EFTER
att handlingen genomförts och utanför dess transaktion - en ny väg som ändrar viner måste själv anropa
`AuditLog`. Läsningen går via `AdminService.auditLog` (`/admin/logg`). Fällor: (1) `action`/`outcome` är
`String` i `AuditEventEntity`, INTE `@Enumerated` (Hibernate hade lagt en CHECK som `ddl-auto: update`
aldrig uppdaterar) - byt inte; `AuditLogRepositoryIT` vaktar det. Ta aldrig bort ett enumvärde som kan
finnas i tabellen (läsningen gör `valueOf`). (2) `SEARCH` jämförs mot det senast visade filtret i
sessionen (`SearchFilterText`), eftersom verktygsraden skickar allt även vid sorteringsbyte; en ny
filterfacett måste in både där och i villkoret för "inskickat filter" i `WineController.wineCellar`.
(3) `@WebMvcTest` av `WineController`/`ImportController` behöver `@MockitoBean AuditLog`.

**Admin (se [ADR 0025](docs/adr/0025-admin-role-and-user-deletion.md)).**
`User.admin` (`users.is_admin`, nullable i `UserEntity` + skärpt till NOT
NULL DEFAULT false i `schema.sql`, samma mönster som
`own_rating_from_scale`; fristående `db/migrations/2026-10-07-add-user-is-admin.sql`).
Ingen blir admin av migreringen eller av registrering - första admin sätts
manuellt (`UPDATE users SET is_admin = true WHERE username = '...'`).
`SecurityConfig.userDetailsService` ger `ROLE_ADMIN` åt admin, och
`/admin/**` kräver `hasRole("ADMIN")` (utloggad -> /login, icke-admin ->
403). `AdminService` (application) kontrollerar OCKSÅ själv att den
agerande är admin (no-op/tom lista annars) och raderar i FK-ordning i en
transaktion: `ConversationRepository.deleteAllByOwner` (meddelanden före
konversationer) -> `WineRepository.deleteAllByOwner` (via entiteterna, så
Hibernate tar `wine_tags`) -> `UserRepository.deleteById`. `deleteAllByOwner`
tar INTE null (kastar) - ett null hade raderat allas data. Det gäller
ALLA owner-metoder i `WineRepository`/`ConversationRepository` (både
in-memory- och JPA-adaptrarna): ett null-owner kastar
`NullPointerException`, det finns ingen "oscopead" betydelse. Tester måste ha en riktig ägare (`StepSupport.OWNER`
i in-memory-scenarier) och städar per ägare - det finns medvetet ingen
oscopead väg på produktionsporten.
En admin kan inte radera sig själv (servern ignorerar det; knappen visas
inte), men kan radera en annan admin - "minst en admin finns alltid"
garanteras INTE (ömsesidig radering kan ge noll admins; återställ med
manuell SQL `UPDATE users SET is_admin = true ...`).
**`CurrentUser` är FAIL-CLOSED:** `owner`/`find` kastar
`AuthenticationCredentialsNotFoundException` (-> 302 till /login) om
användaren inte finns i databasen. Repositoryna kastar dessutom på
null-ägare (djupförsvar), men nya anropsplatser får aldrig själva falla
tillbaka på null - ett null-ägarargument får aldrig betyda "alla".
Settings-POST-vägarna använder `CurrentUser.find` (`FailClosedRoutesTest`), och `WineController.interpretLabel` slår upp användaren FÖRE det betalda LLM-anropet. Regel: ingen extern tjänst eller skrivning före första `CurrentUser`-uppslaget.
Controller-tester som loggar in med `user(...)` utan riktig användarpost
måste därför stubba `userRepository.findByUsername` (se
`defaultUserForAnyPrincipal` i `WineControllerTest`). **Fällor:** (1) `new User(...)` har nu nio komponenter (sist `emailVerified`) - varje kod
som kopierar en användare måste bära vidare `admin` och `emailVerified`, annars
degraderas kontot tyst vid nästa sparning. Använd `user.withAdmin(..)`/`withHashedPassword(..)`/
`withEmailVerified(..)`/m.fl. i stället för en ny konstruktor. (2) Rättigheter
läses in vid inloggning (sessionen), så "Gör till admin" syns i menyn först
efter målets nästa inloggning. (3) En session läser inte om
`UserDetailsService`, så en raderad användares session lever kvar - det
bärande skyddet är det fail-closed `CurrentUser` ovan
(`DeletedUserAccessTest`, som loggar in via den riktiga `/login`-kedjan). Som extra skikt finns ett
`SessionRegistry` (bean i `SecurityConfig`, `maximumSessions(-1)`,
`HttpSessionEventPublisher`) som `AdminController` använder för att
upphäva raderad användares sessioner; remember-me-cookien faller på att
`UserDetailsService` inte hittar användaren (båda verifierade i
`AdminControllerTest`). Registret är i minnet - passar enkelinstansdrift.
(4) Admin-raderingsscenarierna (`admin-funktionalitet.feature`/`AdminSteps`)
körs mot riktig Postgres (Spring-bönor), inte InMemory-dubbletterna, för
att bevisa FK-ordningen.

Se [ADR 0013](docs/adr/0013-multi-user-accounts.md). `User`/
`User.UserId` (`domain/`) + `UserRepository`-port (JPA + InMemory-
adaptrar). `Wine.owner` (`User.UserId`) är en vanlig record-komponent -
en redigering (`existing.toBuilder()...`) bär automatiskt vidare rätt
ägare; en ny post stämplas explicit
(`.owner(currentOwner(authentication))`) i `WineController`.
`WineService.save(Wine)` tar medvetet inget owner-argument - all
ägarlogik sitter i anropande kod.

`owner_id` är `NOT NULL` i databasen (satt direkt i `schema.sql`, inte
via `@JoinColumn(nullable = false)` - se Kända fällor om varför).
`WineEntity.owner` är `FetchType.EAGER` (inte `LAZY`) - se Kända fällor.

**`User.defaultMinQuantityFilter`** är vinlistans sparade "Antal flaskor
minst"-standardval - default 1 för ett nytt konto (se
`RegistrationService`), redigerbart i Inställningar
(`SettingsController`/`installningar.html`, `POST /installningar/
antal-flaskor-filter`). `WineController.wineCellar(...)` faller
tillbaka till det sparade värdet när `GET /` saknar en explicit
`minQuantity`-parameter; en explicit parameter åsidosätter alltid,
samma princip som `sort`/`direction`. `SearchCriteria.minQuantity` är
ett tröskelvärde (`quantity >= minQuantity`, "minst", inte "fler än"),
inte en facett; 0 betyder ingen begränsning och är byggarens default.
Kolumnen `users.default_min_quantity_filter` är nullable i
`UserEntity` och skärps till NOT NULL DEFAULT 1 i `schema.sql` (samma
mönster som `wines.owner_id`/`wines.quantity`; engångsmigrering av
tidigare sparade värden i `db/migrations/2026-09-08-bump-default-min-
quantity-filter-to-one.sql`). Filterpanelens badge räknar filtret bara
när värdet AVVIKER från användarens sparade default.

**Vinlistans övriga filtrering (sökterm, sortering, vintyp, ursprung,
taggar - INTE `minQuantity`) minns sig kvar för hela
webbläsarsessionen ([ADR 0023](docs/adr/0023-session-scoped-filter-memory.md)),
i `HttpSession` - inte i databasen.** `WineController.resolveFilter(...)`:
- En request med `sort` och/eller `direction` (formuläret och chipsen
  skickar alltid dem) är en FULLSTÄNDIG beskrivning och ERSÄTTER hela
  det ihågkomna tillståndet - annars går den sista kryssrutan i en facett
  inte att avmarkera.
- En request utan dem (bar `/`, `redirect:/`, "Avbryt") slår ihop fält
  för fält: explicit värde vinner, annars sessionens minne.
- `reset=true` ("Rensa"-länkarna) utgår från standardvärdena i stället
  för minnet, och applicerar därefter övriga explicita parametrar på
  samma request (chattens "visa dessa viner"-länk kräver det).
- En ny session startar om från standardvärdena.

**`User.ownRatingFromScale`** ([ADR 0022](docs/adr/0022-own-rating-freetext.md))
styr om `vin-formular.html`
erbjuder "Eget betyg" som ett fritextfält (default, avmarkerad, för både
nya och redan existerande konton) eller en dropdown med munskänkarnas 29
etiketter - redigerbart i Inställningar (`SettingsController`/
`installningar.html`, `POST /installningar/eget-betyg-skala`). Samma
NULLABLE-i-Java/NOT NULL-i-SQL-mönster som `defaultMinQuantityFilter`
ovan (kolumnen `users.own_rating_from_scale` skärps till NOT NULL
DEFAULT false i `schema.sql`). Se "Domänmodell - nuläge" ovan för varför
inställningen bara styr FORMULÄRET, inte vad som faktiskt sparas.

## Excel-import/export - nuläge

Se [ADR 0014](docs/adr/0014-web-based-excel-import-export.md) och
README:s "Import och export av Excel-data" för kommandon/kolumnlayout.
Webbaserad. `WineRowParser`/`WineRowWriter`/`ImageMatcher` ligger
i `infrastructure/excel/`.

- **"Eget betyg" (kolumn O) är enligt [ADR 0022](docs/adr/0022-own-rating-freetext.md)
  fri text** - läses/skrivs
  rakt av, utan validering mot de 29 kända etiketterna. "Munskänkarnas
  betyg" (kolumn S) är oförändrat validerat mot dem (`Rating.fromLabel`,
  kastar ett tydligt fel annars).
- **Taggar (kolumn L)** läses/skrivs som en kommaseparerad
  lista via en liten egenskriven `TagListCsv` (`infrastructure/excel/`,
  standard CSV-citering - ett citattecken runt en tagg som själv
  innehåller ett kommatecken, dubblerat citattecken för ett citattecken
  inuti taggen). Ingen extern CSV-bibliotekdependency lades till -
  reglerna var enkla nog att hålla små och egna, samma "normalisera
  inte i onödan"-linje som resten av fritextfälten.
- **Export:** `GET /export/xlsx` (den inloggade användarens egna viner,
  sorterade på namn) och `GET /export/bilder.zip` (en fil per vin med
  bild, namngiven enligt bildnamnskonventionen nedan). Exporten är
  byte-exakt.
- **Import** sker i två steg: `POST /import` (torrkörning - parsar och
  dubblettkontrollerar, sparar INGENTING) och `POST /import/commit`
  (sparar bara rena nya viner; dubbletter sparas inte, se
  [ADR 0018](docs/adr/0018-remove-import-duplicate-strategies.md)).
  Uppladdad fil/bildmapp mellanlagras i en temp-mapp på disk
  (`Files.createTempDirectory("winecellar-import-")`) - bara sökvägen
  ligger i `HttpSession`, inte bilddatan (se
  [ADR 0015](docs/adr/0015-bulk-import-images-lossy-jpeg.md) för
  varför: multipart-gräns och JVM-heap-belastning från okomprimerade
  bulk-uppladdningar).
- **Bildnamnskonvention (nuvarande regel, `ImageMatcher.fileNameStem`):**
  stammen byggs av VILKA fält som faktiskt är satta (producent, namn,
  årgång - namn alltid obligatoriskt), separerade med understreck
  (`<producent>_<namn>_<årgång>`, `<producent>_<namn>`, `<namn>_<årgång>`
  eller bara `<namn>`). Mellanslag *inom* ett fält bevaras - bara
  separatorn *mellan* fälten är understreck. **Ingen fallback till
  namn-bara matchning om raden har MINST ett identitetsfält
  (producent/årgång) satt** - hittas ingen fil som matchar den
  specifika stammen exakt kopplas ingen bild alls, istället för att
  gissa mot namnet (så att två viner med samma namn men olika
  producent/årgång aldrig kan råka dela fel bild). En rad helt utan
  identitet (bara namn) matchar fortfarande mot en namn-bara fil.
- **Bulkimportens bilder skalas ned och komprimeras klientsidan
  (Canvas) innan uppladdning** - normalt JPEG, men WebP (med PNG-
  fallback om webbläsaren inte kan koda WebP) om bilden har någon
  transparent/halvtransparent pixel. En export följt av en re-import
  ger alltså INTE bit-identiska bilder tillbaka, bara visuellt
  likvärdiga - medvetet, se
  [ADR 0015](docs/adr/0015-bulk-import-images-lossy-jpeg.md). Detta
  gäller bara bulkimporten - den vanliga enskilda bilduppladdningen
  (`vin-formular.html`) och etikettskanningen sparar aldrig en
  nedskalad bild.
- **Övergivna temp-importmappar städas** vid lyckad inloggning
  (`InteractiveAuthenticationSuccessEvent`, `PendingImportCleanup`,
  mappar äldre än 2 timmar) - se
  [ADR 0017](docs/adr/0017-login-triggered-temp-import-cleanup.md).
  `ImportController.preview()` tar dessutom alltid bort en egen,
  tidigare ej committerad temp-mapp innan en ny skapas.
- `.xlsx`-filen har ingen "Bild"-kolumn - all bildhantering går via
  `/export/bilder.zip`/mappuppladdningen.

## Kända fällor att vara uppmärksam på

- **En push till en gren vars PR redan mergats kopplas inte till PR:en** -
  commiten når aldrig huvudgrenen. Kontrollera
  `gh pr view <nr> --json state` före en uppföljande push; är PR:en
  mergad, gör en ny gren från huvudgrenen och en ny PR.
- **`open-in-view: false` gör att en lat JPA-relation som läses efter
  repository-anropet kastar `LazyInitializationException`** - relationer
  som domänobjektet byggs av (t.ex. `WineEntity.owner`) är
  `FetchType.EAGER`. Ett test av en enskild sparning avslöjar det inte
  säkert.
- **Gherkin på svenska kräver `# language: sv`** som absolut första rad i
  varje `.feature`-fil.
- **Cucumber Expressions skiljer sig från reguljära uttryck på ett sätt
  som ger förvirrande felmeddelanden, inte bara "hittar ingen match".**
  `@När("... i (stigande|fallande) ordning")` (regex-stil alternation)
  matchar tyst ingenting - `|` är bara en vanlig bokstav i en Cucumber
  Expression. Cucumber Expressions egen alternationssyntax (`/`) kastar
  i sin tur "An alternation can not be used inside an optional" om den
  läggs innanför en parentes (parenteser betyder *valfri text*, inte en
  fångstgrupp). Lösning: undvik alternation helt - två separata
  `@När`-metoder som anropar samma privata hjälpmetod.
- **Två stegklasser som delar samma Gherkin-steg måste vara EN klass,
  inte två - annars pratar de med olika servicelager-instanser inom
  samma scenario.** Cucumber-JVM (utan DI-container) skapar en ny
  instans av VARJE stegklass per scenario och kör ALLA `@Before`-hooks
  från ALLA klasser vars steg förekommer i scenariot. Om två klasser
  var för sig gör `wineService = new WineService(new
  InMemoryWineRepository())` blir det två separata repository-instanser
  även inom samma scenario - ett vin sparat i den ena är osynligt för
  den andra. Lägg nära besläktade steg i samma klass istället.
  **Variant av samma fälla, mellan klasser i stället för inom en:** när
  två SKILDA stegklassers globala `@Before`-hooks rör samma tabeller i
  motsatta riktningar (en skapar det den andra raderar), räcker det
  inte att bara tvinga EN inbördes ordning mellan de två metoderna - en
  delad resurs som både måste tömmas OCH fyllas på i rätt ordning kan
  kräva att en av metoderna delas upp i flera `@Before(order = ...)`
  som interfolieras med den andra klassens hook (t.ex. viner → users →
  nytt testkonto).
- `junit-platform-suite-engine` måste vara ett explicit beroende, inte bara
  `junit-platform-suite`.
- **Mockito + nya JDK-versioner**: ger `@MockitoBean` "Byte Buddy could not
  instrument all classes" lokalt, lås tillfälligt `mockito.version`/
  `byte-buddy.version` till nyare än Spring Boots BOM. Sedan Spring Boot 4.1.4
  finns inga sådana låsningar kvar - BOM:ens versioner räcker.
- **Spring Boot 4 - fällor att minnas:** (1) Testcontainers 2 behöver
  `commons-lang3`, som följer med `commons-compress` 1.28 via `poi-ooxml`; dras
  `commons-compress` ner till en äldre version faller alla IT på `NoClassDefFoundError`. (2) Spring
  Security 7 svarar med en RELATIV `Location: /login`; i drift gör
  `ForwardedHeaderFilter` den absolut igen, men i `@WebMvcTest` syns den relativa.
  (Spring Boot 4.2 gör dessutom omdirigeringar relativa och 303 bakom proxyn som
  standard - `server.tomcat.servlet.use-relative-redirects: false` behåller det gamla.)
  (3) `TestRestTemplate` följer omdirigeringar även efter POST - använd
  `withRedirects(HttpRedirects.DONT_FOLLOW)` när 302-svaret själv ska testas.
  (4) JSON är Jackson 3 (`tools.jackson`): konverteringar som `asInt()`/`asString()`
  kastar där Jackson 2 gav ett standardvärde - ange standardvärdet. Anthropic-adaptrarna
  fångar alla fel tyst och har inga egna tester, så ett sådant fel syns bara som
  "kunde inte tolka". (5) Hibernate 7 lägger ett unikt constraint över
  `wine_tags(wine_id, tag)` (ddl-auto: update; finns det dubbletter loggas felet och
  appen startar ändå utan constraint). (6) Tomcat 11 tillåter som standard bara 50 delar per multipart-request (och
  512 byte rubriker per del) - `server.tomcat.max-part-count`/`max-part-header-size`
  är höjda i `application.yml`. Fler bilder eller taggar än så ger annars 413, vilket
  bara syns mot en riktig server (`MultipartLimitsIT`), inte i MockMvc. (7) Spring
  Security kastar numera för lösenord över bcrypts 72 byte vid kodning;
  `TruncatingPasswordEncoder` kapar på byte-nivå som förut (inte på teckengräns -
  då går redan lagrade hashar inte att matcha).
- **`cucumber-spring` kräver exakt en `@CucumberContextConfiguration`-klass
  så fort den finns på classpath** - annars kraschar hela Cucumber-suiten,
  inte bara de scenarier som faktiskt behöver Spring. Lägg inte till
  `cucumber-spring`/Testcontainers-Postgres förrän ett persistensscenario
  faktiskt skrivs - annars tvingas rena CRUD-scenarier boota en full
  Spring-kontext (och kräva en databas) helt i onödan.
- **`@WebMvcTest`-slice-tester ser inte `SecurityConfig` automatiskt.**
  Utan `@Import(SecurityConfig.class)` slår Spring Boots egen
  standardsäkerhet in istället - redan gröna kontrollertester börjar
  plötsligt få 401. Varje ny bean-parameter på en `@Bean`-metod i
  `SecurityConfig` måste dessutom speglas i ALLA `@WebMvcTest`-klasser
  som importerar den (t.ex. ett nytt `@MockitoBean UserRepository` när
  `userDetailsService` fick ett nytt beroende).
- **Playwright Javas `Playwright.create()` installerar alla tre
  webbläsarmotorer (Chromium, Firefox, WebKit), inte bara den som faktiskt
  används i testet.** Kör installationssteget utan att begränsa till en
  enskild motor (se README:s "Köra tester"), annars försöker drivrutinen
  ladda ner de saknade motorerna vid nästa `mvn verify`.
- **Clever Cloud injicerar apparens miljövariabler även i byggsteget, inte
  bara vid körning.** En riktig produktionshemlighet kan då plockas upp av
  `@Value(...)` under `mvn test` i stället för `application.yml`s lokala
  default, och ett hårdkodat testlösenord slutar matcha. Pinnar man
  testvärden med `@TestPropertySource(properties = "...")` slipper man
  överraskningen - gäller varje ny `@WebMvcTest`-klass som autentiserar
  med hårdkodade testuppgifter.
- **PowerShell trasslar till `-Dexec.args="<flera mellanslagsskilda
  värden>"`** på ett sätt som inte ger ett tydligt citattecken-fel, utan
  ett förvirrande "Plugin ... could not be resolved" från Maven. Bash
  hanterar samma syntax utan problem. Lösning: sätt flervärdesargument
  som miljövariabler istället och skicka bara ett enda värde (utan
  mellanslag) via `-Dexec.args`.
- **Utan `<meta name="viewport" content="width=device-width,
  initial-scale=1">` triggas aldrig CSS-brytpunkten på riktiga mobila
  webbläsare** - de renderar då mot en betydligt bredare virtuell yta
  (~980px, zoomat ut) istället för mot den faktiska skärmbredden.
- **Playwrights `setViewportSize(...)` ensamt räcker inte för att fånga
  ovanstående klass av bugg.** Chromium respekterar bara den
  mobilspecifika "ingen viewport-tagg → rendera brett och zooma ut"-
  kvirken när `isMobile(true)` är satt på kontexten. Sätt alltid
  `isMobile(true)` (och gärna `setHasTouch(true)`) på mobilkontexter i
  UI-tester som ska spegla en riktig telefon, inte bara en smal skärm.
- **`@Lob private byte[] fält` mappar till Postgres `oid` (large object)
  med Hibernates standardinställningar, inte `bytea`.** Syns inte i en
  end-to-end-verifiering som bara testar HTTP-beteendet (bytes stämmer
  ändå via JDBC) - bara genom att faktiskt inspektera kolumntypen
  (`\d <tabell>`). Risken är föräldralösa poster i `pg_largeobject`.
  Använd `@JdbcTypeCode(SqlTypes.VARBINARY)` för en riktig `bytea`-
  kolumn istället. Kom ihåg att kontrollera detta explicit för framtida
  `@Lob byte[]`-fält.
- **Hibernates `ddl-auto: update` är opålitligt för ALTER av en redan
  existerande kolumn** (typbreddning, NOT NULL-tillägg), särskilt när en
  genererad kolumn (`GENERATED ALWAYS AS ... STORED`) beror på den. Gör
  breddningar/skärpningar själv med explicit SQL, lita inte på att en
  lyckad deploy bevisar att Hibernates ALTER gick igenom, och underhåll
  hellre en härledd kolumn (som `search_vector`) med en trigger. NOT NULL
  på en kolumn i en befintlig tabell sätts därför i `schema.sql` (efter
  backfill), inte med `nullable = false` i annoteringen.
- **En datamigrering som både konverterar data och lättar på en
  begränsning måste släppa begränsningen FÖRE konverteringen** - en
  `CHECK` valideras per statement, inte vid `COMMIT`, så en transaktion
  räddar inte. Testcontainers kör mot en tom databas, där fel ordning
  aldrig syns: verifiera mot en riktig databas med en rad i det GAMLA
  tillståndet, och kontrollera både att migreringen lyckas och att datat
  blev rätt.
- **Spring Boots `ScriptUtils` (kör `schema.sql` via `spring.sql.init.
  mode: always`) delar upp filen i separata JDBC-anrop genom enkel
  strängsökning efter `;`** - den förstår inte PL/pgSQL:s
  `$$...$$`-citerade funktionskroppar och kapar en
  `CREATE FUNCTION ... AS $$ ... $$`-sats mitt i vid första `;` inuti
  funktionskroppen. Lösning: `spring.sql.init.separator: ";;"` - varje
  toppnivåsats avslutas med `;;`, medan enstaka `;` inuti en
  dollar-citerad funktionskropp lämnas orörda och tolkas korrekt av
  Postgres självt.
- **`.vk-bildyta` (den breda kortvyns bildkolumn) kräver
  `position: absolute` för bilden/platshållaren, inte bara
  `min-height: 0`, för att undvika att en smal/hög bild tvingar upp
  hela radens höjd.** Grid-/flex-item har `min-height: auto` som
  standard, vilket låter deras eget innehålls naturliga
  bildförhållande-höjd räknas in i "auto"-radens höjd - särskilt
  märkbart när en smal/hög bild kombineras med ett kort med lite text.
  `min-height: 0` på containern räcker INTE (verifierat). Den robusta lösningen är att ta bilden helt ur
  dokumentflödet (`position: absolute; inset: 0` på en `position:
  relative`-container) - absolutpositionerade element kan aldrig bidra
  till en förälders/grid-radens automatiska storleksberäkning.
  **Testmetod värd att komma ihåg om den här CSS:en någonsin rörs
  igen:** verifiera alltid med BÅDE en ovanligt smal/hög testbild OCH
  ett vin med minimal text samtidigt - varken "Ingen bild"-
  platshållaren eller en "typisk" bild/textkombination avslöjar buggen.
- **Cookiernas `Secure`-flagga förutsätter att appen VET att anropet gick
  över HTTPS** (se [ADR 0020](docs/adr/0020-remember-me-hash-based.md)).
  Clever Cloud terminerar TLS i en proxy och skickar `X-Forwarded-Proto`.
  `server.forward-headers-strategy: framework` (`ForwardedHeaderFilter`)
  räcker för remember-me-cookien men INTE för sessionscookien
  (JSESSIONID), som Tomcat skriver själv. Den tvingas säker med
  `server.servlet.session.cookie.secure: true`, bara i
  `application-prod.yml` - som standard hade inloggningen över lokal
  HTTP slutat hålla. Kräver `SPRING_PROFILES_ACTIVE=prod` i Clever
  Cloud. `ForwardedHeadersIT` verifierar båda profilerna.
  Medvetet accepterade risker (ADR 0020): filtret litar på
  `X-Forwarded-Proto` och `-Host`/`-Port`/`-Prefix` från vilken källa som
  helst (kan i teorin påverka `Secure`-flaggan respektive
  omdirigeringsmålet efter inloggning).
