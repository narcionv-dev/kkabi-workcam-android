#!/usr/bin/env bash
# kkabi-workcam-android CI 절차. GitHub Actions 워크플로우(.github/workflows/build-apk.yml)의 각 단계가
# 이 스크립트의 하위 명령을 부르고, 로컬에서도 같은 명령으로 확인할 수 있다.
#
#   bash ci/ci.sh sdk               Android SDK 플랫폼·빌드툴 설치 (CI 러너용)
#   bash ci/ci.sh prepare-signing   시크릿의 서명 번들을 풀어 keystore 복원, Gradle 서명값 준비
#   bash ci/ci.sh test              단위 테스트
#   bash ci/ci.sh build             debug·release APK 빌드
#   bash ci/ci.sh verify <keystore> release APK 서명 지문 확인(고정 키로 빌드했으면 기대값과 비교)
#
# 서명 번들(시크릿 ANDROID_SIGNING_BUNDLE_BASE64)은 workcam-release.jks + signing.properties 를
# tar.gz 로 묶어 base64 로 만든 것이다. 비밀번호는 저장소에 커밋하지 않고 이 시크릿으로만 들어온다.
set -euo pipefail

CMD="${1:-help}"
DEBUG_APK="app/build/outputs/apk/debug/app-debug.apk"
RELEASE_APK="app/build/outputs/apk/release/app-release.apk"
GRADLE_ARGS=(--no-daemon --stacktrace --warning-mode=summary)

log() { printf '%s\n' "$*"; }
fail() { log "::error title=$1::$2"; exit 1; }

case "$CMD" in
  sdk)
    SDKMANAGER="$(command -v sdkmanager || true)"
    if [ -z "$SDKMANAGER" ]; then
      SDKMANAGER="$(find "${ANDROID_HOME:-/usr/local/lib/android/sdk}/cmdline-tools" -name sdkmanager -type f | head -n 1)"
    fi
    log "sdkmanager: $SDKMANAGER"
    yes | "$SDKMANAGER" --licenses > /dev/null || true
    "$SDKMANAGER" --install "platforms;android-35" "build-tools;35.0.0"
    ;;

  prepare-signing)
    DIR="${RUNNER_TEMP:-/tmp}/signing"
    rm -rf "$DIR" && mkdir -p "$DIR"
    if [ -z "${ANDROID_SIGNING_BUNDLE_BASE64:-}" ]; then
      echo "keystore=" >> "${GITHUB_OUTPUT:-/dev/null}"
      log "::warning title=고정 서명 키 없음::ANDROID_SIGNING_BUNDLE_BASE64 시크릿이 비어 있어 새로 만든 debug 키로 서명합니다. 이 APK는 기존 앱 위에 업데이트 설치되지 않습니다."
      exit 0
    fi

    printf '%s' "$ANDROID_SIGNING_BUNDLE_BASE64" | base64 -d > "$DIR/bundle.tgz"
    tar -xzf "$DIR/bundle.tgz" -C "$DIR"

    STORE_PW="$(sed -n 's/^storePassword=//p' "$DIR/signing.properties")"
    KEY_PW="$(sed -n 's/^keyPassword=//p' "$DIR/signing.properties")"
    ALIAS="$(sed -n 's/^keyAlias=//p' "$DIR/signing.properties")"
    if [ -z "$STORE_PW" ] || [ -z "$ALIAS" ] || [ ! -f "$DIR/workcam-release.jks" ]; then
      fail "서명 번들 손상" "시크릿에서 keystore나 비밀번호를 읽지 못했습니다."
    fi
    echo "::add-mask::$STORE_PW"
    echo "::add-mask::$KEY_PW"

    if ! keytool -list -keystore "$DIR/workcam-release.jks" -storepass "$STORE_PW" -alias "$ALIAS" > /dev/null; then
      fail "서명 키 확인 실패" "시크릿의 keystore를 비밀번호로 열 수 없습니다."
    fi

    {
      echo "WORKCAM_KEYSTORE_PATH=$DIR/workcam-release.jks"
      echo "WORKCAM_KEYSTORE_PASSWORD=$STORE_PW"
      echo "WORKCAM_KEY_ALIAS=$ALIAS"
      echo "WORKCAM_KEY_PASSWORD=$KEY_PW"
    } >> "${GITHUB_ENV:-/dev/null}"
    echo "keystore=$DIR/workcam-release.jks" >> "${GITHUB_OUTPUT:-/dev/null}"
    log "고정 서명 keystore를 복원하고 keytool로 확인했습니다 ($(stat -c %s "$DIR/workcam-release.jks") bytes, alias $ALIAS)."
    ;;

  test)
    gradle testDebugUnitTest "${GRADLE_ARGS[@]}"
    ;;

  build)
    KEYSTORE_IN="${2:-}"
    if [ -n "$KEYSTORE_IN" ]; then
      log "고정 서명 키로 서명합니다: $KEYSTORE_IN"
    else
      log "서명 키가 없어 러너가 새로 만든 debug 키로 빌드합니다."
    fi
    gradle assembleDebug assembleRelease "${GRADLE_ARGS[@]}"
    ls -lh app/build/outputs/apk/debug/ app/build/outputs/apk/release/
    [ -f "$DEBUG_APK" ] || fail "APK 없음" "$DEBUG_APK 가 만들어지지 않았습니다."
    [ -f "$RELEASE_APK" ] || fail "APK 없음" "$RELEASE_APK 가 만들어지지 않았습니다."
    ;;

  verify)
    KEYSTORE="${2:-}"
    [ -f "$RELEASE_APK" ] || fail "APK 없음" "$RELEASE_APK 가 없습니다. build 단계를 먼저 돌린다."
    SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
    APKSIGNER="$(find "$SDK_ROOT/build-tools" -name apksigner -type f | sort -V | tail -n 1)"
    log "apksigner: $APKSIGNER"
    "$APKSIGNER" verify --print-certs --verbose "$RELEASE_APK" | tee signing-report.txt

    ACTUAL_SHA256="$(grep -iE 'certificate SHA-256 digest' signing-report.txt | head -n 1 | sed -E 's/.*digest: *//' | tr -d ' \r' | tr 'A-Z' 'a-z')"
    SIGNER_DN="$(grep -iE 'certificate DN' signing-report.txt | head -n 1 | sed -E 's/.*DN: *//' | tr -d '\r')"
    log "서명자: ${SIGNER_DN:-?} / SHA-256: ${ACTUAL_SHA256:-?}"
    if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
      {
        echo "### release APK 서명 정보"
        echo '```'
        grep -E 'Verifies|certificate DN|certificate SHA-256 digest' signing-report.txt || true
        echo '```'
        echo "- APK: $(basename "$RELEASE_APK") ($(stat -c %s "$RELEASE_APK") bytes)"
        echo "- SHA-256: $(sha256sum "$RELEASE_APK" | awk '{print $1}')"
        echo "- 빌드: run #${GITHUB_RUN_NUMBER:-local} (attempt ${GITHUB_RUN_ATTEMPT:-1})"
      } >> "$GITHUB_STEP_SUMMARY"
    fi

    if [ -n "$KEYSTORE" ]; then
      if [ "$ACTUAL_SHA256" = "${EXPECTED_SIGNING_SHA256:-}" ]; then
        log "✅ 고정 키 지문 일치: $ACTUAL_SHA256"
      else
        fail "서명 지문 불일치" "APK 지문($ACTUAL_SHA256)이 기대값(${EXPECTED_SIGNING_SHA256:-?})과 다릅니다."
      fi
    fi
    ;;

  *)
    sed -n '2,13p' "$0"
    exit 1
    ;;
esac
