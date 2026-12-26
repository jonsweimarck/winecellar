#!/usr/bin/env bash
# Spärren för beroenden (ADR 0031): misslyckas om den ändrade pom.xml har höga eller
# kritiska sårbarheter (CVSS 7,0 eller högre) som basen inte har.
# Användning: nya-fynd.sh <bas.json> <ändrad.json>   (OSV-Scanners JSON-format)
#
# Ett fynd räknas som redan känt om samma paket i basen har en sårbarhet med något
# gemensamt ID, oavsett version. Bara antalet skrivs ut - repot är publikt.
set -euo pipefail

antal=$(jq -n --slurpfile bas "$1" --slurpfile andrad "$2" '
  def fynd: [ .results[]?.packages[]? as $p
              | $p.groups[]?
              | { paket: $p.package.name,
                  ids: ((.ids // []) + (.aliases // [])),
                  allvar: ((.max_severity // "") | tonumber? // 0) } ];
  ($bas[0] | fynd) as $gamla
  | [ $andrad[0] | fynd[]
      | select(.allvar >= 7)
      | . as $nytt
      | select(any($gamla[];
                   .paket == $nytt.paket and ((.ids - (.ids - $nytt.ids)) | length) > 0)
               | not) ]
  | length')

if [ "$antal" -gt 0 ]; then
  echo "::error::Ändringen för in $antal allvarliga sårbarheter i beroendena. Detaljerna finns i code scanning, eller kör OSV-Scanner lokalt."
  exit 1
fi
echo "Inga nya allvarliga sårbarheter i beroendena."
