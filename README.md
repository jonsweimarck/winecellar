# Minovino

Webbapp för att hålla reda på en vinsamling - ersätter en Excel-fil
(`Vinlista.xlsx`, en rad per vin). Läs- och skrivbar från både dator och
mobil, deployad på Clever Cloud.

Appen heter Minovino. Repot, projektet, Java-paketen och de tekniska
namnen (t.ex. miljövariablerna `WINECELLAR_*`) heter fortfarande
`winecellar`.

Utvecklas med Claude Code, Specification by Example och CI/CD. Se
`docs/adr/` för arkitektur- och designbesluten och varför de togs - den
här filen beskriver bara nuläget.

## Arkitektur

Hexagonal lagerindelning:

```
domain/          Rena domänobjekt (Wine, WineType, Rating), inga ramverksberoenden
application/     Use cases och portar (WineService, WineRepository)
infrastructure/  In-memory-testdubblett + JPA/Postgres-adapter (JpaWineRepository),
                 Excel-läsning/skrivning (infrastructure/excel/)
web/             Controller + Thymeleaf/htmx
```

Domänlagret är tunt - inga affärsregler att skydda, se
[ADR 0001](docs/adr/0001-thin-domain-layer.md). `WineService` har en
enda `save`-metod för både tillägg och redigering.

`Wine` har 26 fält och byggs alltid via `Wine.builder()...build()`
(eller `vin.toBuilder()...build()` för ändringar), aldrig via en
positionell konstruktor - se [ADR 0003](docs/adr/0003-wine-builder-pattern.md).

Alla fält är redigerbara via en egen sida (`vin-formular.html`), delad
mellan tillägg (`GET/POST /wines/nytt`) och redigering (`GET/POST
/wines/{id}/redigera`) - samma mall, formuläret postar `multipart/
form-data` med en valfri bildfil. Startsidan (`/`) visar bara listan.
Går ett värde inte att spara (för lång text, för stort tal, inget tal eller ogiltigt datum) visas
formuläret igen med ett fel per fält och allt ifyllt kvar, utom en vald bildfil som får väljas om.
Inget sparas. Inköpsdatumet måste vara 1900-01-01 eller senare. Fritextfälten (region, underregion, druvor, inköpsanledning, tasting notes, eget betyg,
Systembolagets beskrivning, Munskänkarnas bedömning, annan referens) rymmer högst 32 767 tecken,
ett vin har högst 100 taggar på högst 255 tecken var, och alla taggar
tillsammans högst 32 767 - det som ryms i en Excel-cell, räknat
som Excel räknar (en emoji är två). NUL-tecken tas bort utan besked.

Vid tillägg går det att fotografera en etikett i stället för att skriva
in fälten för hand - `POST /wines/tolka-etikett` skickar bilden till
Anthropics API och renderar om samma formulär, förifyllt med det som
kunde läsas/härledas (namn, producent, årgång, land, region), synligt
markerat tills fältet redigeras. Se
[ADR 0012](docs/adr/0012-label-scanning-llm-integration.md).

## Datamodell

Tabell `wines`:

| Kolumn | Typ | Kommentar |
|---|---|---|
| id | `bigserial` PK | |
| owner_id | `bigint` FK → `users.id`, **NOT NULL** | Se "Flera användare" nedan |
| wine_type | `varchar(255)` + `CHECK`, nullable | Enum: RED, WHITE, ROSE, ORANGE, SPARKLING, FORTIFIED |
| country | `varchar(255)`, nullable | |
| region | `text`, nullable | |
| subregion | `text`, nullable | |
| grapes | `text`, nullable | Fritext |
| producer | `varchar(255)`, nullable | |
| name | `varchar(255)`, nullable | Ett av de två obligatoriska fälten (kravet ställs av appen, inte av databasen) |
| vintage | `integer`, nullable | `Integer` i Java |
| image | `bytea`, nullable | Vinetikett |
| image_mime_type | `varchar(255)`, nullable | T.ex. `image/jpeg` |
| purchase_date | `date`, nullable | |
| price | `numeric(10,2)`, nullable | |
| quantity | `integer`, **NOT NULL** | `int` i Java, se [ADR 0016](docs/adr/0016-quantity-also-mandatory.md) |
| purchase_reason | `text`, nullable | |
| tasting_notes | `text`, nullable | |
| own_rating | `text`, nullable | Fri text, se "Domänmodell" nedan |
| systembolaget_product_number | `varchar(255)`, nullable | |
| systembolaget_description | `text`, nullable | |
| munskankarna_review | `text`, nullable | Egennamn (Munskänkarna) |
| munskankarna_rating | `varchar(255)` + `CHECK`, nullable | 29 fasta värden, se `Rating` |
| vivino_rating | `numeric(2,1)`, nullable | |
| other_reference | `text`, nullable | |
| location | `varchar(255)`, nullable | Fritext (Låda 1, Öppen, etc.) |
| search_vector | `tsvector`, triggerunderhållen | Se "Filtrering, sökning och sortering" |
| created_at, updated_at | `timestamptz` | Inte byggda ännu |

