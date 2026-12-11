#!/usr/bin/env bash
# Tests for scripts/build-local.sh.
#
# The script is a seam of its own: the three targets are its interface, and the release targets
# promise two things a build can quietly get wrong — that the signing material is present, and that
# the artefact it prints really is signed by that keystore. These tests drive those promises without
# building an app, so they are seconds, not minutes.
# No -e: the assertions capture commands that are expected to fail, and check their status.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# Sourcing the script defines its functions but must not run a target.
# shellcheck source=build-local.sh
source "$ROOT/scripts/build-local.sh"

SCRATCH="$ROOT/build/test-build-local"
FAILURES=0

UPLOAD_KEYSTORE=""
UPLOAD_KEY_ALIAS=chesssnap-upload
UPLOAD_STORE_PASSWORD=store-secret
OTHER_KEYSTORE=""
OTHER_KEY_ALIAS=chesssnap-other
OTHER_STORE_PASSWORD=other-secret
APKSIGNER_TOOL=""

setup() {
  local tool
  for tool in keytool jarsigner jar zip; do
    command -v "$tool" >/dev/null 2>&1 || {
      printf 'FAIL: %s is required to run these tests\n' "$tool" >&2
      exit 1
    }
  done

  rm -rf "$SCRATCH"
  mkdir -p "$SCRATCH"

  # An ephemeral upload keystore for the signing checks. It is generated under build/, which git
  # ignores: the tests never touch the owner's real keystore, and never write one into the repo.
  UPLOAD_KEYSTORE="$SCRATCH/upload.jks"
  keytool -genkeypair \
    -keystore "$UPLOAD_KEYSTORE" \
    -storepass "$UPLOAD_STORE_PASSWORD" \
    -keypass "$UPLOAD_STORE_PASSWORD" \
    -alias "$UPLOAD_KEY_ALIAS" \
    -dname "CN=ChessSnap Test Upload, O=ChessSnap" \
    -keyalg RSA -keysize 2048 -validity 10000 -storetype PKCS12 >/dev/null 2>&1

  OTHER_KEYSTORE="$SCRATCH/other.jks"
  keytool -genkeypair \
    -keystore "$OTHER_KEYSTORE" \
    -storepass "$OTHER_STORE_PASSWORD" \
    -keypass "$OTHER_STORE_PASSWORD" \
    -alias "$OTHER_KEY_ALIAS" \
    -dname "CN=Some Other Key, O=ChessSnap" \
    -keyalg RSA -keysize 2048 -validity 10000 -storetype PKCS12 >/dev/null 2>&1

  APKSIGNER_TOOL="$(find_apksigner)" || {
    printf 'FAIL: apksigner not found; the signature tests cannot run\n' >&2
    exit 1
  }
}

fail() {
  printf 'FAIL: %s\n' "$1" >&2
  FAILURES=$((FAILURES + 1))
}

pass() {
  printf 'ok: %s\n' "$1"
}

# assert_status <expected> <actual> <name>
assert_status() {
  if [[ "$1" -eq "$2" ]]; then pass "$3"; else fail "$3 (expected status $1, got $2)"; fi
}

# assert_contains <haystack> <needle> <name>
assert_contains() {
  if [[ "$1" == *"$2"* ]]; then pass "$3"; else fail "$3 (expected to find '$2' in: $1)"; fi
}

# assert_absent <haystack> <needle> <name>
assert_absent() {
  if [[ "$1" != *"$2"* ]]; then pass "$3"; else fail "$3 (did not expect '$2' in: $1)"; fi
}

# assert_file <path> <name>
assert_file() {
  if [[ -f "$1" ]]; then pass "$2"; else fail "$2 (expected file $1)"; fi
}

# --- The target names are the interface -------------------------------------------------------

test_usage_names_every_target() {
  local output status
  output="$(usage 2>&1)"
  status=$?
  assert_status 0 "$status" "usage exits 0 when asked for it"
  assert_contains "$output" "debug" "usage names the debug target"
  assert_contains "$output" "release-apk" "usage names the release-apk target"
  assert_contains "$output" "release-aab" "usage names the release-aab target"
}

