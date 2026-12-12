#!/usr/bin/env bash
# Dev smoke test for the invoice API. Needs only bash and curl.
#
# 1. Start the app on a FRESH database in mock mode (the mock reads the answers from samples/truth):
#      EXTRACTOR=mock INVOICE_TODAY=2026-12-10 DB_PATH=./data/smoke mvn spring-boot:run
# 2. In another terminal:   ./test-data/smoke.sh
#
# Parts: A) checks on JSON payloads  B) real file uploads  C) double-payment scenario.
# Part C writes approvals, so delete ./data/smoke* before running the script a second time.
set -u
BASE="${BASE:-http://localhost:8080}"
AUTH=()
[ -n "${APP_PASSWORD:-}" ] && AUTH=(-u "dev:${APP_PASSWORD}")
cd "$(dirname "$0")"
pass=0; fail=0

check() { # name expected actual
  if [ "$2" = "$3" ]; then echo "  ok    $1  ->  $3"; pass=$((pass+1))
  else echo "  FAIL  $1  expected '$2' but got '$3'"; fail=$((fail+1)); fi
}
status_of() { grep -o '"status":"[a-z_]*"' | head -1 | cut -d'"' -f4; }
post_json() { curl -s "${AUTH[@]}" -X POST -H 'Content-Type: application/json' --data-binary "$2" "$BASE$1"; }
code_of()   { curl -s -o /dev/null -w '%{http_code}' "${AUTH[@]}" -X POST -H 'Content-Type: application/json' --data-binary "$2" "$BASE$1"; }

echo "Server: $BASE"
check "health" "200" "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/health")"

echo; echo "A) Checks on JSON payloads (no AI, no files)"
while IFS=$'\t' read -r name want; do
  got=$(post_json /api/validate "@payloads/$name.json" | status_of)
  check "$name" "$want" "$got"
done < expected.tsv

echo; echo "B) Real file uploads through /api/extract (mock mode returns the sample's true values)"
for f in ../samples/[0-9]*.pdf ../samples/[0-9]*.jpg; do
  base=$(basename "$f"); stem="${base%.*}"
  case "$base" in *.pdf) mime=application/pdf;; *) mime=image/jpeg;; esac
  want=$(awk -F"\t" -v s="$stem" '$1==s{print $2}' expected.tsv)
  got=$(curl -s "${AUTH[@]}" -F "file=@$f;type=$mime" "$BASE/api/extract" | status_of)
  check "upload $base" "$want" "$got"
done

echo; echo "C) Double-payment scenario (needs a fresh database)"
check "approve 01 clean invoice"             "200" "$(code_of /api/approve @approve/01_clean_northgate.json)"
check "re-issue 03 now blocked as duplicate" "do_not_approve" "$(post_json /api/validate @payloads/03_duplicate_reissue_northgate.json | status_of)"
check "approving 03 refused by the server"   "409" "$(code_of /api/approve @approve/03_duplicate_reissue_northgate.json)"
check "07 bank change flagged after 01"      "needs_review" "$(post_json /api/validate @payloads/07_bank_change_northgate.json | status_of)"
check "04 without the tick box is refused"   "400" "$(code_of /api/approve "$(sed 's/"acknowledged": true/"acknowledged": false/' approve/04_wrong_total_halden.json)")"
check "04 without a name is refused"         "400" "$(code_of /api/approve "$(sed 's/Dev Tester/  /' approve/04_wrong_total_halden.json)")"
check "04 with tick box and name is approved" "200" "$(code_of /api/approve @approve/04_wrong_total_halden.json)"
hist=$(curl -s "${AUTH[@]}" "$BASE/api/approved")
check "history lists the two approvals" "2" "$(echo "$hist" | grep -o '"approved_by"' | wc -l | tr -d ' ')"

echo; echo "Passed: $pass   Failed: $fail"
[ "$fail" -eq 0 ]