Ett vin kan dessutom ha valfritt antal taggar, lagrade i en egen
junction-tabell `wine_tags` (`wine_id` FK → `wines.id`, `tag` text) -
ingen separat uppslagstabell för taggarna själva, samma fri text-princip
som `location`/`grapes`. Se "Taggar" nedan.

Namngivningsprincip: engelska för kolumner/tabeller, men svenska
egennamn som syftar på svenska institutioner behåller sitt svenska namn
(`munskankarna_review`, `systembolaget_*`).

`munskankarna_rating` (Munskänkarnas egen bedömning av vinet) är
begränsad till exakt 29 fasta värden.
`Rating` (`domain/Rating.java`) har korta konstantnamn (`R16`, `R14_5`)
med den fulla svenska etiketten som ett separat fält;
`Rating.fromLabel(text)` normaliserar mellanslag innan matchning.
`own_rating` (det egna, personliga betyget) är ren fritext, se
[ADR 0022](docs/adr/0022-own-rating-freetext.md) - en
användare kan i Inställningar välja att fylla i fältet via en dropdown
med samma 29 etiketter i stället för att skriva fritt, men det som
sparas är alltid bara textsträngen, aldrig en `Rating`-referens.

Se [ADR 0004](docs/adr/0004-images-in-bytea.md) för varför bilder
lagras i `bytea` och [ADR 0016](docs/adr/0016-quantity-also-mandatory.md)
för varför `name` och `quantity` är de enda obligatoriska fälten.

### Flera användare

Tabell `users` (`id`, `username` unik, `password_hash`, `created_at`,
`default_min_quantity_filter`) - varje `wines`-rad har exakt en ägare
(`owner_id`), och en inloggad användare ser och kan bara ändra sin egen
lista. Se [ADR 0013](docs/adr/0013-multi-user-accounts.md).
`default_min_quantity_filter` (default 1) är vinlistans sparade "Antal
flaskor minst"-standardval, satt i Inställningar - se "Filtrering,
sökning och sortering" nedan. `own_rating_from_scale` (boolean, NOT NULL,
default false) styr om "Eget betyg" väljs ur munskänkarnas skala eller skrivs
fritt, satt i Inställningar. `is_admin` (boolean, NOT NULL, default
false) markerar en admin - se "Admin" under Säkerhet. `last_login_at`
(`timestamptz`, NOT NULL) är senaste lyckade inloggning (formulär eller
"håll mig inloggad"; sätts till `created_at` vid registrering) - visas på
adminsidan. `email_verified` (boolean, NOT NULL, default false) är om
användarnamnet (en e-postadress) verifierats via mail - ett overifierat
konto kan inte logga in. Tabell `user_tokens` (`user_id`,
`purpose` [verifiering/återställning], `token_hash` unik, `expires_at`) håller
engångstokens för verifierings- och återställningslänkar - bara hashen lagras.
Se [ADR 0026](docs/adr/0026-email-username-verification-and-password-reset.md).

### Auditlogg

Tabellen `audit_events` (`username`, `action`, `details`, `outcome`, `occurred_at`) loggar vad användarna
gjort, se "Admin" under Säkerhet och [ADR 0032](docs/adr/0032-audit-log.md). Ingen FK mot `users`.

### Chattkonversationer

Tabellerna `conversations` (`id`, `owner_id` FK → `users.id` **NOT
NULL**, `title`, `created_at`) och `chat_messages` (`id`,
`conversation_id` FK → `conversations.id` **NOT NULL**, `role`
[`USER`/`ASSISTANT`], `content`, `created_at`) - se "Chatta om
vinsamlingen" nedan och [ADR 0021](docs/adr/0021-wine-chat-conversational-llm-integration.md).

## Vinlistan

Startsidan visar en överblick per vin: bild, namn, typ, producent,
land, region, underregion, druvor, årgång, flaskor, eget betyg,
Munskänkarnas betyg, Vivino-betyg och eventuella taggar. Övriga fält
(plats, inköpsdatum, pris, inköpsanledning, tasting notes,
Systembolagets produktnummer/beskrivning, Munskänkarnas bedömning,
annan referens) visas infällt under en "Detaljer"-sektion på mobil - på
desktop visas alla fält direkt utan infällning.

