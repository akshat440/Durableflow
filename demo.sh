#!/bin/sh
set -e
API=http://127.0.0.1:8080/v1
field() { python3 -c "import sys,json;print(json.load(sys.stdin)['$1'])"; }
V=$(curl -sf $API/workflows -H 'Content-Type: application/json' \
  -d '{"name":"demo","nodes":[{"key":"A","deps":[]},{"key":"B","deps":["A"]}]}' | field versionId)
R=$(curl -sf -X POST $API/workflows/$V/runs -H "Idempotency-Key: $(date +%s)" | field runId)
echo "run $R"
while true; do S=$(curl -sf $API/runs/$R | field status); echo "$S"; [ "$S" = RUNNING ] || break; sleep 5; done
