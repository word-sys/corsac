#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
set -a
# shellcheck source=../upstream.env
source "$REPO_ROOT/upstream.env"
set +a

GECKO_DIR="$REPO_ROOT/upstream/gecko"
if [[ ! -d "$GECKO_DIR" ]]; then
  echo "Missing $GECKO_DIR; run ./scripts/fetch-esr153.sh first." >&2
  exit 1
fi

run_grep() {
  local pattern="$1"
  shift
  local existing=()
  local p
  for p in "$@"; do
    if [[ -e "$GECKO_DIR/$p" ]]; then
      existing+=("$p")
    fi
  done
  if [[ "${#existing[@]}" -eq 0 ]]; then
    echo "(no target paths present)"
    return 0
  fi
  local out
  out="$(
    cd "$GECKO_DIR"
    grep -rnE "$pattern" "${existing[@]}" 2>/dev/null || true
  )"
  if [[ -z "$out" ]]; then
    echo "(none)"
  else
    printf '%s\n' "$out"
  fi
}

cat <<EOF
<!-- SPDX-License-Identifier: MPL-2.0 -->
# API 26 -> API 23 Audit Inventory

- **ESR Tag:** \`${ESR_TAG}\`
- **ESR Commit:** \`${ESR_COMMIT}\`
- **Target ABI:** \`${TARGET_ABI}\`
- **Tracked Bugzilla References:** \`1982312\`, \`1978592\`

## 1. Git History Mentions (Bugzilla 1982312 / 1978592)

\`\`\`text
EOF

hist="$(git -C "$GECKO_DIR" log --oneline --grep='1982312\|1978592' 2>/dev/null || true)"
if [[ -z "$hist" ]]; then
  echo "(none in shallow checkout; inspect source tree hits below)"
else
  printf '%s\n' "$hist"
fi

cat <<'EOF'
```

## 2. Build & Manifest SDK Floor

```text
EOF

run_grep \
  'min_sdk_version|min_android_version|minSdk|minSdkVersion|MOZ_ANDROID_MIN_SDK_VERSION' \
  build/moz.configure/android-sdk.configure \
  build/moz.configure/android-ndk.configure \
  mobile/android/gradle.configure \
  mobile/android/geckoview/build.gradle \
  mobile/android/geckoview_example/build.gradle \
  mobile/android/geckoview/src/main/AndroidManifest.xml \
  mobile/android/geckoview_example/src/main/AndroidManifest.xml

cat <<'EOF'
```

## 3. Java/Kotlin API 26+ Surface (GeckoView & Example)

### 3.1 NotificationChannel

```text
EOF

run_grep \
  'NotificationChannel' \
  mobile/android/geckoview/src/main \
  mobile/android/geckoview_example/src/main

cat <<'EOF'
```

### 3.2 Autofill Framework

```text
EOF

run_grep \
  'AutofillManager|AutofillId|AutofillValue|ViewStructure' \
  mobile/android/geckoview/src/main \
  mobile/android/geckoview_example/src/main

cat <<'EOF'
```

### 3.3 Foreground Services & AudioFocusRequest

```text
EOF

run_grep \
  'startForegroundService|AudioFocusRequest' \
  mobile/android/geckoview/src/main \
  mobile/android/geckoview_example/src/main

cat <<'EOF'
```

### 3.4 java.nio.file, Fonts, Adaptive Icons, PiP & ColorSpace

```text
EOF

run_grep \
  'java\.nio\.file|Typeface\.Builder|AdaptiveIconDrawable|PictureInPictureParams|ColorSpace|isHdr' \
  mobile/android/geckoview/src/main \
  mobile/android/geckoview_example/src/main

cat <<'EOF'
```

### 3.5 SDK_INT / VERSION_CODES Guards (N / O)

```text
EOF

sdk_hits="$(run_grep 'VERSION_CODES\.O|VERSION_CODES\.N|SDK_INT' mobile/android/geckoview/src/main mobile/android/geckoview_example/src/main)"
if [[ "$sdk_hits" == "(none)" || "$sdk_hits" == "(no target paths present)" ]]; then
  echo "$sdk_hits"
else
  echo "Total matches: $(printf '%s\n' "$sdk_hits" | wc -l | tr -d ' ')"
  printf '%s\n' "$sdk_hits" | head -n 120
fi

cat <<'EOF'
```

## 4. Native C++/JNI API 24-26 Surface

```text
EOF

run_grep \
  'AAudio|libaaudio|ASharedMemory|AHardwareBuffer|SurfaceControl|AMediaCodec|android_get_device_api_level|__ANDROID_API__' \
  widget/android \
  mozglue \
  ipc/chromium \
  media/libcubeb \
  dom/media/platforms/android

echo '```'
