#!/usr/bin/env bash
# Kör OSV-Scanner (imagen "osv-scanner") mot pom.xml och skriver resultatet till en fil.
# Användning: skanna.sh <katalog med pom.xml> <format> <utfil>
#
# All utskrift fångas i en fil. Avslutningskod 0 (inga fynd) och 1 (fynd) betyder att
# skanningen gick igenom; först vid andra koder visas filen. Misslyckas upplösningen av
# beroendena (deps.dev eller Maven Central nere) blir koden ändå 1 och resultatet
# ofullständigt, och på master skulle det stänga larm som åtgärdade. Då avbryts det här,
# och bara felraderna och orsaksraden efter dem visas. Allt som skrivs ut från loggen går
# genom maskeringen, så att inget sårbarhets-ID hamnar i byggloggen.
set -euo pipefail

kalla=$(cd "$1" && pwd)
format=$2
utkatalog=$(cd "$(dirname "$3")" && pwd)
utfil=$(basename "$3")
logg=$(mktemp)

mask() {
  sed -E 's/GHSA(-[0-9a-z]{4}){3}|(CVE|MAL|OSV|BIT-[a-z0-9]+)-[0-9]{4}-[0-9]+/[maskerat]/gI'
}

# Källan monteras skrivskyddad, på samma sökväg så att sökvägarna i resultatet stämmer
# med repot. Resultatet skrivs i en egen katalog.
status=0
docker run --rm \
  --user "$(id -u):$(id -g)" \
  --volume "$kalla:$kalla:ro" \
  --volume "$utkatalog:/out" \
  osv-scanner scan source \
  --lockfile="$kalla/pom.xml" \
  --format="$format" \
  --output-file="/out/$utfil" \
  > "$logg" 2>&1 || status=$?

if [ "$status" -ne 0 ] && [ "$status" -ne 1 ]; then
  mask < "$logg"
  exit "$status"
fi
if grep -qE "Error running|failed resolution" "$logg"; then
  grep -A1 -E "Error running|failed resolution" "$logg" | mask
  echo "::error::Beroendena kunde inte lösas upp; resultatet är ofullständigt."
  exit 1
fi
test -s "$utkatalog/$utfil"
