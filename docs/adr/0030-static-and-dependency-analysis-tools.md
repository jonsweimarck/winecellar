# 0030: Analysverktygen är Dependabot, CodeQL, OSV-Scanner och SpotBugs med FindSecBugs

## Status

Accepted (2026-12-25, WINE-69). Fyller i det val som [0029](0029-ci-build-and-analysis-in-github-actions.md)
lämnade öppet.

**Uppdatering (WINE-71, 2026-12-26):** att analyserna bara rapporterar, och att gränsen för vad som
stoppar en merge är obeslutad, är ändrat av [0031](0031-merge-gate-for-tests-and-security-findings.md).
Övriga delar av beslutet nedan gäller oförändrat.

## Context

Både den egna koden och de paketversioner som används ska analyseras vid varje ändring. Repot är publikt,
vilket gör GitHubs egna analystjänster tillgängliga utan kostnad, men det gör också byggloggar och
byggartefakter läsbara för vem som helst. En lista över kända, ännu inte rättade sårbarheter ska inte
publiceras den vägen.

## Decision

- **Dependabot** larmar om sårbara versioner av de paket projektet direkt beror på, och föreslår
  uppdateringar en gång i veckan, både av paketen och av det byggflödet självt använder. Mindre
  uppdateringar samlas i en gemensam ändring.
- **CodeQL**, i GitHubs standardinställning, analyserar den egna koden (Java och JavaScript).
- **OSV-Scanner** söker kända sårbarheter i de beroenden, direkta och indirekta, som projektet deklarerar,
  vid varje ändring och dessutom en gång i veckan.
- **SpotBugs med FindSecBugs** analyserar den kompilerade koden. Den ingår i projektets byggverktyg och kan
  därför köras lokalt, men bara när den uttryckligen anropas, så att deployen aldrig kör den.
- Resultaten från OSV-Scanner och SpotBugs lämnas i GitHubs gemensamma resultatformat till kodskanningen,
  där de syns för dem som får skriva i repot. De skrivs inte ut i byggloggen och sparas inte som artefakt.
- Analyserna rapporterar bara. Fynd fäller inte bygget, men ett verktyg som inte kan köras gör det. Det
  gäller också en beroendeskanning som inte lyckas lösa upp alla beroenden: ett ofullständigt resultat
  lämnas inte in, eftersom det skulle få tidigare fynd att se åtgärdade ut.
- Analysjobben får utöver att läsa koden skriva resultat till kodskanningen, och inget annat.

## Consequences

- Fynden samlas på ett ställe, med historik och möjlighet att avfärda dem med en motivering.
- Ett fynd som en ändring själv inför kan ändå synas för andra, eftersom GitHub kommenterar de berörda
  raderna i ändringsförslaget.
- Den som inte har skrivrätt, till exempel i en ändring från en kopia av repot, ser inte resultaten, och
  uppladdningen därifrån kan utebli utan att bygget blir rött.
- Dependabot och OSV-Scanner överlappar bara delvis. Dependabots larm täcker endast de direkta beroendena,
  eftersom GitHubs beroendegraf för projektet inte innehåller de indirekta. De indirekta prövas av
  OSV-Scanner. Veckokörningen gör att en sårbarhet som blir känd utan att något ändras syns inom en vecka.
- GitHub stänger av schemalagda arbetsflöden i publika repon efter 60 dagar utan aktivitet. Veckokörningen
  ligger därför i ett eget flöde, så att analysen av varje ändring finns kvar. Bevakningen av de indirekta
  beroendena mellan ändringarna upphör dock tills veckoflödet slås på igen.
- Veckokörningen och körningen vid ändringar lämnar resultat som samma analys, så att ett fynd inte
  dubbleras och kan stängas av vilken som helst av dem.
- OSV-Scanner löser själv upp de indirekta beroendena, så versionerna kan i enstaka fall skilja sig från dem
  som byggverktyget väljer.
- Vilken allvarlighet som ska stoppa en merge beslutas senare (WINE-71).
- **Valda bort:** OSV-Scanners färdiga byggsteg (skriver ut fynden i loggen), att binda SpotBugs till den
  vanliga byggcykeln (längre lokala byggen och risk att deployen kör den) och externa analystjänster (ännu
  ett konto och en mottagare av koden).