test_each_target_maps_to_one_gradle_task() {
  local task status
  task="$(target_task debug)"; status=$?
  assert_status 0 "$status" "debug maps to a task"
  assert_contains "$task" "assembleDebug" "debug assembles the debug APK"

  task="$(target_task release-apk)"; status=$?
  assert_status 0 "$status" "release-apk maps to a task"
  assert_contains "$task" "assembleRelease" "release-apk assembles the signed APK"

  task="$(target_task release-aab)"; status=$?
  assert_status 0 "$status" "release-aab maps to a task"
  assert_contains "$task" "bundleRelease" "release-aab builds the Play bundle"
}

test_unknown_target_is_refused() {
  local status
  target_task "ship-it" >/dev/null 2>&1
  status=$?
  assert_status 1 "$status" "an unknown target is refused"
}

# --- Signature verification -------------------------------------------------------------------

# A tiny archive standing in for an APK or an AAB: the signature tools care about the container,
# not about the app, so a signed one is enough to prove the verification passes and fails.
make_apk() {
  local out=$1
  mkdir -p "$SCRATCH/apk"
  printf 'manifest' > "$SCRATCH/apk/AndroidManifest.xml"
  (cd "$SCRATCH/apk" && zip -q -FS "$out" AndroidManifest.xml)
}

make_aab() {
  local out=$1
  mkdir -p "$SCRATCH/aab"
  printf 'bundle' > "$SCRATCH/aab/BundleConfig.pb"
  (cd "$SCRATCH/aab" && jar cf "$out" BundleConfig.pb)
}

test_apk_signed_by_the_upload_key_is_verified() {
  local unsigned="$SCRATCH/unsigned.apk" signed="$SCRATCH/signed.apk"
  local apksigner status expected
  make_apk "$unsigned"
  apksigner="$(find_apksigner)"
  "$apksigner" sign --min-sdk-version 26 --ks "$UPLOAD_KEYSTORE" \
    --ks-pass "pass:$UPLOAD_STORE_PASSWORD" --key-pass "pass:$UPLOAD_STORE_PASSWORD" \
    --ks-key-alias "$UPLOAD_KEY_ALIAS" --out "$signed" "$unsigned" >/dev/null 2>&1
  expected="$(expected_signer_sha256 "$UPLOAD_KEYSTORE" "$UPLOAD_KEY_ALIAS" "$UPLOAD_STORE_PASSWORD")"
  verify_apk_signature "$signed" "$expected"
  status=$?
  assert_status 0 "$status" "an APK signed by the upload key verifies"
}

test_apk_signed_by_another_key_is_refused() {
  local unsigned="$SCRATCH/unsigned-other.apk" signed="$SCRATCH/signed-other.apk"
  local apksigner output status expected
  make_apk "$unsigned"
  apksigner="$(find_apksigner)"
  "$apksigner" sign --min-sdk-version 26 --ks "$OTHER_KEYSTORE" \
    --ks-pass "pass:$OTHER_STORE_PASSWORD" --key-pass "pass:$OTHER_STORE_PASSWORD" \
    --ks-key-alias "$OTHER_KEY_ALIAS" --out "$signed" "$unsigned" >/dev/null 2>&1
  expected="$(expected_signer_sha256 "$UPLOAD_KEYSTORE" "$UPLOAD_KEY_ALIAS" "$UPLOAD_STORE_PASSWORD")"
  output="$(verify_apk_signature "$signed" "$expected" 2>&1)"
  status=$?
  assert_status 1 "$status" "an APK signed by another key is refused"
  assert_contains "$output" "different key" "the refusal says the key is different"
}

test_unsigned_apk_is_refused() {
  local unsigned="$SCRATCH/not-signed.apk" output status
  make_apk "$unsigned"
  output="$(verify_apk_signature "$unsigned" "00" 2>&1)"
  status=$?
  assert_status 1 "$status" "an unsigned APK is refused"
  assert_contains "$output" "not signed" "the refusal says the APK is not signed"
}

test_aab_signed_by_the_upload_key_is_verified() {
  local unsigned="$SCRATCH/unsigned.aab" signed="$SCRATCH/signed.aab"
  local status expected
  make_aab "$unsigned"
  jarsigner -keystore "$UPLOAD_KEYSTORE" -storepass "$UPLOAD_STORE_PASSWORD" \
    -keypass "$UPLOAD_STORE_PASSWORD" "$unsigned" "$UPLOAD_KEY_ALIAS" >/dev/null 2>&1
  mv "$unsigned" "$signed"
  expected="$(expected_signer_sha256 "$UPLOAD_KEYSTORE" "$UPLOAD_KEY_ALIAS" "$UPLOAD_STORE_PASSWORD")"
  verify_aab_signature "$signed" "$expected"
  status=$?
  assert_status 0 "$status" "an AAB signed by the upload key verifies"
}

