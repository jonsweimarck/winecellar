# Kontext för Claude Code

Se @README.md för arkitektur, datamodell och arbetsprocess. Den här
filen beskriver **nuläget** per delsystem (uppdateras på plats när
något ändras) och en samlad lista över kända fällor som är värda att
komma ihåg om man rör samma kod igen. Den fullständiga, story-för-story-
kronologin (hur vi kom hit, inklusive avslutade återvändsgränder och
verifieringssteg för enskilda YouTrack-stories) finns i @docs/devlog.md
- den laddas inte automatiskt i en session, läs den vid behov.

## Dokumentation

Repot har fyra dokumentationslager med olika syften - blanda inte ihop
dem:

- **`README.md`** - nuläget för en människa som vill förstå/köra
  projektet. Ingen historik.
- **`CLAUDE.md`** (den här filen) - konventioner, nuläge per delsystem,
  kända fällor. Laddas automatiskt i varje session.
- **`docs/adr/`** - bindande arkitektur-/designbeslut, en fil per
  beslut. Mall och skrivregler (bl.a. att undvika citerade metod-/
  klassnamn, felmeddelanden och kodsnuttar i löptexten - tillagt
  WINE-36, 2026-08-06, efter att ADR:erna hade driftat mot att bli
  kod-dokumentation) finns i `docs/adr/README.md` - läs den innan du
  skriver en ny ADR eller ändrar en befintlig.
- **`docs/devlog.md`** - fullständig, kronologisk story-för-story-logg,
  utbruten ur den här filen 2026-08-06. Laddas INTE automatiskt - läs
  vid behov.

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

## Namngivning

- Tabell- och kolumnnamn på engelska, plural för tabellnamn (`wines`).
- **Undantag:** svenska egennamn som syftar på svenska institutioner
  behåller sitt svenska namn rakt av - `munskankarna_review`,
  `munskankarna_rating`, `systembolaget_product_number`,
  `systembolaget_description`. Översätt inte dessa till påhittade engelska
  motsvarigheter ("association_review" etc.) - det är fel typ av
  konsekvens; ett egennamn ska vara igenkännbart, inte översatt.
- **Språket i koden är engelska, rakt igenom - inte bara i domänlagret
  (byggt 2026-07-23, WINE-4).** Gäller `domain/`, `application/`,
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
  mellanslag i några rader). **Gäller sedan WINE-50/[ADR 0022](docs/adr/0022-own-rating-freetext.md)
  bara `munskankarnaRating`** (Munskänkarnas egen bedömning av vinet) -
  `Wine.ownRating` (det egna, personliga betyget) är i stället ren
  fritext (`String`, ingen `CHECK`-constraint), se nästa punkt.
- **`Wine.ownRating` är fri text ([ADR 0022](docs/adr/0022-own-rating-freetext.md)),
  `munskankarnaRating` är OFÖRÄNDRAT en sluten `Rating`-skala.** En användare kan i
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
  `schema.sql` för nya databaser) konverterar redan lagrade korta
  konstantnamn (`"R16"`) till sina fulla etiketter och släpper
  CHECK-constrainten INNAN kolumnen breddas - `own_rating` ingår inte i
  `search_vector`-uttrycket, verifierat explicit (inte antaget) innan
  migreringen skrevs, så den kända "cannot alter type of a column used
  by a generated column"-fällan (se Kända fällor) gäller inte här.
- **`WineService` har en enda `save`-metod**, inte separata
  `addWine`/`updateWine` - ingen skillnad i validering/sidoeffekter
  mellan att skapa och uppdatera.
