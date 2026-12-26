# OSV-Scanner, låst på innehåll (digest), inte bara på versionstaggen som
# ägaren kan flytta. Dependabot läser den här raden och föreslår nya versioner.
FROM ghcr.io/google/osv-scanner:v2.8.1@sha256:d643fe87a1690564aad3675d994a2b602b03ac8284f54ee832b2222d0c0c2612
# Vid uppgradering, kontrollera två saker:
# - att felsträngarna "Error running" och "failed resolution" fortfarande skrivs när
#   beroendena inte kan lösas upp (blockera t.ex. api.deps.dev). skanna.sh känner igen
#   ofullständiga resultat på dem.
# - att JSON-formatet fortfarande har fälten "groups" och "max_severity". Spärren i
#   nya-fynd.sh bygger på dem.