Layouten växlar mellan en bred fyrkolumnslayout (desktop, >960px) och
en smal kortlayout med infälld Detaljer (mobil, ≤960px) via en CSS
media query, verifierat av `WineListResponsiveIT` (Playwright) - se
[ADR 0002](docs/adr/0002-responsive-list-dual-layout.md).

### Taggar

Ett vin kan ha valfritt antal fria taggar (t.ex. "Favorit", "Vardag"),
lagda till/borttagna på vinets sida för tillägg/redigering -
ett textfält med en "Ny tagg"-knapp, tillagda taggar visas som
borttagningsbara chips under fältet, i samma stil som filterchipsen i
verktygsraden (se nedan). Fältet har autocomplete mot den inloggade
användarens egna, redan använda taggar (en egen, enkel JS-dropdown). Förslagen dyker upp först när man börjat skriva något som
matchar en befintlig tagg (ett tomt fält visar alltså ingen lista), och
listan begränsas till det utrymme som faktiskt finns kvar ovanför/nedanför
fältet - den scrollar internt i stället för att sticka ut utanför
skärmkanten eller hamna under ett mobilt tangentbord.
Taggarna visas som chips direkt på vinlistans kort (både
bred och smal vy) och kan användas som ett eget filter i verktygsraden
(se nedan) - ingen separat uppslagstabell, taggar är fri text precis som
`location`/`grapes`.

### Filtrering, sökning och sortering

Verktygsraden ovanför listan har:

- Ett sökfält (fritextsökning över namn, producent, druvor, tasting
  notes, Systembolagets beskrivning och Munskänkarnas bedömning),
  Postgres-driven med böjningsform-medvetenhet - se
  [ADR 0007](docs/adr/0007-fulltext-search-tsvector.md).
- Sorteringskontroller (fält + riktning) för Namn, Producent, Land,
  Årgång, Antal flaskor, Pris, Inköpsdatum, Eget betyg, Munskänkarnas
  betyg och Vivino-betyg. Viner utan värde för det sorterade fältet
  hamnar alltid sist, oavsett riktning.
- En hopfällbar filterpanel med vintyp (sex kryssrutor), ett
  "Antal flaskor minst"-fält, ursprung (land→region→underregion,
  nästlade kryssrutor) och en flat lista med kryssrutor för taggar
  (döljs helt om ingen tagg finns ännu). Facetter kombineras med OCH
  sinsemellan, ELLER inom en facett - ett vin med minst en av de valda
  taggarna matchar taggfacetten. Panelen fälls automatiskt ut runt
  redan valda filter.
- Chips som visar varje aktivt filter-/sökvärde, med en
  borttagningslänk per chip - se
  [ADR 0008](docs/adr/0008-filter-chips-plain-links.md).

"Antal flaskor minst" är ett tröskelvärde, inte en på/av-facett - ett
vin visas om dess antal är STÖRRE ÄN ELLER LIKA MED värdet, så 0 visar
även utdruckna viner (ingen begränsning alls). Standardvärdet (default
1 för ett nytt konto, döljer alltså utdruckna viner utan att kräva ett
negativt värde för att se dem igen - sätt filtret till 0 för det)
sparas per användare i Inställningar och används av `GET /` när
requesten inte har en explicit `minQuantity`-queryparameter - en
explicit parameter (bokmärke, delad länk, eller ett ändrat värde i
filterpanelen för den aktuella sessionen) åsidosätter alltid det
sparade valet, samma princip som `sort`/`direction`.

Vald sortering/filtrering/sökning hamnar i URL:en
(`?search=...&sort=...&direction=...&wineType=...&tag=...&minQuantity=...`) -
bokmärkbart och delbart. Orkestreringen ligger i
`WineService.search(SearchCriteria)`, inte i controllern - se
[ADR 0006](docs/adr/0006-search-orchestration-in-application-layer.md).
En `name`-queryparameter (upprepningsbar, en per vin) filtrerar dessutom
på en EXAKT uppsättning vinnamn - ingen egen kontroll i filterpanelen,
bara nåbar via en delad länk, se AI-chattens vinnamnslänkar
([ADR 0024](docs/adr/0024-chat-wine-mention-links.md)) nedan.