- **`name` och `quantity` är de enda obligatoriska fälten** (`name`
  sedan [ADR 0005](docs/adr/0005-only-name-required.md), `quantity`
  återigen obligatoriskt sedan [ADR 0016](docs/adr/0016-quantity-also-mandatory.md),
  som ersätter 0005:s ursprungliga "bara namn"-regel för just det
  fältet). `Wine.quantity` är primitiv `int` (standardvärde 1 i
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
  region, underregion, taggar, sedan WINE-56 även vinnamn - se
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
- **Chips är vanliga `<a href>`, inte htmx** - se
  [ADR 0008](docs/adr/0008-filter-chips-plain-links.md). En borttagning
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
  testmetoder. Ett null-ägarargument kastar (WINE-64) - städa per ägare/testkonto,
  aldrig "alla viner".
- **Playwrights `isVisible()` är fel verktyg för `clip`-dolda element** -
  en 1x1-pixel-input räknas som synlig. Mät den renderade ytan i stället.
  `evaluate` returnerar dessutom `Integer` för hela tal och `Double`
  annars; casta via `Number`.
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
- **UI-testfälla att komma ihåg:** `WineListResponsiveIT`/
  `ImportExportFlowIT` klickar länkar där de faktiskt sitter i UI:t.
  Flyttas en länk till en annan sida (som export gjorde i WINE-37) går
  testet i timeout, inte ett tydligt "hittade inte elementet" - och
  Surefire-sviten ensam avslöjar det INTE. Kör `mvn verify`, inte bara
  `mvn test`, efter varje ändring av navigationen.
- **Bilder lagras direkt i `wines`-tabellen** (`image` bytea +
  `image_mime_type`) - se [ADR 0004](docs/adr/0004-images-in-bytea.md).
  `image_mime_type` sätts från `MultipartFile.getContentType()` vid
  uppladdning och används oförändrat som `Content-Type` vid visning.
  Vinlistan bäddar aldrig in bilddata i HTML-fragmentet - `<img>` pekar
  mot `GET /wines/{id}/bild`.
- **`Wine` har 24 fält, byggs alltid via `Wine.builder()...build()`**
  (eller `.toBuilder()...build()` för ändringar) - se
  [ADR 0003](docs/adr/0003-wine-builder-pattern.md). Samma mall/sida
  (`vin-formular.html`) för tillägg och redigering; `POST /wines` och
  `POST /wines/{id}/redigera` delar en privat
  `tillämpaFormulärfält(...)`-metod i `WineController`.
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
- **Navigationen:** hamburgarmeny i toppraden (WINE-48, ersatte en
  direkt kugghjulslänk) → `/installningar` (som i sin tur samlar import
  `/import`, export `/export` och Logga ut) och `/chatt`. Import/export
  ligger alltså INTE längre som knappar på vinlistan, och chatten är
  aldrig det heller. `fragments/topprad.html` delas av alla inloggade
  sidor (menyn när `tillbakaLank` är null, annars tillbaka-pil) - ett
  `<details>/<summary>`-par utan egen JS, samma no-JS-mönster som
  filterpanelen och mobilkortens "Detaljer". Ingen "stäng vid klick
  utanför"-logik - en meny-navigering stänger den ändå indirekt.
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
- **Vinlistan har två skilda tomma lägen**, styrda av `totalCount`
  (ofiltrerad): tom källare (inbjudan att lägga till/importera, och
  verktygsraden döljs HELT) kontra sökning utan träffar (verktygsraden
  måste vara kvar, annars går filtret inte att ta bort). Verktygsraden
  ligger utanför htmx-fragmentet, så den dyker upp/försvinner först vid
  nästa hela sidladdning - medvetet.
- **Två CSS-fällor som båda kostat tid i vinlistans mobilvy:** (1)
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
  mail innan inloggning - sedan WINE-59, se nästa avsnitt). Varje användares vinlista är helt privat (`owner_id` på
  `wines`, `NOT NULL`) - ingen delning. Det finns en enda adminroll (WINE-61, ADR 0025) - se
  "Flera användare - nuläge". De tidigare
  hårdkodade `admin`/`readonly`-kontona och `WINECELLAR_ADMIN_PASSWORD`
  är helt borttagna.
- `UserDetailsService` läser bara från `UserRepository` (databasen).
  `authorizeHttpRequests` är `.requestMatchers("/registrera").
  permitAll()` + `.requestMatchers("/admin/**").hasRole("ADMIN")` +
  `.anyRequest().authenticated()` - `/admin/**` är den enda rollspärrade
  delen (en enda adminroll, ADR 0025); övriga rutter kräver bara inloggning.
- **CSRF är påslaget.** `thymeleaf-extras-springsecurity6` injicerar
  automatiskt CSRF-token i varje `th:action`-formulär; `vinkallare.html`
  har en `htmx:configRequest`-lyssnare som lägger till CSRF-headern på
  htmx-anrop (`hx-delete`), läst från två `<meta>`-taggar i `<head>`.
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
- **"Håll mig inloggad" (WINE-40, se ADR 0020)** - en kryssruta i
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

