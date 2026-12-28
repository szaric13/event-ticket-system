#!/usr/bin/env bash
# Checks the running stack from the outside, across all three services.
# Start it with a short hold so that expiry can be observed:
#   BOOKING_HOLD=10s docker compose up --build --wait && scripts/e2e.sh
set -euo pipefail
cd "$(dirname "$0")/.."

inventory=http://localhost:8083
booking=http://localhost:8081
run="$(date +%s)-$$"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

admin=$(scripts/dev-token.sh admin events:write)
alice=$(scripts/dev-token.sh alice)

fail() { echo "FAIL: $*" >&2; exit 1; }
pass() { echo "ok    $*"; }
field() { sed -E "s/.*\"$1\":\"?([^\",}]*).*/\1/"; }

expect() { # description, expected, actual
    [[ "$2" == "$3" ]] || fail "$1: expected '$2', got '$3'"
    pass "$1"
}

eventually() { # description, expected, command...
    local description=$1 expected=$2 actual=""
    shift 2
    for _ in $(seq 1 60); do
        actual=$("$@")
        [[ "$actual" == "$expected" ]] && { pass "$description"; return; }
        sleep 0.5
    done
    fail "$description: expected '$expected', still '$actual' after 30 s"
}

create_event() { # capacity
    curl -sf "$inventory/events" -H "Authorization: Bearer $admin" -H 'Content-Type: application/json' \
        -d "{\"name\":\"E2E $run\",\"capacity\":$1}" | field id
}
book() { # event, count, idempotency key
    curl -s "$booking/bookings" -H "Authorization: Bearer $alice" -H "Idempotency-Key: $3" \
        -H 'Content-Type: application/json' -d "{\"eventId\":$1,\"ticketCount\":$2}"
}
confirm() { curl -s -X POST "$booking/bookings/$1/confirm" -H "Authorization: Bearer $alice"; }
cancel() { curl -s -X POST "$booking/bookings/$1/cancel" -H "Authorization: Bearer $alice"; }
status() { curl -s "$booking/bookings/$1" -H "Authorization: Bearer $alice" | field status; }
available() { curl -s "$inventory/events/$1" | field availableTickets; }
notifications() {
    docker compose exec -T notification-db psql -U notification_user -d notification_db -tAc \
        "SELECT string_agg(type, ',') FROM notifications WHERE booking_id = $1" | tr -d '\r'
}

echo "== Book, retry, confirm"
event=$(create_event 10)
first=$(book "$event" 2 "$run-a" | field id)
expect "a retry returns the same booking" "$first" "$(book "$event" 2 "$run-a" | field id)"
expect "tickets are held once" 8 "$(available "$event")"
expect "the booking is confirmed" CONFIRMED "$(confirm "$first" | field status)"
eventually "the user is notified once" CONFIRMED notifications "$first"

echo "== Expire"
second=$(book "$event" 3 "$run-b" | field id)
expect "more tickets are held" 5 "$(available "$event")"
eventually "the booking expires" EXPIRED status "$second"
eventually "exactly its tickets return to sale" 8 available "$event"
eventually "the user is notified of the expiry" EXPIRED notifications "$second"
expect "it can no longer be confirmed" BOOKING_NOT_CONFIRMABLE "$(confirm "$second" | field code)"

echo "== Cancel"
third=$(book "$event" 4 "$run-c" | field id)
expect "tickets are held" 4 "$(available "$event")"
expect "the booking is cancelled" CANCELLED "$(cancel "$third" | field status)"
eventually "its tickets return to sale" 8 available "$event"

echo "== 100 customers, 20 tickets"
event=$(create_event 20)
export booking alice event run
seq 1 100 | xargs -P 25 -I{} sh -c '
    curl -s -o /dev/null -w "%{http_code}\n" "$booking/bookings" -H "Authorization: Bearer $alice" \
        -H "Idempotency-Key: $run-rush-{}" -H "Content-Type: application/json" \
        -d "{\"eventId\":$event,\"ticketCount\":1}"' > "$work/codes"
expect "20 bookings succeed" 20 "$(grep -c '^200$' "$work/codes")"
expect "80 are told it is sold out" 80 "$(grep -c '^409$' "$work/codes")"
expect "nothing is left" 0 "$(available "$event")"

echo "All end-to-end checks passed."