test_aab_signed_by_another_key_is_refused() {
  local unsigned="$SCRATCH/unsigned-other.aab" signed="$SCRATCH/signed-other.aab"
  local output status expected
  make_aab "$unsigned"
  jarsigner -keystore "$OTHER_KEYSTORE" -storepass "$OTHER_STORE_PASSWORD" \
    -keypass "$OTHER_STORE_PASSWORD" "$unsigned" "$OTHER_KEY_ALIAS" >/dev/null 2>&1
  mv "$unsigned" "$signed"
  expected="$(expected_signer_sha256 "$UPLOAD_KEYSTORE" "$UPLOAD_KEY_ALIAS" "$UPLOAD_STORE_PASSWORD")"
  output="$(verify_aab_signature "$signed" "$expected" 2>&1)"
  status=$?
  assert_status 1 "$status" "an AAB signed by another key is refused"
  assert_contains "$output" "different key" "the AAB refusal says the key is different"
}

test_unsigned_aab_is_refused() {
  local unsigned="$SCRATCH/not-signed.aab" output status
  make_aab "$unsigned"
  output="$(verify_aab_signature "$unsigned" "00" 2>&1)"
  status=$?
  assert_status 1 "$status" "an unsigned AAB is refused"
  assert_contains "$output" "not signed" "the AAB refusal says it is not signed"
}

test_keystore_properties_tolerate_crlf_and_spaces() {
  local file status
  file="$SCRATCH/crlf.properties"
  printf 'storeFile = %s \r\nstorePassword = store-secret \r\nkeyAlias = chesssnap-upload\r\nkeyPassword = store-secret\r\n' \
    "$SCRATCH/upload.jks" > "$file"
  require_keystore "$file" >/dev/null 2>&1
  status=$?
  assert_status 0 "$status" "keystore.properties with CRLF and spaces is accepted"
  assert_contains "$SIGNING_STORE_FILE" "$SCRATCH/upload.jks" "the path survives CRLF like Gradle's reader"
}

# --- Artefact discovery: one signed file, never an unsigned or ambiguous one ---------------------

test_one_matching_artefact_is_returned() {
  local directory="$SCRATCH/one" output status
  mkdir -p "$directory"
  : > "$directory/app-release.apk"
  output="$(find_one_artefact "$directory" '*.apk' '*-unsigned.apk' 'release APK' 2>&1)"
  status=$?
  assert_status 0 "$status" "one matching artefact is found"
  assert_contains "$output" "$directory/app-release.apk" "the found path is printed"
}

test_an_unsigned_only_artefact_is_refused() {
  local directory="$SCRATCH/unsigned-only" output status
  mkdir -p "$directory"
  : > "$directory/app-release-unsigned.apk"
  output="$(find_one_artefact "$directory" '*.apk' '*-unsigned.apk' 'release APK' 2>&1)"
  status=$?
  assert_status 1 "$status" "an unsigned-only release output is refused, not printed"
  assert_contains "$output" "unsigned file is never printed" "the refusal says why"
}

test_two_artefacts_are_refused() {
  local directory="$SCRATCH/two" output status
  mkdir -p "$directory"
  : > "$directory/app-release.apk"
  : > "$directory/app-release-split.apk"
  output="$(find_one_artefact "$directory" '*.apk' '*-unsigned.apk' 'release APK' 2>&1)"
  status=$?
  assert_status 1 "$status" "two candidate artefacts are refused"
  assert_contains "$output" "expected one" "the refusal says it wanted one artefact"
}

# --- The release targets never build unsigned --------------------------------------------------

test_release_without_keystore_properties_fails_actionably() {
  local output status
  output="$(require_keystore "$SCRATCH/no-such-keystore.properties" 2>&1)"
  status=$?
  assert_status 1 "$status" "a release with no keystore.properties is refused"
  assert_contains "$output" "keystore.properties" "the refusal names the missing file"
  assert_contains "$output" "app/docs/RELEASE.md" "the refusal points at the handover notes"
}

