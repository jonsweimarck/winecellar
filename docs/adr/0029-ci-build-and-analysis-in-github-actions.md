# 0029: Varje ändring byggs och kontrolleras i GitHub Actions, skilt från deployen

## Status

Accepted (2026-12-25, WINE-68).

## Context

Testsviten har bara körts på utvecklarens dator, och ingenting har hindrat att otestad kod mergas. Clever
Cloud deployar direkt från huvudgrenen och startar appen utan att köra testerna. Dessutom ska varje bygge få
statisk kodanalys och säkerhetsanalys, både av den egna koden och av de paketversioner som används, och det
kräver en plats att köra dem på. Repot är publikt och ligger på GitHub.

## Decision

- Varje pull request mot huvudgrenen, och varje ändring som hamnar på den, byggs och testas i GitHub
  Actions med hela testsviten, inklusive acceptans- och webbläsartesterna.
- Byggflödet är skilt från deployen. Clever Cloud fortsätter att bara bygga och starta appen.
- Analyserna läggs i samma flöde eller i GitHubs egna tjänster, inte i Clever Clouds bygge.
- Spärrar införs stegvis: analyserna rapporterar först, befintliga fynd hanteras, och därefter får
  allvarliga fynd och misslyckade tester hindra en merge.
- Tredjepartssteg i flödet låses till en exakt kodversion, inte till en versionsetikett som ägaren kan
  flytta. Flödet får bara läsa koden.

Vilka analysverktyg som används, och vid vilken allvarlighet en merge stoppas, beslutas när de införs
(WINE-69 och WINE-71) och förs då in i en ADR.

## Consequences

- Fel som bara syns på en annan dator eller plattform än utvecklarens upptäcks före merge. Tidskänsliga
  webbläsartester märks också tydligare och behöver rättas.
- Varje ändring väntar några minuter på sitt resultat.
- Till dess att huvudgrenen skyddas är resultatet bara en signal. En röd ändring kan fortfarande mergas och
  deployas.
- Låsta versioner måste uppdateras aktivt, annars uteblir även rättningar. Det är tänkt att automatiseras.
- En gren utan pull request byggs inte.
- **Valda bort:** att köra testerna i Clever Clouds bygge (långsammare deploy, kräver en containermotor som
  testerna inte har tillgång till där, och säger ingenting före merge), att bara förlita sig på att
  testerna körs lokalt, och en egen byggserver (mer drift för samma nytta).
