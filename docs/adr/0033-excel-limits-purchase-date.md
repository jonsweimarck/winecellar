# 0033: Vad Excel kan lagra begränsar vad appen godtar, och importen gissar inte datum

## Status

Accepted (2026-12-30, WINE-79 och WINE-83).

## Context

Vinlistan ska kunna exporteras till Excel och importeras igen. Excel lagrar ett datum som ett tal räknat från
år 1900, så ett tal blir ett datum först genom cellens formatering. Det gav två problem. Importen tolkade
varje tal i datumkolumnen som ett datum, så att ett inskrivet årtal tyst blev ett datum i början av 1900-talet.
Och appen godtog inköpsdatum som Excel inte kan lagra, så att ett sådant vin inte gick att importera igen
efter en export.

## Decision

- Ett inköpsdatum ska vara den 1 januari 1900 eller senare, både i formuläret och vid import. Gränsen kommer
  från filformatet, inte från databasen.
- Vid import ska en datumcell vara tom eller formaterad som datum. Allt annat rapporteras som ett radfel,
  även text som går att läsa som ett datum. Ett rent klockslagsformat räknas inte som ett datumformat.
- Redan sparade äldre datum ändras inte automatiskt, eftersom appen inte kan veta vilket datum som avsågs.

Övervägda alternativ: att bara avvisa tal som ger datum före ett visst år valdes bort, eftersom det släpper
igenom andra feltolkade tal. Att skriva äldre datum som text i exporten valdes bort, eftersom importen då
måste godta text.

## Consequences

- En fil där riktiga datum ligger som oformaterade tal eller som text måste rättas innan raderna går att
  importera.
- Ett äldre sparat datum visas som förut men ger ett fel nästa gång vinet sparas. Tills det rättats går vinet
  inte att importera igen efter en export.
- Ett bart tal i en datumformaterad cell tolkas fortfarande som Excel tolkar det. Visar formatet inte året
  syns det inte i kalkylbladet att datumet blev fel.