#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  for c in "${JAVA_HOME_17_X64:-}" "$HOME"/workspace/tools/jdk-17*/; do
    [ -n "$c" ] && [ -x "${c%/}/bin/javac" ] && JAVA_HOME="${c%/}" && break
  done
fi
export JAVA_HOME="${JAVA_HOME:-$(dirname "$(dirname "$(command -v javac)")")}"
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$OUT" \
  app/src/main/java/id/hozinking/ytplayer/HistoryLogic.java \
  app/src/main/java/id/hozinking/ytplayer/OrientationLogic.java \
  app/src/main/java/id/hozinking/ytplayer/StreamLogic.java \
  tests/HistoryOrientationTest.java
"$JAVA_HOME/bin/java" -cp "$OUT" id.hozinking.ytplayer.HistoryOrientationTest