En vald filtrering/sökning/sortering minns sig dessutom kvar för hela
webbläsarsessionen (se [ADR 0023](docs/adr/0023-session-scoped-filter-memory.md))
- en navigering till en annan sida (Inställningar, redigera ett vin,
...) och tillbaka till startsidan visar samma filtrering igen, i
stället för att nollställas. En explicit queryparameter (bokmärke,
delad länk, ett ändrat val i verktygsraden) åsidosätter alltid det
ihågkomna värdet och blir själv det nya ihågkomna värdet. Minnet är
sessionsbundet, inte kontobundet som `minQuantity`s sparade
standardvärde - en ny inloggning startar alltid om från vanliga
standardvärden. Länkarna "Rensa filter"/"Rensa sökning och filter"
tömmer minnet helt.

## Chatta om vinsamlingen

En inloggad användare kan chatta fritt med en AI-assistent (samma
Anthropic-integration som etikettskanningen) om hela sin vinsamling -
`/chatt`, nås via hamburgarmenyn i toppraden. Se
[ADR 0021](docs/adr/0021-wine-chat-conversational-llm-integration.md)
för de arkitektoniska besluten.

- **Fri fråga, hela samlingen** - assistenten resonerar kring ALLA
  användarens viner (inte bara det som råkar vara filtrerat/synligt),
  hämtat färskt vid varje meddelande. Den är strikt läsande - kan
  aldrig ändra vindata, varken direkt eller via ett bekräftelsesteg.
- **Flera separata konversationer**, sparade i databasen med full
  historik - att skicka ett meddelande skickar alltid med hela
  konversationen hittills, eftersom den externa tjänsten är stateless
  mellan anrop. En konversations titel autogenereras från dess första
  meddelande.
- **Fasta gränser per användare**, satta via miljövariabler -
  `WINECELLAR_CHAT_MAX_CONVERSATIONS` (default 20) och
  `WINECELLAR_CHAT_MAX_MESSAGES_PER_CONVERSATION` (default 40). En nådd
  gräns blockerar med ett tydligt felmeddelande - inget trimmas bort
  automatiskt. Användaren kan radera en egen konversation (samma
  `<dialog>`-bekräftelse som "Radera vinet", se Vinlistan ovan).
- **Vinnamn som nämns i assistentens svar länkar direkt till vinlistan**
  (se [ADR 0024](docs/adr/0024-chat-wine-mention-links.md)) - varje
  förekomst av ett av användarens egna, faktiska vinnamn blir en länk
  till en sökning på just det vinet, och svaret avslutas med en
  samlingslänk som visar exakt de vin som nämndes, om minst ett gjorde
  det. Matchningen är exakt (skiftlägesokänslig), inte en gissning.
- Kräver `WINECELLAR_ANTHROPIC_API_KEY` (se Säkerhet nedan) - utan den
  svarar assistenten alltid med ett standardmeddelande om att den inte
  kunde svara, istället för att krascha.

## Säkerhet

Hela appen kräver inloggning - formulärbaserad, med session, se
[ADR 0013](docs/adr/0013-multi-user-accounts.md). Vem som helst
kan registrera ett eget konto på `/registrera` (med en e-postadress som
användarnamn, se "E-post, verifiering och glömt lösenord" nedan) - varje konto får en
helt privat, egen vinlista, ingen delning och ingen rollindelning för vanliga användare - det finns
bara en enda adminroll, se "Admin" nedan.

CSRF är påslaget (htmx-formulären skickar token via en
`htmx:configRequest`-lyssnare, se `vinkallare.html`).

### E-post, verifiering och glömt lösenord

Användarnamnet är en e-postadress (valideras löst: lokal del, @ och en
domän med punkt; sparas i gemener, unikt oavsett versaler). Ett nytt konto
är overifierat och kan inte logga in förrän användaren öppnat länken i
verifieringsmailet (giltig 24 timmar, engångsbruk; en ny länk kan begäras på
`/verifiera/ny`). Registreringen frågar bara efter e-postadressen: ett nytt konto får
ett oanvändbart platshållarlösenord, och användaren väljer sitt riktiga lösenord (med
bekräftelse) på sidan som verifieringslänken öppnar - först då aktiveras kontot, och
hen skickas till inloggningen. Ingen som bara känner till en adress kan alltså ta över
ett konto; bara brevlådans ägare kan välja lösenord. En ny registrering av en ännu
overifierad adress är samma sak som att begära en ny länk (den gamla ersätts). Inloggningssidans "Glömt ditt lösenord?" leder till
`/glomt-losenord`: en återställningslänk (giltig 1 timme, engångsbruk, en ny
begäran ogiltigförklarar tidigare) mailas bara till ett verifierat konto, men
svaret är alltid detsamma ("Om adressen finns har ett mail skickats"), och
antalet mail per adress är begränsat (3 per timme, i minnet). Ett
lösenordsbyte avslutar användarens övriga sessioner. Se
[ADR 0026](docs/adr/0026-email-username-verification-and-password-reset.md).