test_keystore_properties_must_state_every_field() {
  local file output status
  file="$SCRATCH/incomplete.properties"
  cat > "$file" <<PROPERTIES
storeFile=$SCRATCH/upload.jks
storePassword=store-secret
PROPERTIES
  output="$(require_keystore "$file" 2>&1)"
  status=$?
  assert_status 1 "$status" "keystore.properties missing fields is refused"
  assert_contains "$output" "keyAlias" "the refusal names keyAlias"
  assert_contains "$output" "keyPassword" "the refusal names keyPassword"
}

test_keystore_properties_must_name_a_real_keystore() {
  local file output status
  file="$SCRATCH/absent-store.properties"
  cat > "$file" <<PROPERTIES
storeFile=$SCRATCH/not-there.jks
storePassword=store-secret
keyAlias=chesssnap-upload
keyPassword=key-secret
PROPERTIES
  output="$(require_keystore "$file" 2>&1)"
  status=$?
  assert_status 1 "$status" "a storeFile that does not exist is refused"
  assert_contains "$output" "$SCRATCH/not-there.jks" "the refusal names the keystore path"
}

test_complete_keystore_properties_are_accepted() {
  local file status
  file="$SCRATCH/complete.properties"
  cat > "$file" <<PROPERTIES
storeFile=$SCRATCH/upload.jks
storePassword=store-secret
keyAlias=chesssnap-upload
keyPassword=store-secret
PROPERTIES
  require_keystore "$file" >/dev/null 2>&1
  status=$?
  assert_status 0 "$status" "complete keystore.properties is accepted"
  assert_contains "$SIGNING_STORE_FILE" "$SCRATCH/upload.jks" "the keystore path is what the file states"
  assert_contains "$SIGNING_KEY_ALIAS" "chesssnap-upload" "the key alias is what the file states"
}

# --- The command line fails before Gradle when a release cannot be signed ---------------------

# A stand-in checkout: the script under test, a `gradlew` that records what it was asked to do, and
# a minimal SDK tree, so no test depends on this machine's SDK or on a real build.
make_fake_repo() {
  local repo="$SCRATCH/fake-repo"
  rm -rf "$repo"
  mkdir -p "$repo/scripts"
  cp "$ROOT/scripts/build-local.sh" "$repo/scripts/build-local.sh"
  cat > "$repo/gradlew" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "$(dirname "$0")/gradle-invocations.txt"
exit "${STUB_GRADLE_STATUS:-0}"
STUB
  chmod +x "$repo/gradlew"

  mkdir -p "$repo/fake-sdk/platforms/android-37.1" "$repo/fake-sdk/build-tools/37.0.0"
  : > "$repo/fake-sdk/platforms/android-37.1/android.jar"
  printf '#!/usr/bin/env bash\nexit 0\n' > "$repo/fake-sdk/build-tools/37.0.0/apksigner"
  chmod +x "$repo/fake-sdk/build-tools/37.0.0/apksigner"

  mkdir -p "$repo/app/build/outputs/apk/debug"
  : > "$repo/app/build/outputs/apk/debug/app-debug.apk"
  printf '%s\n' "$repo"
}

test_release_apk_without_keystore_fails_before_gradle() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" release-apk 2>&1)"
  status=$?
  assert_status 1 "$status" "release-apk with no keystore fails"
  assert_contains "$output" "keystore.properties" "the failure says what is missing"
  assert_contains "$output" "app/docs/RELEASE.md" "the failure points at the handover notes"
  if [[ -f "$repo/gradle-invocations.txt" ]]; then
    fail "Gradle was asked to build a release with no keystore"
  else
    pass "Gradle is never asked to build an unsigned release"
  fi
}

test_release_aab_without_keystore_fails_before_gradle() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" release-aab 2>&1)"
  status=$?
  assert_status 1 "$status" "release-aab with no keystore fails"
  if [[ -f "$repo/gradle-invocations.txt" ]]; then
    fail "Gradle was asked to build a bundle with no keystore"
  else
    pass "Gradle is never asked to build an unsigned bundle"
  fi
}

test_debug_needs_no_keystore_and_prints_its_artefact() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" debug 2>&1)"
  status=$?
  assert_status 0 "$status" "debug builds without a keystore"
  assert_contains "$output" "artefact:" "debug prints its artefact"
  assert_contains "$output" "app-debug.apk" "debug prints the debug APK path"
  assert_contains "$(cat "$repo/gradle-invocations.txt")" "assembleDebug" "debug runs assembleDebug"
}

