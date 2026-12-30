# language: sv
Egenskap: Auditlogg
  Som admin vill jag i efterhand kunna se vad användarna gjort
  så att jag kan följa hur appen används

  # Körs genom den riktiga webb- och säkerhetskedjan mot riktig Postgres (WINE-60, ADR 0032).

  Bakgrund:
    Givet att "anna@exempel.com" är en vanlig användare

  Scenario: Inloggning loggas
    När "anna@exempel.com" loggar in med rätt lösenord
    Så ska loggen innehålla en rad "LOGIN" för "anna@exempel.com" utan mer info med utfallet "SUCCESS"

  Scenario: Misslyckad inloggning loggas inte
    När "anna@exempel.com" försöker logga in med fel lösenord
    Så ska loggen vara tom

  Scenario: Att lägga till, ändra och radera ett vin loggas
    När "anna@exempel.com" lägger till vinet "Barolo" i webbgränssnittet
    Så ska loggen innehålla en rad "CREATE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"
    När "anna@exempel.com" ändrar vinet "Barolo" i webbgränssnittet
    Så ska loggen innehålla en rad "UPDATE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"
    När "anna@exempel.com" raderar vinet "Barolo" i webbgränssnittet
    Så ska loggen innehålla en rad "DELETE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"

  Scenario: Att öka antalet på en dubblett loggas som en ändring
    Givet "anna@exempel.com" lägger till vinet "Barolo" i webbgränssnittet
    När "anna@exempel.com" ökar antalet på vinet "Barolo" från dubblettvarningen
    Så ska loggen innehålla en rad "UPDATE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"

  Scenario: Varje importerat vin loggas
    När "anna@exempel.com" importerar vinerna "Barolo" och "Chianti" från en Excel-fil
    Så ska loggen innehålla en rad "CREATE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"
    Och ska loggen innehålla en rad "CREATE_WINE" för "anna@exempel.com" med mer info "Chianti" och utfallet "SUCCESS"

  Scenario: Sökning loggas med filtersträngen
    När "anna@exempel.com" söker på "barolo" med vintypen "RED"
    Så ska loggen innehålla en rad "SEARCH" för "anna@exempel.com" med mer info "search=barolo&wineType=RED" och utfallet "SUCCESS"

  Scenario: Att visa listan eller byta sortering efter en sökning loggar ingen ny sökning
    Givet "anna@exempel.com" söker på "barolo" med vintypen "RED"
    När "anna@exempel.com" visar vinlistan
    Och "anna@exempel.com" byter sortering för sökningen "barolo" med vintypen "RED"
    Så ska loggen ha 1 rad med händelsen "SEARCH"

  Scenario: En etikett som inte går att tolka loggas som misslyckad
    Givet att etiketten inte går att tolka
    När "anna@exempel.com" fotograferar en etikett
    Så ska loggen innehålla en rad "PHOTO_WINE" för "anna@exempel.com" utan mer info med utfallet "FAILURE"

  Scenario: En tolkad etikett loggas som lyckad
    Givet att etiketten tolkas till vinet "Barolo"
    När "anna@exempel.com" fotograferar en etikett
    Så ska loggen innehålla en rad "PHOTO_WINE" för "anna@exempel.com" utan mer info med utfallet "SUCCESS"

  Scenario: Ett fel i loggningen stoppar inte användaren
    Givet att auditloggen inte går att skriva till
    När "anna@exempel.com" lägger till vinet "Barolo" i webbgränssnittet
    Så ska vinet "Barolo" vara sparat för "anna@exempel.com"
    Och ska loggen vara tom

  Scenario: Admin filtrerar loggen på användarnamn och ser nyast först
    Givet att "alice@exempel.com" är admin
    Och att "bengt@exempel.com" är en vanlig användare
    Och "anna@exempel.com" lägger till vinet "Barolo" i webbgränssnittet
    Och "bengt@exempel.com" lägger till vinet "Rioja" i webbgränssnittet
    Och "anna@exempel.com" lägger till vinet "Chianti" i webbgränssnittet
    När "alice@exempel.com" öppnar loggsidan och filtrerar på "ANNA"
    Så ska loggsidan visa mer info "Chianti" före "Barolo"
    Och ska loggsidan inte visa "Rioja"

  Scenario: En användare utan adminroll nekas åtkomst till loggsidan
    När "anna@exempel.com" försöker öppna loggsidan
    Så ska åtkomsten nekas

  Scenario: Loggen finns kvar när en användare raderas
    Givet att "alice@exempel.com" är admin
    Och "anna@exempel.com" lägger till vinet "Barolo" i webbgränssnittet
    När "alice@exempel.com" raderar användaren "anna@exempel.com"
    Så ska användaren "anna@exempel.com" inte finnas
    Och ska loggen innehålla en rad "CREATE_WINE" för "anna@exempel.com" med mer info "Barolo" och utfallet "SUCCESS"
