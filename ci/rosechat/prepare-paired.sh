#!/usr/bin/env bash
# Prefer the successful exact-source RoseChat build, without trusting an
# unpinned download. An expired or inaccessible artifact falls back to source.
set -euo pipefail
: "${ROSECHAT_PAIRED_REF:?missing RoseChat revision}"
out="$GITHUB_WORKSPACE/libs/RoseChat-RC-2.jar"
scratch="$(mktemp -d)"
trap 'rm -rf -- "$scratch"' EXIT

from_artifact() {
  [[ "$ROSECHAT_PAIRED_REF" == 298c6434dff25d791f4782b163d484e4c4f0b31b ]] || return 1
  [[ -n "${ROSECHAT_ARTIFACT_TOKEN:-}" ]] || return 1
  local zip="$scratch/rosechat.zip" filename
  curl --silent --show-error --fail --location --proto '=https' --proto-redir '=https' \
    --connect-timeout 8 --max-time 45 \
    --header "Authorization: Bearer $ROSECHAT_ARTIFACT_TOKEN" \
    --header 'Accept: application/vnd.github+json' \
    --output "$zip" \
    https://api.github.com/repos/FainNeito/Enthusia-RoseChat/actions/artifacts/17286032890/zip || return 1
  echo "55259b6536c1cb2fdf6b16d49f9bb44a81331855ef29520d30d93034766517d4  $zip" \
    | sha256sum --check --status || return 1
  filename="$(unzip -Z1 "$zip")" || return 1
  [[ "$filename" =~ ^RoseChat-[A-Za-z0-9._-]+\.jar$ ]] || return 1
  unzip -p "$zip" "$filename" > "$scratch/rosechat.jar" || return 1
}

if from_artifact; then
  echo "Using verified RoseChat artifact for $ROSECHAT_PAIRED_REF"
else
  echo "Verified RoseChat artifact unavailable; building the exact source pin"
  git init -q "$scratch/rosechat"
  (
    cd "$scratch/rosechat"
    git remote add origin https://github.com/FainNeito/Enthusia-RoseChat.git
    git fetch --no-tags --depth=1 origin "$ROSECHAT_PAIRED_REF"
    git -c advice.detachedHead=false checkout --detach FETCH_HEAD
    [[ "$(git rev-parse HEAD)" == "$ROSECHAT_PAIRED_REF" ]]
    chmod +x gradlew
    JAVA_HOME="$JAVA_HOME_21_X64" PATH="$JAVA_HOME_21_X64/bin:$PATH" \
      ./gradlew -I "$GITHUB_WORKSPACE/ci/rosechat/simpleclans.init.gradle" shadowJar --no-daemon
    shopt -s nullglob
    jars=(build/libs/RoseChat-*.jar)
    [[ "${#jars[@]}" == 1 ]]
    cp "${jars[0]}" "$scratch/rosechat.jar"
  )
fi
jar tf "$scratch/rosechat.jar" > "$scratch/jar-entries"
grep -Fxq 'dev/rosewood/rosechat/hook/channel/rosechat/RoseChatChannel$AcceptedPrivateChat.class' "$scratch/jar-entries"
mkdir -p "$GITHUB_WORKSPACE/libs"
cp "$scratch/rosechat.jar" "$out"
