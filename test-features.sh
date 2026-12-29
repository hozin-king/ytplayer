#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
OUT="$(mktemp -d)"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$OUT" \
  app/src/main/java/id/hozinking/ytplayer/ThumbLogic.java \
  app/src/main/java/id/hozinking/ytplayer/FabLogic.java \
  app/src/main/java/id/hozinking/ytplayer/VideoFitLogic.java \
  tests/ThumbLogicTest.java tests/FabLogicTest.java tests/VideoFitLogicTest.java
"$JAVA_HOME/bin/java" -cp "$OUT" id.hozinking.ytplayer.ThumbLogicTest
"$JAVA_HOME/bin/java" -cp "$OUT" id.hozinking.ytplayer.FabLogicTest
"$JAVA_HOME/bin/java" -cp "$OUT" id.hozinking.ytplayer.VideoFitLogicTest