Mail skickas via SMTP, konfigurerat med miljövariabler. Utan
`WINECELLAR_MAIL_HOST` startar appen ändå men skickar inget mail (en logg-adapter
tar emot dem) - lokalt: sätt `WINECELLAR_MAIL_LOG_CONTENT=true` för att se mailets
innehåll, inklusive länken, i loggen (gör aldrig det i produktion).

| Variabel | Betydelse | Default |
|---|---|---|
| `WINECELLAR_BASE_URL` | Appens publika HTTPS-adress, byggs in i länkarna i mailen | `http://localhost:8080` |
| `WINECELLAR_MAIL_HOST` | SMTP-server (tom = inget mail skickas) | tom |
| `WINECELLAR_MAIL_PORT` | SMTP-port | `587` |
| `WINECELLAR_MAIL_USERNAME` / `WINECELLAR_MAIL_PASSWORD` | SMTP-inloggning (hoppas över om användarnamn är tomt) | tom |
| `WINECELLAR_MAIL_FROM` | Avsändaradress | `no-reply@localhost` |
| `WINECELLAR_MAIL_STARTTLS` | STARTTLS på/av. På betyder att STARTTLS också KRÄVS (ingen tyst nedgradering till klartext). Implicit TLS (port 465) stöds inte. Ett lokalt SMTP-relä utan STARTTLS (t.ex. MailHog) kräver `false` | `true` |
| `WINECELLAR_MAIL_LOG_CONTENT` | Logga mailets innehåll när SMTP saknas (bara lokalt) | `false` |
| `WINECELLAR_MAIL_MAX_PER_HOUR` | Tak för utgående mail per timme (registrering och ny länk gemensamt) | `30` |
| `WINECELLAR_MAIL_MAX_PER_DAY` | Tak för utgående mail per dygn (registrering och ny länk gemensamt) | `150` |
| `WINECELLAR_MAIL_RESET_MAX_PER_HOUR` / `_PER_DAY` | Egen, separat budget för "glömt lösenord" (kan inte svältas av registreringstaket) | `10` / `50` |

**Att sätta i Clever Cloud:** `WINECELLAR_BASE_URL`, `WINECELLAR_MAIL_HOST`,
`WINECELLAR_MAIL_PORT`, `WINECELLAR_MAIL_USERNAME`, `WINECELLAR_MAIL_PASSWORD` och
`WINECELLAR_MAIL_FROM` (avsändaradressen måste vara godkänd hos SMTP-leverantören).
**Skydd mot massregistrering:** `WINECELLAR_MAIL_MAX_PER_*`-taken gäller registrering och ny
länk gemensamt; "glömt lösenord" har en egen, separat budget (`WINECELLAR_MAIL_RESET_MAX_PER_*`). Båda räknas i minnet. Är taket
nått skapas inget konto och inget mail skickas, men svaret är detsamma som vid en vanlig
registrering. Registreringsformuläret har dessutom ett dolt honeypot-fält. En lyckad inloggning
städar bort utgångna länkar och overifierade konton äldre än sju dagar. SMTP-anslutningen kräver
STARTTLS när `WINECELLAR_MAIL_STARTTLS` är på.

### Admin

En användare kan vara admin (`users.is_admin`, se
[ADR 0025](docs/adr/0025-admin-role-and-user-deletion.md)). Nya konton är
aldrig admin - det
första admin-kontot sätts manuellt i databasen:

```sql
UPDATE users SET is_admin = true WHERE username = '<användarnamn>';
```

En admin får menyvalet "Admin" i hamburgarmenyn (efter nästa inloggning)
som leder till `/admin`: en lista över alla användarnamn med knapparna
"Gör till admin" och "Radera". Radering tar bort användaren och alla
hens viner (med taggar), konversationer och meddelanden, efter en
bekräftelse i en dialog; en admin kan inte radera sig själv. En raderad
användares pågående inloggning upphör direkt. Åtkomsten kontrolleras
server-side (`/admin/**` kräver rollen admin), inte bara genom att dölja
knappar.

Adminlistan visar också när varje konto skapades och när det senast loggade
in (`users.last_login_at`), i formatet `yyyy-MM-dd HH:mm` i **UTC**
(inte svensk tid; kolumnetiketterna säger "(UTC)"), utan sekunder.

#### Auditlogg

Från adminsidan nås `/admin/logg` med vad användarna gjort, nyast först, 100 rader per sida och filtrerbar på
användarnamn (delsträng, oavsett versaler). Tiden visas i UTC.