test_a_missing_sdk_package_is_one_readable_error() {
  local repo output status
  repo="$(make_fake_repo)"
  rm "$repo/fake-sdk/platforms/android-37.1/android.jar"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" debug 2>&1)"
  status=$?
  assert_status 1 "$status" "a missing SDK package fails the build"
  assert_contains "$output" "platforms/android-37.1/android.jar" "the failure names the missing package"
  assert_contains "$output" "sdkmanager" "the failure says the script will not download it"
}

test_a_checkout_without_an_sdk_variable_is_left_to_gradle() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(env -u ANDROID_HOME -u ANDROID_SDK_ROOT "$repo/scripts/build-local.sh" debug 2>&1)"
  status=$?
  assert_status 0 "$status" "no SDK variable is not a refusal; Gradle decides"
  assert_contains "$output" "app-debug.apk" "the target still reaches its artefact"
}

test_sdk_dir_in_local_properties_is_checked() {
  local repo output status
  repo="$(make_fake_repo)"
  printf 'sdk.dir=%s\n' "$repo/fake-sdk" > "$repo/local.properties"
  rm "$repo/fake-sdk/platforms/android-37.1/android.jar"
  output="$(env -u ANDROID_HOME -u ANDROID_SDK_ROOT "$repo/scripts/build-local.sh" debug 2>&1)"
  status=$?
  assert_status 1 "$status" "sdk.dir is used when the environment is not set"
  assert_contains "$output" "platforms/android-37.1/android.jar" "the missing package is named"
}

test_no_target_prints_usage() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" 2>&1)"
  status=$?
  assert_status 2 "$status" "no target is a usage error"
  assert_contains "$output" "release-apk" "the usage error names the targets"
}

test_an_unknown_target_is_a_usage_error() {
  local repo output status
  repo="$(make_fake_repo)"
  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" ship-it 2>&1)"
  status=$?
  assert_status 2 "$status" "an unknown target is a usage error"
  assert_contains "$output" "ship-it" "the usage error names the target it did not understand"
}

# --- A release only prints a path once its signature checks out -------------------------------

# A fake checkout that can sign: the keystore.properties the release targets read, and a Gradle
# stub that has already left the artefact this test wants the script to examine.
make_signing_fake_repo() {
  local repo
  repo="$(make_fake_repo)"
  cat > "$repo/keystore.properties" <<PROPERTIES
storeFile=$UPLOAD_KEYSTORE
storePassword=$UPLOAD_STORE_PASSWORD
keyAlias=$UPLOAD_KEY_ALIAS
keyPassword=$UPLOAD_STORE_PASSWORD
PROPERTIES
  printf '%s\n' "$repo"
}

test_release_apk_is_verified_before_its_path_is_printed() {
  local repo unsigned signed output status
  repo="$(make_signing_fake_repo)"
  mkdir -p "$repo/app/build/outputs/apk/release"
  unsigned="$SCRATCH/release-unsigned.apk"
  signed="$repo/app/build/outputs/apk/release/app-release.apk"
  make_apk "$unsigned"
  "$APKSIGNER_TOOL" sign --min-sdk-version 26 --ks "$UPLOAD_KEYSTORE" \
    --ks-pass "pass:$UPLOAD_STORE_PASSWORD" --key-pass "pass:$UPLOAD_STORE_PASSWORD" \
    --ks-key-alias "$UPLOAD_KEY_ALIAS" --out "$signed" "$unsigned" >/dev/null 2>&1

  output="$(APKSIGNER="$APKSIGNER_TOOL" ANDROID_HOME="$repo/fake-sdk" \
    "$repo/scripts/build-local.sh" release-apk 2>&1)"
  status=$?
  assert_status 0 "$status" "a correctly signed release APK is accepted"
  assert_contains "$output" "signature verified" "the script reports the signature check"
  assert_contains "$output" "artefact:" "the script prints the artefact path"
  assert_contains "$output" "app-release.apk" "the path is the signed release APK"
  assert_contains "$(cat "$repo/gradle-invocations.txt")" "assembleRelease" "release-apk runs assembleRelease"
}

