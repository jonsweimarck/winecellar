# language: sv
Egenskap: Import av Excel-fil
  Som vinsamlare vill jag få tydliga fel om en importfil innehåller
  rader som redan finns i min källare
  så att jag kan rätta filen istället för att appen gör en automatisk gissning

  Scenario: Dubbletter i importfilen rapporteras som fel
    Givet att vinet "Barolo" med producent "Pio Cesare" och årgång 2018 finns med 3 flaskor i källaren
    När jag förhandsgranskar en importfil med följande rader
      | rad | namn    | producent   | årgång |
      | 2   | Barolo  | Pio Cesare  | 2018   |
      | 3   | Barolo  |             |        |
    Så ska rad 2 rapporteras som en fullständig dubblett till ett befintligt vin
    Och ska rad 3 rapporteras som en möjlig dubblett till ett befintligt vin
    Och antalet nya viner i förhandsgranskningen ska vara 0

  # WINE-79: en inköpsdatumcell ska vara tom eller formaterad som datum.

  Abstrakt Scenario: Ett oformaterat tal som inköpsdatum rapporteras som fel
    När jag förhandsgranskar en importfil med det oformaterade talet <tal> som inköpsdatum
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

    Exempel:
      | tal      |
      | 2024     |
      | 0        |
      | 45366    |
      | 20240315 |

  Scenario: Text i en datumcell utan datumformat rapporteras som fel
    När jag förhandsgranskar en importfil med texten "2024-03-15" i en oformaterad inköpsdatumcell
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

  Scenario: Text i en datumcell rapporteras som fel även om cellen har datumformat
    När jag förhandsgranskar en importfil med texten "2024-03-15" i en datumformaterad inköpsdatumcell
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

  Scenario: Ett tal i en cell formaterad som klockslag rapporteras som fel
    När jag förhandsgranskar en importfil med talet 2024 i en inköpsdatumcell med klockslagsformatet "h:mm"
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

  Scenario: Talet noll i en datumformaterad cell rapporteras som fel
    När jag förhandsgranskar en importfil med det datumformaterade talet 0 som inköpsdatum
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett giltigt datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

  Scenario: Ett datum i en datumformaterad cell sparas
    När jag förhandsgranskar en importfil med datumet "2024-03-15" i en datumformaterad inköpsdatumcell
    Så antalet nya viner i förhandsgranskningen ska vara 1
    Och ska vinet kunna sparas med inköpsdatumet "2024-03-15"

  Scenario: Ett litet tal i en datumformaterad cell tolkas fortfarande som Excel-datum
    När jag förhandsgranskar en importfil med det datumformaterade talet 2024 som inköpsdatum
    Så antalet nya viner i förhandsgranskningen ska vara 1
    Och ska vinet kunna sparas med inköpsdatumet "1905-07-16"

  Scenario: En tom datumcell ger ett vin utan inköpsdatum
    När jag förhandsgranskar en importfil med en tom inköpsdatumcell
    Så antalet nya viner i förhandsgranskningen ska vara 1
    Och ska vinet kunna sparas utan inköpsdatum

  Scenario: Ett exporterat inköpsdatum går att importera igen
    När jag förhandsgranskar en export av ett vin med inköpsdatumet "2024-03-15"
    Så antalet nya viner i förhandsgranskningen ska vara 1
    Och ska vinet kunna sparas med inköpsdatumet "2024-03-15"