| Händelse | När | Mer info |
|---|---|---|
| `LOGIN` | Lyckad inloggning, även via "håll mig inloggad" | - |
| `SEARCH` | Ett nytt, inte tomt filter skickas in (sortering och visning räknas inte) | Filtersträngen, t.ex. `search=barolo&wineType=RED` |
| `CREATE_WINE` | Vin tillagt, även varje importerat vin | Vinets namn |
| `UPDATE_WINE` | Vin ändrat, även ökat antal från dubblettvarningen | Vinets namn |
| `DELETE_WINE` | Vin raderat | Vinets namn |
| `PHOTO_WINE` | Etikett fotograferad (utfallet kan vara `FAILURE`) | - |

I övrigt loggas bara genomförda handlingar. Raderna finns kvar när en användare raderas, och gallras inte.

### Håll mig inloggad och API-nyckeln

Inloggningssidan har en "håll mig inloggad"-kryssruta (hash-baserad
remember-me, se [ADR 0020](docs/adr/0020-remember-me-hash-based.md)) -
signeringsnyckeln sätts via `WINECELLAR_REMEMBER_ME_KEY` i produktion
(ofarlig lokal default annars).

Etikettskanningen (se Vinlistan ovan) kräver `WINECELLAR_ANTHROPIC_API_KEY`
- utan den startar appen ändå (tom lokal default), men skanningsanropet
misslyckas. `WINECELLAR_ANTHROPIC_MODEL` är valfri (default
`claude-sonnet-5`).

## Köra lokalt

Kräver en riktig Postgres (se `application.yml`):

```
docker compose up -d
mvn spring-boot:run
```

Öppna http://localhost:8080 - formuläret postar via htmx utan
sidladdning. Databasen är tom från början; lägg till det första vinet
via formuläret.

## Köra tester

```
mvn verify
```

Kör enhetstester/webblagertester (JUnit 5 + AssertJ + MockMvc, via
Surefire) och acceptanstester (Cucumber, via `CucumberIT`, Failsafe).
IT-klasserna delar en enda Postgres-container, startad via Testcontainers
(`support/SharedPostgres`) - kräver en körande Docker-daemon oavsett om
docker-compose-databasen ovan är igång.

Playwright kräver att webbläsarbinärerna är installerade lokalt (och
som ett steg i CI innan `mvn verify`):

```
mvn org.codehaus.mojo:exec-maven-plugin:3.1.0:java -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.classpathScope=test -Dexec.args="install"
```

### Bygget i GitHub Actions

`.github/workflows/build.yml` kör `mvn verify` på varje pull request mot
`master` och på varje push till `master`. Misslyckas körningen sparas
testrapporterna som en artefakt i sju dagar. Clever Clouds deploy är
fristående från flödet.

### Statisk analys och säkerhetsanalys

Valet av verktyg står i [ADR 0030](docs/adr/0030-static-and-dependency-analysis-tools.md),
och vad som stoppar en merge i [ADR 0031](docs/adr/0031-merge-gate-for-tests-and-security-findings.md).
En skanning som inte går igenom (t.ex. om beroendena inte kan lösas upp) fäller
alltid bygget.

| Verktyg | Vad det tittar på | När | Var resultaten syns |
|---|---|---|---|
| Dependabot | Sårbarhetslarm för direkta beroenden (inte indirekta); gamla versioner i Maven, GitHub Actions och OSV-Scanners image | Larm löpande, uppdaterings-PR:er varje vecka (`.github/dependabot.yml`) | Security → Dependabot, och som PR:ar |
| CodeQL (GitHubs standardinställning) | Java- och JavaScript-koden | PR och push till `master`, samt enligt GitHubs schema | Security → Code scanning |
| OSV-Scanner | Kända sårbarheter i direkta och indirekta beroenden | PR och push till `master` (`.github/workflows/analys.yml`), samt varje måndag (`analys-veckovis.yml`) | Security → Code scanning |
| SpotBugs med FindSecBugs | Den kompilerade Java-koden | PR och push till `master` (samma fil) | Security → Code scanning |

Fliken Security kräver skrivrätt i repot. Fynd som en PR själv inför visas
även som kommentarer och en kontroll på PR:en. OSV-Scanner och SpotBugs skriver
inte ut fynden i byggloggen, eftersom repot är publikt. Secret scanning med push
protection är påslaget i repot.

