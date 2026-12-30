# 0032: Auditlogg över användarnas handlingar i en egen tabell

## Status

Accepted (2026-12-30, WINE-60).

## Context

Det ska i efterhand gå att se vad användarna gjort: inloggningar, sökningar, ändringar av viner och
etikettfotograferingar. Det är inte en systemlogg utan uppgifter som en admin ska kunna läsa och filtrera i
appen. Till en början räcker genomförda handlingar, men misslyckade försök kan komma att behöva loggas senare.

## Decision

- Loggen är en egen tabell i databasen. En rad har användarnamn, händelse, utfall, eventuell mer info och
  tidpunkt. Rader läggs bara till; ingenting ändrar eller raderar dem, och det finns ingen automatisk gallring.
- Utfallet är en egen uppgift, inte en del av händelsenamnet. Bara etikettfotograferingen kan i dag
  misslyckas i loggen. Misslyckade inloggningar, valideringsfel och nekade åtgärder loggas inte. Alternativet att
  lägga utfallet i händelsenamnet valdes bort: det hade dubblerat antalet händelser och krävt tolkning av namnet
  för att hitta alla försök av en viss sort eller allt som misslyckats.
- En inloggning räknas oavsett om den sker via formuläret eller via "håll mig inloggad".
- Databasen begränsar inte vilka händelser och utfall som får förekomma, så att nya värden kan läggas till
  utan schemaändring.
- Användaren sparas med sitt användarnamn som text, utan koppling till kontot, så att raderna finns kvar när
  kontot raderas.
- Handlingarna loggas där webbanropet tas emot, efter att de genomförts, inte i tjänsterna som ändrar data.
  Inloggning, sökning och fotografering finns bara där, och det är användarens handlingar som ska synas, inte
  varje skrivning till databasen.
- Ett fel i loggningen får aldrig stoppa användaren. Raden går då förlorad.
- En sökning räknas som ett nytt, inskickat filter som inte är tomt och skiljer sig från det senast visade i
  sessionen. Sortering och ren visning av listan räknas inte.
- Bara admin kan läsa loggen, filtrerad på användarnamn och uppdelad i sidor.

## Consequences

- Loggen är inte heltäckande: en handling kan vara genomförd utan att raden finns, och en ny väg att ändra
  data loggas inte förrän någon lägger till anropet.
- Uppgifter om en raderad användare finns kvar, inklusive användarnamn (en e-postadress), vinnamn och
  söktexter. Ska de tas bort får det göras manuellt i databasen.
- Tabellen växer obegränsat. Vid appens storlek är det ett litet problem, men gallring får tas upp på nytt om
  den blir stor.
- Varje loggad handling kostar en extra skrivning, och en stor import ger en rad per vin.
- Ska misslyckade inloggningar loggas senare behöver två saker avgöras först. Användarnamnet är då godtycklig
  text från en okänd avsändare, som av misstag kan vara ett lösenord, och upprepade försök kan fylla tabellen.
