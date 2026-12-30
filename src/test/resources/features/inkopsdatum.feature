# language: sv
Egenskap: Inköpsdatum måste vara 1900-01-01 eller senare
  Som vinsamlare vill jag bara kunna spara inköpsdatum som Excel kan lagra
  så att en export alltid går att importera igen

  Abstrakt Scenario: Formuläret avvisar datum före 1900
    När jag sparar ett vin med inköpsdatumet "<datum>"
    Så visas formuläret igen med fel vid inköpsdatumet och allt ifyllt kvar
    Och inget sparas

    Exempel:
      | datum      |
      | 1899-12-31 |
      | 0024-03-15 |

  Scenario: Gränsdatumet 1900-01-01 godtas och sparas
    När jag sparar ett vin med inköpsdatumet "1900-01-01"
    Så sparas vinet med inköpsdatumet "1900-01-01"

  Scenario: Importen avvisar datum före 1900 i en datumformaterad cell
    När jag förhandsgranskar en export av ett vin med inköpsdatumet "1899-12-31"
    Så ska rad 2 rapporteras med att inköpsdatumet inte är ett giltigt datum
    Och antalet nya viner i förhandsgranskningen ska vara 0

  Scenario: Gränsdatumet klarar export och import
    När jag förhandsgranskar en export av ett vin med inköpsdatumet "1900-01-01"
    Så antalet nya viner i förhandsgranskningen ska vara 1
    Och ska vinet kunna sparas med inköpsdatumet "1900-01-01"

  Scenario: Ett redan sparat äldre datum rättas vid nästa redigering
    Givet ett vin som redan har inköpsdatumet "0024-03-15"
    Så visas vinet i listan med inköpsdatumet "0024-03-15"
    Men när jag sparar vinet utan att rätta datumet visas ett fel vid inköpsdatumet