Dependabots larm täcker bara de direkta beroendena; de indirekta bevakas av
OSV-Scanner. GitHub stänger av schemalagda arbetsflöden i publika repon efter 60
dagar utan aktivitet. Därför ligger veckokörningen i ett eget flöde; analyserna av
PR och push påverkas inte. Slå på det igen under fliken Actions.

#### Vad som stoppar en merge

`master` skyddas av ett ruleset i GitHub (Settings → Rules): ändringar går via PR
med gröna kontroller, utan force-push, borttagning eller möjlighet att gå förbi.
Utöver `mvn verify` stoppar följande, när PR:en själv för in det:

| Verktyg | Gräns | Var spärren sitter |
|---|---|---|
| CodeQL | Säkerhetsfynd high och critical, samt övriga larm på nivån error (GitHubs standard) | CodeQL:s resultatkontroll på PR:en |
| OSV-Scanner | Hög eller kritisk sårbarhet (CVSS 7,0+), eller känt skadligt paket (MAL-), som basens `pom.xml` inte har | Eget steg i jobbet (`.github/osv-scanner/nya-fynd.sh`) |
| SpotBugs | Nivån warning eller högre, på ändrade rader | GitHubs regel för kodskanningsresultat |

SpotBugs-undantag ligger i `spotbugs-exclude.xml`, med motivering. Bara fynd på
nivån note undantas; övriga rättas.

SpotBugs körs lokalt med

```
mvn compile spotbugs:spotbugs
```

och ger en läsbar rapport i `target/reports/spotbugs.html`. Varken
`mvn verify` eller Clever Clouds `spring-boot:run` kör analysen.

OSV-Scanner kan köras lokalt med Docker (Git Bash på Windows kräver
`MSYS_NO_PATHCONV=1` före `docker run`):

```
docker build -t osv-scanner .github/osv-scanner
docker run --rm -v "${PWD}:/src:ro" osv-scanner scan source --lockfile=/src/pom.xml
```

### Arbetsprocess

1. Gherkin-scenario tillsammans, innan kod skrivs
2. Acceptanstest (Cucumber, `*IT.java`) mot applikationslagret
3. Enhetstest i domänlagret
4. UI-test (`@WebMvcTest` + `MockMvc`) mot stubbat servicelager -
   verifierar faktiskt renderad HTML
5. `WineListResponsiveIT` (Playwright) för CSS-/responsivitetsbeteende
   som `@WebMvcTest`/MockMvc inte kan verifiera

## Import och export av Excel-data

En inloggad användare kan importera/exportera sin egen vinlista som
`.xlsx`, se [ADR 0014](docs/adr/0014-web-based-excel-import-export.md).
Koden för det (`WineRowParser`, `WineRowWriter`, `ImageMatcher`) ligger i
`infrastructure/excel/`.

Kolumnlayouten (A-V på `Vin`-fliken) är hårdkodad i `WineRowParser`.
Det finns ingen egen bild-kolumn - etikettbilder hanteras uteslutande via
`/export/bilder.zip`/mappuppladdningen, inte via själva kalkylbladet:

| Kolumn | Fält | Kolumn | Fält |
|---|---|---|---|
| A | Vintyp | M | Varför köpt |
| B | Land | N | Tasting notes |
| C | Region | O | Eget betyg |
| D | Underregion | P | Systembolagets prodnummer |
| E | Druvor | Q | Systembolagets beskrivning |
| F | Producent | R | Munskänkarnas bedömning |
| G | Namn | S | Munskänkarnas betyg |
| H | Årgång | T | Vivino |
| I | Inköpsdatum | U | Annan referens |
| J | Pris | V | Plats |
| K | Antal | | |
| L | Taggar | | |

Namn och antal flaskor är obligatoriska vid import (samma regel som
webb-UI:t, se [ADR 0016](docs/adr/0016-quantity-also-mandatory.md)) - en
rad som saknar något av de två fälten eller på annat sätt inte kan
tolkas hoppas över, utan att stoppa resten av importen.
Detsamma gäller en rad vars värde inte går att spara: text över 255 tecken i namn, producent,
land, plats eller Systembolagets produktnummer, pris från 100 000 000, Vivino-betyg från 10,
fler än 100 000 flaskor eller årgång över 9999. Samma gränser gäller vinformuläret
(`application/WineLimits`).
Samma sak för en rad med fritext eller en tagg över gränserna ovan (se Arkitektur); taggarna räknas
så som exporten skriver dem, med komma och mellanslag mellan varje.
En fil med extremt enahanda text (samma tecken upprepat tusentals gånger) kan exporteras men
avvisas vid import av biblioteket Apache POI:s skydd mot zip-bomber.
En bild vars filnamn är längre än 255 byte hoppas över.

