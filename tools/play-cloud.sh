#!/usr/bin/env bash
# Play Phantom Client on a machine without a screen (e.g. a Claude Code cloud session).
#
# Starts a virtual display, runs Minecraft + Phantom on it (./gradlew runClient) and serves the
# screen as a web page (noVNC) on http://localhost:${PORT:-6080}. Open that page, or the app's
# preview pane, to see and control the game.
#
# Needs: xvfb, x11vnc, novnc, websockify (apt-get install -y xvfb x11vnc novnc websockify), Java 21.
# Ctrl+C stops everything.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PORT="${PORT:-6080}"
DISPLAY_NUM="${DISPLAY_NUM:-77}"
SIZE="${SIZE:-1280x720}"
WEB="$ROOT/build/novnc-web"
PIDS=()
cleanup() { for p in "${PIDS[@]}"; do kill "$p" 2>/dev/null || true; done; }
trap cleanup EXIT INT TERM

for tool in Xvfb x11vnc websockify; do
  command -v "$tool" >/dev/null || { echo "Missing $tool: apt-get install -y xvfb x11vnc novnc websockify"; exit 1; }
done

# Web root: the noVNC client plus an index page that connects immediately and scales to the pane.
mkdir -p "$WEB"
for f in /usr/share/novnc/*; do ln -sfn "$f" "$WEB/$(basename "$f")"; done
cat > "$WEB/index.html" <<HTML
<!doctype html><meta charset="utf-8"><title>Phantom Client</title>
<meta http-equiv="refresh" content="0; url=vnc.html?autoconnect=true&resize=scale&reconnect=true&show_dot=true">
HTML

echo "==> Virtual display :$DISPLAY_NUM ($SIZE)"
Xvfb ":$DISPLAY_NUM" -screen 0 "${SIZE}x24" -nolisten tcp > "$ROOT/build/xvfb.log" 2>&1 &
PIDS+=($!)
sleep 1
# VNC only listens on localhost; the web bridge is the only way in.
x11vnc -display ":$DISPLAY_NUM" -localhost -rfbport 5977 -forever -shared -nopw -quiet -noxdamage \
  > "$ROOT/build/x11vnc.log" 2>&1 &
PIDS+=($!)
websockify --web "$WEB" "$PORT" localhost:5977 > "$ROOT/build/websockify.log" 2>&1 &
PIDS+=($!)
echo "==> Screen available at http://localhost:$PORT"

echo "==> Starting Minecraft with Phantom (first start downloads assets; give it a minute)"
cd "$ROOT"
DISPLAY=":$DISPLAY_NUM" ./gradlew ${GRADLE_ARGS:-} :MinecraftIntegration:runClient \
  --args="--width ${SIZE%x*} --height ${SIZE#*x}"
