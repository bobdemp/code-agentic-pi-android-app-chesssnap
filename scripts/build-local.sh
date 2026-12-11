#!/usr/bin/env bash
# Builds ChessSnap locally: the debug APK, the signed release APK, or the Play-ready bundle.
#
# The release targets read their signing material from a gitignored `keystore.properties` at the
# repository root and refuse to build without it: a release signed with the debug key, or not signed
# at all, is worse than no release (ADR-0006). `app/docs/RELEASE.md` records the one-time keystore
# step and its custody.
#
# Never runs sdkmanager, accepts a licence, or downloads an SDK package (ADR-0004): the two packages
# this build needs must already be installed, and a missing one is one readable error.

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GRADLEW="$REPO_ROOT/gradlew"
KEYSTORE_PROPERTIES="$REPO_ROOT/keystore.properties"

usage() {
  cat <<'EOF'
usage: scripts/build-local.sh <target>

targets:
  debug        an installable debug APK
  release-apk  a release APK signed with the upload keystore, for sideloading
  release-aab  a release AAB signed with the upload keystore, for Play

The release targets need the gitignored keystore.properties at the repository root.
See app/docs/RELEASE.md for the keystore's one-time generation and its custody.
EOF
}

# The Gradle task each target runs.
target_task() {
  case "$1" in
    debug) printf 'assembleDebug\n' ;;
    release-apk) printf 'assembleRelease\n' ;;
    release-aab) printf 'bundleRelease\n' ;;
    *) return 1 ;;
  esac
}

error() {
  printf 'build-local: %s\n' "$*" >&2
}

# The value of one key in a properties file, trimmed of the whitespace around the separator and of
# an editor's CRLF. Gradle reads the same file with Properties.load and trims its values, so the two
# readers agree on what a complete file states. A value that needs continuation lines or escapes is
# a sign the file is being used for something other than what the handover notes describe.
read_property() {
  local file=$1 key=$2
  sed -n "s/^[[:space:]]*${key}[[:space:]]*=[[:space:]]*//p" "$file" \
    | tail -n 1 | tr -d '\r' | sed 's/[[:space:]]*$//'
}