test_release_apk_signed_with_the_wrong_key_prints_no_artefact() {
  local repo unsigned signed output status
  repo="$(make_signing_fake_repo)"
  mkdir -p "$repo/app/build/outputs/apk/release"
  unsigned="$SCRATCH/wrong-key-unsigned.apk"
  signed="$repo/app/build/outputs/apk/release/app-release.apk"
  make_apk "$unsigned"
  "$APKSIGNER_TOOL" sign --min-sdk-version 26 --ks "$OTHER_KEYSTORE" \
    --ks-pass "pass:$OTHER_STORE_PASSWORD" --key-pass "pass:$OTHER_STORE_PASSWORD" \
    --ks-key-alias "$OTHER_KEY_ALIAS" --out "$signed" "$unsigned" >/dev/null 2>&1

  output="$(APKSIGNER="$APKSIGNER_TOOL" ANDROID_HOME="$repo/fake-sdk" \
    "$repo/scripts/build-local.sh" release-apk 2>&1)"
  status=$?
  assert_status 1 "$status" "a release APK signed by the wrong key fails the target"
  assert_contains "$output" "different key" "the failure says the key is wrong"
  assert_absent "$output" "artefact:" "no artefact path is printed for a wrongly signed release"
}

test_release_aab_is_verified_before_its_path_is_printed() {
  local repo unsigned signed output status
  repo="$(make_signing_fake_repo)"
  mkdir -p "$repo/app/build/outputs/bundle/release"
  unsigned="$SCRATCH/release-unsigned.aab"
  signed="$repo/app/build/outputs/bundle/release/app-release.aab"
  make_aab "$unsigned"
  jarsigner -keystore "$UPLOAD_KEYSTORE" -storepass "$UPLOAD_STORE_PASSWORD" \
    -keypass "$UPLOAD_STORE_PASSWORD" "$unsigned" "$UPLOAD_KEY_ALIAS" >/dev/null 2>&1
  mv "$unsigned" "$signed"

  output="$(ANDROID_HOME="$repo/fake-sdk" "$repo/scripts/build-local.sh" release-aab 2>&1)"
  status=$?
  assert_status 0 "$status" "a correctly signed release AAB is accepted"
  assert_contains "$output" "signature verified" "the script reports the bundle's signature check"
  assert_contains "$output" "app-release.aab" "the path is the signed release bundle"
  assert_contains "$(cat "$repo/gradle-invocations.txt")" "bundleRelease" "release-aab runs bundleRelease"
}

# --- Runner -----------------------------------------------------------------------------------

run_test() {
  local name=$1
  printf '\n# %s\n' "$name"
  "$name"
}

setup
run_test test_usage_names_every_target
run_test test_each_target_maps_to_one_gradle_task
run_test test_unknown_target_is_refused
run_test test_release_without_keystore_properties_fails_actionably
run_test test_keystore_properties_must_state_every_field
run_test test_keystore_properties_must_name_a_real_keystore
run_test test_complete_keystore_properties_are_accepted
run_test test_keystore_properties_tolerate_crlf_and_spaces
run_test test_one_matching_artefact_is_returned
run_test test_an_unsigned_only_artefact_is_refused
run_test test_two_artefacts_are_refused
run_test test_apk_signed_by_the_upload_key_is_verified
run_test test_apk_signed_by_another_key_is_refused
run_test test_unsigned_apk_is_refused
run_test test_aab_signed_by_the_upload_key_is_verified
run_test test_aab_signed_by_another_key_is_refused
run_test test_unsigned_aab_is_refused
run_test test_release_apk_without_keystore_fails_before_gradle
run_test test_release_aab_without_keystore_fails_before_gradle
run_test test_debug_needs_no_keystore_and_prints_its_artefact
run_test test_a_missing_sdk_package_is_one_readable_error
run_test test_a_checkout_without_an_sdk_variable_is_left_to_gradle
run_test test_sdk_dir_in_local_properties_is_checked
run_test test_no_target_prints_usage
run_test test_an_unknown_target_is_a_usage_error
run_test test_release_apk_is_verified_before_its_path_is_printed
run_test test_release_apk_signed_with_the_wrong_key_prints_no_artefact
run_test test_release_aab_is_verified_before_its_path_is_printed

printf '\n'
if [[ "$FAILURES" -ne 0 ]]; then
  printf '%d failure(s)\n' "$FAILURES" >&2
  exit 1
fi
printf 'all build-local script tests passed\n'
