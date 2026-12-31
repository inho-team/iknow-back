#!/usr/bin/env bash
set -euo pipefail
jar=$1
scratch=$(mktemp -d)
pid=
cleanup() {
    if [[ -n $pid ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" || true; fi
    rm -rf "$scratch"
}
trap cleanup EXIT
for i in 1 2 3; do
    start=$(date +%s%3N)
    java -Xmx384m -XX:ActiveProcessorCount=2 -jar "$jar" --server.port=0 --server.address=127.0.0.1 \
        --spring.datasource.url=jdbc:h2:mem:startup --example.workflows.enabled=true \
        > "$scratch/log" 2>&1 &
    pid=$!
    while :; do
        port=$(sed -nE 's/.*Tomcat started on port ([0-9]+).*/\1/p' "$scratch/log" | head -1)
        if [[ -n $port ]] && curl -fs --max-time 2 "http://127.0.0.1:$port/ready" >/dev/null; then break; fi
        if ! kill -0 "$pid" || (( $(date +%s%3N) - start > 45000 )); then cat "$scratch/log"; exit 1; fi
        sleep 0.1
    done
    elapsed=$(( $(date +%s%3N) - start ))
    rss=$(awk '/^VmRSS:/ {print $2}' "/proc/$pid/status")
    test "$rss" -gt 0
    echo "$elapsed $rss" | tee -a "$scratch/results"
    kill -TERM "$pid"
    wait "$pid" || test $? = 143
    pid=
done
ms=$(sort -nk1 "$scratch/results" | awk 'NR==2 {print $1}')
kb=$(sort -nk2 "$scratch/results" | awk 'NR==2 {print $2}')
echo "Median readiness=$ms ms, RSS=$kb KiB"
(( ms <= 20000 && kb <= 524288 ))
