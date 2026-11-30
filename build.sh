#!/bin/bash
# Build helper. Usage: ./build.sh :app:assembleRelease
# Machine-specific settings (JAVA_HOME, ANDROID_HOME, GRADLE_PROXY=host:port) can go in local.build.env.
cd "$(dirname "$0")" || exit 1
[ -f local.build.env ] && . ./local.build.env
[ -n "$JAVA_HOME" ] && export JAVA_HOME
[ -n "$ANDROID_HOME" ] && export ANDROID_HOME
args=()
if [ -n "$GRADLE_PROXY" ]; then
  h=${GRADLE_PROXY%:*}; p=${GRADLE_PROXY##*:}
  args+=(-Dhttp.proxyHost="$h" -Dhttp.proxyPort="$p" -Dhttps.proxyHost="$h" -Dhttps.proxyPort="$p")
fi
exec ./gradlew "${args[@]}" -Dorg.gradle.jvmargs=-Xmx4g "$@"