# A storeFile is absolute, relative to the repository root, or starts with `~` for the owner's home:
# the keystore lives outside the repository, so an absolute path is the normal case.
resolve_store_file() {
  local value=$1
  if [[ "$value" == "~" ]]; then
    value="$HOME"
  elif [[ "$value" == "~/"* ]]; then
    value="$HOME/${value:2}"
  fi
  if [[ "$value" != /* ]]; then
    value="$REPO_ROOT/$value"
  fi
  printf '%s\n' "$value"
}

# Refuses a release without usable signing material, before Gradle is asked to build anything.
# On success the SIGNING_* globals hold the path and the identity the caller verifies the artefact
# against afterwards. keyPassword is checked for presence but not kept here: Gradle signs with it.
require_keystore() {
  local file=${1:-$KEYSTORE_PROPERTIES}
  local key value missing=()

  if [[ ! -f "$file" ]]; then
    error "no keystore.properties at $file, so a release would be unsigned." \
      "A release signed with the wrong key is worse than no release." \
      "Generate the upload keystore once and write its path and passwords there;" \
      "app/docs/RELEASE.md records the command and its custody."
    return 1
  fi

  for key in storeFile storePassword keyAlias keyPassword; do
    value="$(read_property "$file" "$key")"
    if [[ -z "$value" ]]; then
      missing+=("$key")
    else
      case "$key" in
        storeFile) SIGNING_STORE_FILE="$(resolve_store_file "$value")" ;;
        storePassword) SIGNING_STORE_PASSWORD="$value" ;;
        keyAlias) SIGNING_KEY_ALIAS="$value" ;;
        keyPassword) ;; # Gradle signs with it; this script only needs it stated.
      esac
    fi
  done

  if [[ "${#missing[@]}" -gt 0 ]]; then
    error "$file does not state ${missing[*]}." \
      "app/docs/RELEASE.md shows the four fields a release needs."
    return 1
  fi

  if [[ ! -f "$SIGNING_STORE_FILE" ]]; then
    error "$file names $SIGNING_STORE_FILE, which is not a file." \
      "The keystore stays outside the repository and must be backed up:" \
      "without it the owner cannot sign an update."
    return 1
  fi
}

# Finds the apksigner that matches the installed SDK: the PATH first, then the newest build-tools.
find_apksigner() {
  local candidate sdk
  if [[ -n "${APKSIGNER:-}" && -x "${APKSIGNER}" ]]; then
    printf '%s\n' "$APKSIGNER"
    return 0
  fi
  if candidate="$(command -v apksigner)" && [[ -n "$candidate" ]]; then
    printf '%s\n' "$candidate"
    return 0
  fi
  sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  [[ -n "$sdk" ]] || return 1
  candidate="$(find "$sdk/build-tools" -maxdepth 2 -name apksigner -type f 2>/dev/null | sort -V | tail -n 1)"
  [[ -n "$candidate" ]] || return 1
  printf '%s\n' "$candidate"
}

# apksigner and keytool print a SHA-256 digest differently: one lower-case and bare, the other
# upper-case with colons. One normal form lets the two be compared.
normalise_sha256() {
  tr -d ':' | tr '[:upper:]' '[:lower:]'
}

# The SHA-256 fingerprint of the certificate behind one alias, lower-case and without colons so it
# can be compared with what apksigner and keytool print. The password goes in on stdin, not on the
# command line, so it does not appear in this machine's process list.
expected_signer_sha256() {
  local keystore=$1 alias=$2 password=$3 fingerprint
  if ! fingerprint="$(printf '%s\n' "$password" | keytool -list -v -keystore "$keystore" -alias "$alias" 2>/dev/null \
    | sed -n 's/.*SHA256: //p' | head -n 1 | normalise_sha256)"; then
    return 1
  fi
  [[ -n "$fingerprint" ]] || return 1
  printf '%s\n' "$fingerprint"
}

# The one refusal both release formats share: no signer is as wrong as the wrong signer.
require_upload_signer() {
  local artefact=$1 expected=$2 actual=$3
  if [[ -z "$actual" ]]; then
    error "$artefact has no signer certificate; the release is not signed"
    return 1
  fi
  if [[ "$actual" != "$expected" ]]; then
    error "$artefact is signed with a different key than the upload keystore" \
      "(expected $expected, found $actual)." \
      "A release signed with the wrong key is worse than no release."
    return 1
  fi
}

# Refuses an APK that apksigner will not accept, and one signed by a key other than the upload key.
# A release signed with the debug key is not a release, so the fingerprint is checked, not just the
# presence of a signature.
verify_apk_signature() {
  local apk=$1 expected=$2 apksigner output actual
  if [[ ! -f "$apk" ]]; then
    error "no APK at $apk to verify"
    return 1
  fi
  if ! apksigner="$(find_apksigner)"; then
    error "could not find apksigner; install the Android SDK build-tools, or set APKSIGNER to it"
    return 1
  fi
  if ! output="$("$apksigner" verify --min-sdk-version 26 --print-certs "$apk" 2>&1)"; then
    error "$apk is not signed by a key Android accepts: $output"
    return 1
  fi
  actual="$(printf '%s\n' "$output" \
    | sed -n 's/.*certificate SHA-256 digest: //p' | head -n 1 | normalise_sha256)"
  require_upload_signer "$apk" "$expected" "$actual"
}

# The AAB equivalent: jarsigner verifies the JAR signature, keytool says which certificate made it.
verify_aab_signature() {
  local aab=$1 expected=$2 output actual
  if [[ ! -f "$aab" ]]; then
    error "no AAB at $aab to verify"
    return 1
  fi
  if ! output="$(LC_ALL=C jarsigner -verify "$aab" 2>&1)" || ! grep -q '^jar verified\.$' <<<"$output"; then
    error "$aab is not signed, or its signature does not verify: $output"
    return 1
  fi
  # An unreadable certificate is the "no signer" case, not a reason to exit before it is reported.
  if ! actual="$(keytool -printcert -jarfile "$aab" 2>/dev/null \
    | sed -n 's/.*SHA256: //p' | head -n 1 | normalise_sha256)"; then
    actual=""
  fi
  require_upload_signer "$aab" "$expected" "$actual"
}

# The two packages the build needs are already installed: a build that would fetch or licence an SDK
# package fails here instead, because that is work no local build may do (ADR-0004). The SDK is the one
# Gradle would use — the environment, or sdk.dir in local.properties. When neither says where it is,
# Gradle has the better message; this check does not invent a refusal for a build Gradle can run.
require_android_sdk() {
  local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" relative
  if [[ -z "$sdk" && -f "$REPO_ROOT/local.properties" ]]; then
    sdk="$(read_property "$REPO_ROOT/local.properties" 'sdk.dir')"
  fi
  if [[ -z "$sdk" ]]; then
    return 0
  fi
  for relative in platforms/android-37.1/android.jar build-tools/37.0.0/apksigner; do
    if [[ ! -e "$sdk/$relative" ]]; then
      error "the Android SDK at $sdk is missing $relative." \
        "Install platform 37.1 and build-tools 37.0.0 first:" \
        "this script never runs sdkmanager, accepts a licence, or downloads an SDK package."
      return 1
    fi
  done
}

# One artefact matching a pattern, never an excluded one. A release is only ever the signed file:
# if the only thing there is an unsigned APK, that is a failure to report, not a path to print.
find_one_artefact() {
  local directory=$1 pattern=$2 exclude=$3 description=$4
  local -a found=()
  local file
  while IFS= read -r file; do
    if [[ -n "$exclude" ]]; then
      case "$(basename "$file")" in
        $exclude) continue ;;
      esac
    fi
    found+=("$file")
  done < <(find "$directory" -maxdepth 1 -type f -name "$pattern" 2>/dev/null | sort)

  if [[ "${#found[@]}" -eq 0 ]]; then
    error "the build finished but produced no $description in $directory."
    if [[ -n "$exclude" ]]; then
      error "A release signed with the wrong key is worse than no release," \
        "so an unsigned file is never printed as one."
    fi
    return 1
  fi
  if [[ "${#found[@]}" -gt 1 ]]; then
    error "expected one $description in $directory, found ${found[*]}." \
      "Remove the stale files and build again."
    return 1
  fi
  printf '%s\n' "${found[0]}"
}

# Where the build puts a target's artefact.
artefact_path() {
  local target=$1
  case "$target" in
    debug) find_one_artefact "$REPO_ROOT/app/build/outputs/apk/debug" '*.apk' '' 'debug APK' ;;
    release-apk)
      find_one_artefact "$REPO_ROOT/app/build/outputs/apk/release" '*.apk' '*-unsigned.apk' 'release APK'
      ;;
    release-aab) find_one_artefact "$REPO_ROOT/app/build/outputs/bundle/release" '*.aab' '' 'release AAB' ;;
    *) return 1 ;;
  esac
}

main() {
  if [[ "$#" -ne 1 ]]; then
    error "one target is required"
    usage >&2
    return 2
  fi

  local target=$1 task artefact expected
  if ! task="$(target_task "$target")"; then
    error "unknown target '$target'"
    usage >&2
    return 2
  fi

  # Before Gradle, not after: a release with no signing material never starts, so no unsigned file is
  # left in build/outputs for someone to pick up and ship by mistake.
  if [[ "$target" != debug ]]; then
    require_keystore || return 1
  fi
  require_android_sdk || return 1

  ( cd "$REPO_ROOT" && "$GRADLEW" "$task" --console=plain ) || return 1

  artefact="$(artefact_path "$target")" || return 1

  if [[ "$target" != debug ]]; then
    expected="$(expected_signer_sha256 "$SIGNING_STORE_FILE" "$SIGNING_KEY_ALIAS" "$SIGNING_STORE_PASSWORD")" || {
      error "could not read the certificate for $SIGNING_KEY_ALIAS from $SIGNING_STORE_FILE"
      return 1
    }
    case "$artefact" in
      *.apk) verify_apk_signature "$artefact" "$expected" || return 1 ;;
      *.aab) verify_aab_signature "$artefact" "$expected" || return 1 ;;
    esac
    printf 'signature verified against the upload key %s\n' "$SIGNING_KEY_ALIAS"
  fi

  printf 'artefact: %s\n' "$artefact"
}

# Strict flags belong to being run, not to being sourced: the tests source these functions and check
# their exit statuses, which -e would turn into an early exit.
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  set -euo pipefail
  main "$@"
fi
