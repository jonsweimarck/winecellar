# 0031: Misslyckade tester och allvarliga fynd som en ändring själv inför stoppar en merge

## Status

Accepted (2026-12-26, WINE-71). Sätter den gräns som [0029](0029-ci-build-and-analysis-in-github-actions.md)
och [0030](0030-static-and-dependency-analysis-tools.md) lämnade öppen, och ersätter 0030:s regel att
analyserna bara rapporterar.

## Context

Bygget och analyserna har bara varit en signal: en röd ändring eller en ändring med en allvarlig sårbarhet
kunde mergas, och Clever Cloud deployar direkt från huvudgrenen. Projektet har en utvecklare, så ett krav på
godkännande från någon annan går inte att uppfylla. Verktygen graderar sina fynd olika: CodeQL och
OSV-Scanner anger säkerhetsallvar, medan SpotBugs bara anger en nivå. Kodskanningen knyter dessutom ett
fynd till en ändring bara om den berörda raden ändrats, och OSV-Scanners fynd pekar inte ut någon rad.

## Decision

- Huvudgrenen kan bara ändras genom ett ändringsförslag (pull request) med gröna kontroller: testsviten och
  analyserna. Den kan varken skrivas om eller tas bort. Inga godkännanden krävs, grenen behöver inte vara
  uppdaterad mot huvudgrenen och ingen kan gå förbi reglerna.
- Gränsen är höga och kritiska säkerhetsfynd från CodeQL och OSV-Scanner, och nivån varning eller högre från
  SpotBugs med FindSecBugs. CodeQL:s resultatkontroll stoppar dessutom övriga larm på nivån fel, vilket är
  GitHubs standard. Beroenden som är kända som skadliga stoppas alltid, även utan angivet allvar.
- Bara fynd som ändringen själv för in räknas.
- CodeQL spärras genom sin egen resultatkontroll och SpotBugs genom GitHubs regel för kodskanningsresultat.
- OSV-Scanner spärrar i sitt eget byggsteg: beroendena i ändringen jämförs med dem i huvudgrenen, och
  steget misslyckas om en hög eller kritisk sårbarhet eller ett skadligt paket har tillkommit, eller om
  resultatet inte har det väntade formatet. Bara antalet skrivs ut.
- Befintliga fynd rättas eller undantas. Undantag ligger i repot, med motivering, så långt verktyget tillåter.
  Fynd på nivån under varning får undantas gruppvis.

## Consequences

- En ändring med ett allvarligt fynd, eller med ett rött test, når inte produktionen av misstag.
- En sårbarhet som blir känd i ett beroende som redan finns stoppar inget. Den syns i larmen och i
  veckokörningen.
- Kodskanningen räknar bara fynd på ändrade rader. Ett fel som en ändring orsakar på en orörd rad slinker
  igenom och syns först på huvudgrenen.
- En sårbarhet utan angivet allvar stoppas inte, om paketet inte är känt som skadligt.
- Skript, arbetsflöde, undantagsfil och byggfil hämtas från ändringen själv. En ändring kan alltså försvaga
  sin egen spärr. Det accepteras: projektet har en utvecklare, och försvagningen syns i ändringen.
- CodeQL:s resultatkontroll kan visa grönt innan alla språk analyserats. I det glappet vilar spärren på att
  testsviten tar längre tid än analysen.
- CodeQL analyserar inte ändringar från Dependabot, som bara byter versioner. Därför krävs inte att själva
  analysen körts, bara att resultatkontrollen inte är röd - en misslyckad CodeQL-körning kan alltså passera.
- En ändring från en kopia av repot kan inte lämna in resultat och går därför inte att merga direkt. Den får
  föras in via en gren i repot.
- Ingen nödutgång: är ett verktyg eller en tjänst det beror på nere går det inte att merga förrän det är
  löst eller reglerna ändras.
- Reglerna för huvudgrenen och CodeQL:s tröskel är inställningar i GitHub och versionshanteras inte.
- **Valda bort:** att låta kodskanningens regel även spärra OSV-Scanner (fynden knyts inte till en ändrad
  rad och skulle inte stoppa något), att fälla bygget på samtliga kända sårbarheter (en ny sårbarhet i ett
  gammalt beroende skulle stoppa orelaterade ändringar) och att SpotBugs själv fäller bygget (räknar även
  befintliga fynd).
