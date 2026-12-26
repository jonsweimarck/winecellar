#!/usr/bin/env bash
# Spärren för beroenden (ADR 0031): misslyckas om den ändrade pom.xml har höga eller
# kritiska sårbarheter (CVSS 7,0 eller högre), eller kända skadliga paket (ID som börjar
# på MAL-, de saknar CVSS), som basen inte har.
# Användning: nya-fynd.sh <bas.json> <ändrad.json>   (OSV-Scanners JSON-format)
#
# Ett fynd räknas som redan känt om samma paket i basen har en sårbarhet med något
# gemensamt ID, oavsett version. Bara antalet skrivs ut - repot är publikt. Har en fil
# inte det väntade formatet misslyckas skriptet också, hellre än att rapportera noll fynd.
set -euo pipefail

# jq:s egna felmeddelanden kan citera innehåll ur filerna och slängs därför.
if ! antal=$(jq -n --slurpfile bas "$1" --slurpfile andrad "$2" '
  def kontrollera:
    if type == "object" and (.results | type) == "array"
       and all(.results[];
             (.packages | type) == "array"
             and all(.packages[];
                   (.package.name | type) == "string"
                   and (.groups | type) == "array"
                   and all(.groups[];
                         (.ids | type) == "array" and (.max_severity | type) == "string")))
    then .
    else error("oväntat format")
    end;
  def fynd: [ kontrollera
              | .results[].packages[] as $p
              | $p.groups[]
              | { paket: $p.package.name,
                  ids: (.ids + (.aliases // [])),
                  allvar: (if .max_severity == "" then 0 else (.max_severity | tonumber) end) } ];
  ($bas[0] | fynd) as $gamla
  | [ $andrad[0] | fynd[]
      | select(.allvar >= 7 or any(.ids[]; startswith("MAL-")))
      | . as $nytt
      | select(any($gamla[];
                   .paket == $nytt.paket and ((.ids - (.ids - $nytt.ids)) | length) > 0)
               | not) ]
  | length' 2>/dev/null); then
  echo "::error::OSV-Scanners resultat har inte det väntade formatet; spärren kan inte avgöra om ändringen för in sårbarheter."
  exit 1
fi

if [ "$antal" -gt 0 ]; then
  echo "::error::Ändringen för in $antal allvarliga sårbarheter i beroendena. Detaljerna finns i code scanning, eller kör OSV-Scanner lokalt."
  exit 1
fi
echo "Inga nya allvarliga sårbarheter i beroendena."
