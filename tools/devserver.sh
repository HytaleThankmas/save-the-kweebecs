#!/usr/bin/env bash
# Dev-server launcher for Save the Kweebecs.
#
#   tools/devserver.sh start     # build the jar, deploy run/mods, boot via hyctl serve
#   tools/devserver.sh stop      # kill the server
#   tools/devserver.sh restart   # stop + start (the loop after editing the pack)
#   tools/devserver.sh console '<command>'   # write a line to the server console
#
# The server runs from ./run (data dir) with the installed game version in
# HYTALE_VERSION (default: whatever build.gradle.kts targets). hyctl creates the
# game session, so no gradle runServer is involved; run/mods is rebuilt here to
# mirror what hygradle's ModsDeploy would produce (plugin jar + the hard-dep
# framework/carrier jars from the sibling checkouts).
set -u
cd "$(dirname "$0")/.."

HYTALE_VERSION="${HYTALE_VERSION:-0.8.0}"
CONSOLE_IN=/tmp/stk-in
LOG=/tmp/stk-server.log

server_pids() {
    pgrep -f 'HytaleServer\.jar.*--session-token' || true
}

deploy_mods() {
    local framework carrier
    framework=$(ls ../hytale-minigame-framework/build/libs/hytale-minigame-framework-*.jar 2>/dev/null | grep -vE -- '-(sources|javadoc)\.jar$' | sort -V | tail -1)
    carrier=$(ls ../kotlin-for-hytale/build/libs/kotlin-for-hytale-*.jar 2>/dev/null | grep -vE -- '-(sources|javadoc)\.jar$' | sort -V | tail -1)
    [ -n "$framework" ] || { echo "missing framework jar (build ../hytale-minigame-framework)" >&2; exit 1; }
    [ -n "$carrier" ] || { echo "missing carrier jar (build ../kotlin-for-hytale)" >&2; exit 1; }
    local plugin
    plugin=$(ls build/libs/save-the-kweebecs-*.jar | sort -V | tail -1)
    rm -rf run/mods
    mkdir -p run/mods
    cp "$plugin" "$framework" "$carrier" run/mods/
    echo "mods: $(cd run/mods && ls | tr '\n' ' ')"
}

case "${1:-start}" in
start)
    pid=$(server_pids | head -1)
    if [ -n "$pid" ]; then
        echo "dev server already running (pid $pid); use: $0 stop"
        exit 0
    fi
    ./gradlew --console=plain -q jar || exit 1
    deploy_mods
    rm -f "$CONSOLE_IN" "$LOG"
    mkfifo "$CONSOLE_IN"
    setsid nohup hyctl serve -d run -v "$HYTALE_VERSION" --no-color \
        < "$CONSOLE_IN" > "$LOG" 2>&1 &
    # keep the FIFO writable so the server's stdin reader never sees EOF
    setsid nohup sh -c "sleep 100000 > $CONSOLE_IN" >/dev/null 2>&1 &
    echo "dev server starting (Hytale $HYTALE_VERSION) — log: $LOG"
    ;;
stop)
    for pid in $(server_pids); do kill "$pid"; done
    sleep 2
    pkill -f "sleep 100000 > $CONSOLE_IN" 2>/dev/null
    echo "stopped"
    ;;
restart)
    "$0" stop
    sleep 2
    "$0" start
    ;;
console)
    shift
    printf '%s\n' "$*" > "$CONSOLE_IN"
    ;;
*)
    sed -n '2,13p' "$0"
    exit 1
    ;;
esac