Se [ADR 0026](docs/adr/0026-email-username-verification-and-password-reset.md)
(WINE-59). Användarnamnet är en e-postadress; kontot är overifierat tills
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
- **Mailtak, honeypot och städning (WINE-65, se [ADR 0027](docs/adr/0027-mail-abuse-protection.md) och [ADR 0028](docs/adr/0028-stale-unverified-account-cleanup.md)).** `MailBudget`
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
för arkitekturen (WINE-48). Egen konversationsdomän + egen LLM-port,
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
  fällor) tillämpad direkt från början, eftersom fällan redan var känd.
  Verifierad automatiskt av `chatt-persistens.feature` mot en riktig
  Postgres (Testcontainers), inte bara antagen.
- **Navigationsentry: hamburgarmenyn i toppraden** (ersatte den tidigare
  direkta kugghjulslänken till Inställningar, se "Designsystem och
  navigation" nedan), inte en egen knapp på vinlistan.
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

## Flera användare - nuläge

**Senaste login (WINE-62).** `User.lastLoginAt` = `users.last_login_at`
(nullable i `UserEntity`, NOT NULL DEFAULT now() i `schema.sql` efter backfill;
fristående `db/migrations/2026-10-08-add-user-last-login-at.sql`).
- Sätts av `LastLoginRecorder` (`web`) på `InteractiveAuthenticationSuccessEvent`:
  publiceras vid formulär- OCH remember-me-inloggning, INTE vid registreringen
  (där sätts värdet till `createdAt` i `RegistrationService`; sedan WINE-59 loggas
  man inte in direkt efter registrering).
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

**Auditlogg (WINE-60, se [ADR 0032](docs/adr/0032-audit-log.md)).** Tabell `audit_events`, domänobjekt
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

**Admin (WINE-61, se [ADR 0025](docs/adr/0025-admin-role-and-user-deletion.md)).**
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
tar INTE null (kastar) - ett null hade raderat allas data. Sedan WINE-64
gäller det ALLA owner-metoder i `WineRepository`/`ConversationRepository`
(både in-memory- och JPA-adaptrarna): den gamla WINE-13-konventionen "null =
oscopeat = alla användares data" är borttagen, ett null-owner kastar
`NullPointerException`. Tester måste ha en riktig ägare (`StepSupport.OWNER`
i in-memory-scenarier) och städar per ägare - det finns medvetet ingen
oscopead väg på produktionsporten.
En admin kan inte radera sig själv (servern ignorerar det; knappen visas
inte), men kan radera en annan admin - "minst en admin finns alltid"
garanteras INTE (ömsesidig radering kan ge noll admins; återställ med
manuell SQL `UPDATE users SET is_admin = true ...`).
**`CurrentUser` är FAIL-CLOSED:** `owner`/`find` kastar
`AuthenticationCredentialsNotFoundException` (-> 302 till /login) om
användaren inte finns i databasen, i stället för det gamla `.orElse(null)`.
Före WINE-64 betydde ett null-ägarargument "oscopeat" (ALLA användares
viner) i service-/repositorylagret, så en tyst null från `CurrentUser` var
ett dataläckage; nu kastar repositoryna i stället (djupförsvar), men nya
anropsplatser får aldrig själva falla tillbaka på null.
Settings-POST-vägarna använder numera `CurrentUser.find` (fail-closed, WINE-63; `FailClosedRoutesTest`), och `WineController.interpretLabel` slår upp användaren FÖRE det betalda LLM-anropet. Regel: ingen extern tjänst eller skrivning före första `CurrentUser`-uppslaget.
Controller-tester som loggar in med `user(...)` utan riktig användarpost
måste därför stubba `userRepository.findByUsername` (se
`defaultUserForAnyPrincipal` i `WineControllerTest`). **Fällor:** (1) `new User(...)` har nu nio komponenter (sist `emailVerified`, WINE-59; `lastLoginAt` WINE-62) - varje kod
som kopierar en användare måste bära vidare `admin` och `emailVerified`, annars
degraderas kontot tyst vid nästa sparning. Använd `user.withAdmin(..)`/`withHashedPassword(..)`/
`withEmailVerified(..)`/m.fl. i stället för en ny konstruktor. Någon åttaargumentig
"verifierad"-konstruktor finns inte (borttagen i granskningen); tester använder
`support/TestUsers.verifiedUser(...)`. (2) Rättigheter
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

**`User.ownRatingFromScale` (WINE-50, se [ADR 0022](docs/adr/0022-own-rating-freetext.md))**
styr om `vin-formular.html`
erbjuder "Eget betyg" som ett fritextfält (default, avmarkerad, för både
nya och redan existerande konton) eller en dropdown med munskänkarnas 29
etiketter - redigerbart i Inställningar (`SettingsController`/
`installningar.html`, `POST /installningar/eget-betyg-skala`). Samma
NULLABLE-i-Java/NOT NULL-i-SQL-mönster som `defaultMinQuantityFilter`
ovan (kolumnen `users.own_rating_from_scale` skärps till NOT NULL
DEFAULT false i `schema.sql`). Se "Domänmodell - nuläge" ovan för varför
inställningen bara styr FORMULÄRET, inte vad som faktiskt sparas.

Den fulla migreringsresan (Fas 1, WINE-9 till WINE-18: datamodell,
formulärinloggning, registrering, scopead vinlista, borttagning av
ADMIN/READONLY, produktionsmigrering av ~30 befintliga viner) finns i
`docs/devlog.md` - flera produktionsdeployer kraschade under vägen på
grund av Hibernate `ddl-auto: update`-begränsningar, se Kända fällor
nedan för den generella lärdomen.

## Excel-import/export - nuläge

Se [ADR 0014](docs/adr/0014-web-based-excel-import-export.md) och
README:s "Import och export av Excel-data" för kommandon/kolumnlayout.
Webbaserad (Fas 2), inte längre ett fristående CLI-verktyg - det gamla
`tools/import-excel/`-verktyget (se
[ADR 0010](docs/adr/0010-excel-tool-standalone-module.md), Superseded)
är borttaget. `WineRowParser`/`WineRowWriter`/`ImageMatcher` lever kvar
i `infrastructure/excel/`.

- **"Eget betyg" (kolumn O) är sedan WINE-50/[ADR 0022](docs/adr/0022-own-rating-freetext.md)
  fri text** - läses/skrivs
  rakt av, utan validering mot de 29 kända etiketterna. "Munskänkarnas
  betyg" (kolumn S) är oförändrat validerat mot dem (`Rating.fromLabel`,
  kastar ett tydligt fel annars).