**Inköpsdatum (kolumn I)** ska vara en cell formaterad som datum, eller tom. Allt annat hoppas
över som radfel: ett tal utan datumformat (t.ex. årtalet `2024` eller `20240315`), text (även
`2024-03-15` skrivet som text) och en datumformaterad cell vars värde inte är ett datum (t.ex.
`0`). Formatet måste visa år eller dag, så en cell formaterad som klockslag (t.ex. `tt:mm`) räknas
inte. Formatera cellen som datum i Excel och skriv in datumet igen. En formel bedöms efter sitt
beräknade värde. Inköpsdatumet måste vara 1900-01-01 eller senare, både vid import och i
vinformuläret, eftersom Excel inte kan lagra äldre datum. Ett vin som sparades med ett äldre
datum innan gränsen infördes ändras inte automatiskt: det visas som förut, men datumet måste
rättas när vinet redigeras, och en export av det går inte att importera förrän dess.

**Taggar (kolumn L)** är en kommaseparerad lista - flera taggar
skrivs `Favorit, Vardag`. En tagg som själv innehåller ett kommatecken
citeras enligt standard CSV-citering (citattecken runt taggen,
dubblerat citattecken för ett citattecken inuti taggen), t.ex.
`Present, "Fest, jul"` betyder två taggar: `Present` och `Fest, jul`.

### Export

- `GET /export/xlsx` - laddar ner den inloggade användarens egna viner
  som en `.xlsx`-fil, sorterade på namn.
- `GET /export/bilder.zip` - laddar ner en zip med etikettbilderna,
  namngivna efter vinets satta fält: `<producent>_<namn>_<årgång>`
  när alla tre finns, `<producent>_<namn>` när årgång saknas,
  `<namn>_<årgång>` när producent saknas, och bara `<namn>` när
  endast namnet är känt. Mellanslag inom producent- och vinnamn
  bevaras; endast separatorn mellan fälten är understreck. Samma
  konvention som importen matchar bilder mot.

Båda länkarna finns på exportsidan (`GET /export`), som nås via
Inställningar. Exporten är byte-exakt -
bilderna som laddas ner är identiska med det som en gång laddades upp.

### Import

`GET /import` visar ett formulär för att ladda upp en `.xlsx`-fil och,
valfritt, en bildmapp (webbläsarens mappväljare). Importen sker i två
steg:

1. **Torrkörning** (`POST /import`) - parsar filen och
   dubblettkontrollerar varje rad mot den inloggade användarens egna
   viner (samma identitet - namn/producent/årgång - som
   dubblettvarningen vid manuellt tillägg av ett enskilt vin), UTAN
   att spara något. Visar en sammanfattning: rader totalt, rader som
   inte kan importeras (saknar namn, kan inte tolkas, eller är
   fullständiga/möjliga dubbletter av befintliga viner), och rena nya
   viner.
2. **Commit** (`POST /import/commit`) - sparar de rader som är rena nya
   viner. Dubbletter sparas inte; användaren får rätta källfilen och
   importera på nytt, se
   [ADR 0018](docs/adr/0018-remove-import-duplicate-strategies.md).

**Bilder i den uppladdade mappen skalas ned och konverteras till JPEG
i webbläsaren innan uppladdning** - annars hade en mapp med många
okomprimerade telefonfoton krockat med uppladdningsgränsen eller
belastat serverminnet. Det gör att en export följt av en re-import
INTE ger tillbaka bit-identiska bilder, bara visuellt likvärdiga - en
medveten avvägning, se
[ADR 0015](docs/adr/0015-bulk-import-images-lossy-jpeg.md).

Har flera bildfiler samma namn (t.ex. i olika undermappar, eller
`Barolo.jpg` och `Barolo.png` - ändelsen spelar ingen roll) är det
tvetydigt vilken som avses, och vinet importeras utan bild - även om
filerna är identiska.

## Deploy

**Clever Cloud**, GitHub-länkad autodeploy, `clevercloud/maven.json`
pekar ut `spring-boot:run`, PostgreSQL-tillägget länkat till appen.
Kända fällor (HikariCP-poolstorlek, tillägget måste länkas om appen
skapas om) finns dokumenterade i `CLAUDE.md`. Appens URL är medvetet
inte listad här - det här repot är delat.

## Mer information

- `docs/adr/` - arkitektur- och designbeslut med motivering
  (Architecture Decision Records).
- `CLAUDE.md` - konventioner, nuläge per delsystem och kända fällor för
  AI-assisterat arbete i repot.
- `docs/devlog.md` - kronologisk utvecklingslogg.