- **Taggar (kolumn L, WINE-51)** läses/skrivs som en kommaseparerad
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
  (sparar faktiskt, enligt vald dubblettstrategi per dubbletttyp).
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
- "Bild"-kolumnen i själva `.xlsx`-filen finns inte längre (borttagen i
  WINE-32, se [ADR 0011](docs/adr/0011-excel-image-roundtrip-dual-mechanism.md),
  Deprecated) - all bildhantering går via `/export/bilder.zip`/
  mappuppladdningen, inte via kalkylbladet.

## Kända fällor att vara uppmärksam på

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
  som interfolieras med den andra klassens hook (se `docs/devlog.md`,
  WINE-15, för det konkreta tredelade exemplet: viner → users → nytt
  testkonto).
- `junit-platform-suite-engine` måste vara ett explicit beroende, inte bara
  `junit-platform-suite`.
- **Mockito + nya JDK-versioner**: ger `@MockitoBean` "Byte Buddy could not
  instrument all classes" lokalt, lås tillfälligt `mockito.version`/
  `byte-buddy.version` till nyare än Spring Boots BOM. Sedan Spring Boot 4.1.4
  (WINE-70) finns inga sådana låsningar kvar - BOM:ens versioner räcker.
- **Spring Boot 4 (WINE-70) - fällor att minnas:** (1) Testcontainers 2 behöver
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
  `min-height: 0` på containern räcker INTE (verifierat, kvarstod
  oförändrat). Den robusta lösningen är att ta bilden helt ur
  dokumentflödet (`position: absolute; inset: 0` på en `position:
  relative`-container) - absolutpositionerade element kan aldrig bidra
  till en förälders/grid-radens automatiska storleksberäkning.
  **Testmetod värd att komma ihåg om den här CSS:en någonsin rörs
  igen:** verifiera alltid med BÅDE en ovanligt smal/hög testbild OCH
  ett vin med minimal text samtidigt - varken "Ingen bild"-
  platshållaren eller en "typisk" bild/textkombination avslöjar buggen.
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
