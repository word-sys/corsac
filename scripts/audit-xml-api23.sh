#!/usr/bin/env bash
# SPDX-License-Identifier: MPL-2.0
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

RES_DIR="app/src/main/res"
ASSETS_DIR="app/src/main/assets"
UI_SRC_DIR="app/src/main/java/io/github/word_sys/corsac/ui"
MANIFEST="app/src/main/AndroidManifest.xml"

is_api_dir_at_least() {
  local path="$1"
  local min_api="$2"
  local parent
  parent="$(basename "$(dirname "$path")")"
  if [[ "$parent" =~ -v([0-9]+)$ ]]; then
    local api="${BASH_REMATCH[1]}"
    if (( api >= min_api )); then
      return 0
    fi
  fi
  return 1
}

run_audit() {
  local failed=0

  report_error() {
    echo "AUDIT FAIL: $1" >&2
    failed=1
  }

  # 1. API 24+ XML attributes outside version-qualified (-v24+) directories.
  local api24_attr_regex='android:(tooltipText|autoSizeTextType|autoSizeMinTextSize|autoSizeMaxTextSize|autoSizeStepGranularity|drawableTint|drawableTintMode|justificationMode|fontVariationSettings|outlineSpotShadowColor|outlineAmbientShadowColor|forceDarkAllowed)='
  while IFS= read -r -d '' xml_file; do
    if is_api_dir_at_least "$xml_file" 24; then
      continue
    fi
    local hits
    if hits="$(grep -nE "$api24_attr_regex" "$xml_file" || true)" && [[ -n "$hits" ]]; then
      report_error "Unguarded API 24+ attribute in $xml_file:"
      echo "$hits" >&2
    fi
  done < <(find "$RES_DIR" -type f -name '*.xml' -print0)

  # 2. Layout android:tint= check (prefer app:tint or ImageViewCompat).
  if [[ -d "$RES_DIR/layout" ]]; then
    local hits
    if hits="$(grep -rn 'android:tint=' "$RES_DIR/layout" || true)" && [[ -n "$hits" ]]; then
      report_error "Use app:tint or ImageViewCompat instead of android:tint in layouts:"
      echo "$hits" >&2
    fi
  fi

  # 3. Vector <gradient> check outside -v24+ directories.
  while IFS= read -r -d '' xml_file; do
    if is_api_dir_at_least "$xml_file" 24; then
      continue
    fi
    if grep -q '<vector' "$xml_file" && grep -q '<gradient' "$xml_file"; then
      report_error "Vector drawable uses API 24+ <gradient> without -v24 qualifier: $xml_file"
    fi
  done < <(find "$RES_DIR" -type f -name '*.xml' -print0)

  # 4. Adaptive icon API 23 fallback verification.
  while IFS= read -r -d '' xml_file; do
    if grep -q '<adaptive-icon' "$xml_file"; then
      if ! is_api_dir_at_least "$xml_file" 26; then
        report_error "<adaptive-icon> outside -v26+ directory: $xml_file"
      fi
    fi
  done < <(find "$RES_DIR" -type f -name '*.xml' -print0)

  if [[ -d "$RES_DIR/mipmap-anydpi-v26" ]]; then
    local adaptive
    for adaptive in "$RES_DIR/mipmap-anydpi-v26"/*.xml; do
      [[ -f "$adaptive" ]] || continue
      local icon_name density
      icon_name="$(basename "$adaptive" .xml)"
      for density in mipmap-mdpi mipmap-hdpi mipmap-xhdpi mipmap-xxhdpi mipmap-xxxhdpi; do
        if [[ ! -f "$RES_DIR/$density/$icon_name.png" && ! -f "$RES_DIR/$density/$icon_name.webp" ]]; then
          report_error "Missing API 23 fallback raster for $adaptive in $RES_DIR/$density/"
        fi
      done
    done
  fi

  # 5a. Sharpness: zero rounded stroke caps or joins in res/ and assets/.
  if [[ -d "$ASSETS_DIR" ]]; then
    local hits
    if hits="$(grep -rnE 'strokeLineCap="round"|strokeLineJoin="round"|stroke-linecap="round"|stroke-linejoin="round"' "$RES_DIR" "$ASSETS_DIR" || true)" && [[ -n "$hits" ]]; then
      report_error "Rounded stroke cap/join found:"
      echo "$hits" >&2
    fi
  fi

  # 5b. Sharpness: zero non-zero corner radii in static XML (including corsacCornerRadius* theme defaults).
  while IFS= read -r -d '' xml_file; do
    local hits
    if hits="$(grep -nE 'android:radius="[^"]+"|cornerRadius="[^"]+"|<item name="cornerRadius">[^<]+</item>|<item name="cornerSize">[^<]+</item>|<item name="corsacCornerRadius[^"]*">[^<]+</item>' "$xml_file" \
      | grep -vE '(android:radius|cornerRadius)="0(dp|px)?"|<item name="(cornerRadius|cornerSize|corsacCornerRadius[^"]*)">0(dp|px)?</item>' || true)" && [[ -n "$hits" ]]; then
      report_error "Non-zero corner radius in $xml_file:"
      echo "$hits" >&2
    fi
  done < <(find "$RES_DIR" -type f -name '*.xml' -print0)

  # 5c. Sharpness: zero non-zero elevation in layout/ and values*/.
  while IFS= read -r -d '' xml_file; do
    local hits
    if hits="$(grep -nE 'android:(elevation|windowElevation|popupElevation)="[^"]+"|<item name="(android:)?(elevation|windowElevation|popupElevation)">[^<]+</item>' "$xml_file" \
      | grep -vE '="0(dp|px)?"|>0(dp|px)?</item>' || true)" && [[ -n "$hits" ]]; then
      report_error "Non-zero elevation in $xml_file:"
      echo "$hits" >&2
    fi
  done < <(find "$RES_DIR" \( -path "$RES_DIR/layout/*" -o -path "$RES_DIR/values*/*" \) -type f -name '*.xml' -print0)

  # 5d. Sharpness: zero non-zero border-radius or non-none box-shadow in assets HTML/CSS.
  if [[ -d "$ASSETS_DIR" ]]; then
    while IFS= read -r -d '' asset_file; do
      local hits
      if hits="$(grep -nE 'border-radius\s*:\s*[^;}\n]+' "$asset_file" \
        | grep -viE 'border-radius\s*:\s*0(px|rem|em|%)?\s*([;}]|$)' || true)" && [[ -n "$hits" ]]; then
        report_error "Non-zero border-radius in $asset_file:"
        echo "$hits" >&2
      fi
      if hits="$(grep -nE 'box-shadow\s*:\s*[^;}\n]+' "$asset_file" \
        | grep -viE 'box-shadow\s*:\s*none\s*([;}]|$)' || true)" && [[ -n "$hits" ]]; then
        report_error "Non-none box-shadow in $asset_file:"
        echo "$hits" >&2
      fi
    done < <(find "$ASSETS_DIR" -type f \( -name '*.html' -o -name '*.css' \) -print0)
  fi

  # 5e. Sharpness: zero borderless circular touch halos.
  if hits="$(grep -rn 'selectableItemBackgroundBorderless' "$RES_DIR" "$UI_SRC_DIR" || true)" && [[ -n "$hits" ]]; then
    report_error "selectableItemBackgroundBorderless found:"
    echo "$hits" >&2
  fi

  # 5f. Sharpness: zero hardcoded hex colors in layout XML or Kotlin UI code.
  if hits="$(grep -rnE '#[0-9a-fA-F]{3,8}\b' "$RES_DIR/layout" "$UI_SRC_DIR" || true)" && [[ -n "$hits" ]]; then
    report_error "Hardcoded hex color found outside colors.xml:"
    echo "$hits" >&2
  fi

  # 5g. Scoped launcher exception: android:roundIcon must only point to @mipmap/ic_launcher_round.
  if [[ -f "$MANIFEST" ]]; then
    if hits="$(grep -n 'android:roundIcon=' "$MANIFEST" || true)" && [[ -n "$hits" ]]; then
      if ! echo "$hits" | grep -q 'android:roundIcon="@mipmap/ic_launcher_round"'; then
        report_error "Unexpected android:roundIcon target in $MANIFEST:"
        echo "$hits" >&2
      fi
    fi
  fi

  # 5h. Runtime multi-shape scoping: non-zero programmatic corner radii are only allowed in CorsacDrawableFactory.kt.
  if [[ -d "$UI_SRC_DIR" ]]; then
    while IFS= read -r -d '' kt_file; do
      if [[ "$(basename "$kt_file")" == "CorsacDrawableFactory.kt" ]]; then
        continue
      fi
      local hits
      if hits="$(grep -nE 'cornerRadius\s*=|cornerRadii\s*=|setCornerRadius\s*\(|setCornerRadii\s*\(' "$kt_file" \
        | grep -vE 'cornerRadius\s*=\s*0(\.0+)?f?\b|setCornerRadius\(\s*0(\.0+)?f?\s*\)' || true)" && [[ -n "$hits" ]]; then
        report_error "Non-zero programmatic corner radius outside CorsacDrawableFactory.kt in $kt_file:"
        echo "$hits" >&2
      fi
    done < <(find "$UI_SRC_DIR" -type f -name '*.kt' -print0)
  fi

  if [[ "$failed" -ne 0 ]]; then
    return 1
  fi
  return 0
}

run_self_test() {
  local tmp_root
  tmp_root="$(mktemp -d)"
  trap 'rm -rf "$tmp_root"' EXIT

  local total=0
  local passed=0

  reset_fixture() {
    rm -rf "$tmp_root/fixture"
    mkdir -p "$tmp_root/fixture/res/layout" "$tmp_root/fixture/res/values" "$tmp_root/fixture/res/drawable" "$tmp_root/fixture/assets" "$tmp_root/fixture/ui"
    cat >"$tmp_root/fixture/AndroidManifest.xml" <<'EOF'
<manifest />
EOF
    cat >"$tmp_root/fixture/res/values/themes.xml" <<'EOF'
<resources>
    <style name="Base.Theme.Corsac">
        <item name="corsacCornerRadiusSmall">0dp</item>
        <item name="corsacCornerRadiusMedium">0dp</item>
        <item name="corsacCornerRadiusPill">0dp</item>
    </style>
</resources>
EOF
    cat >"$tmp_root/fixture/res/layout/clean.xml" <<'EOF'
<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:elevation="0dp" />
EOF
    cat >"$tmp_root/fixture/res/drawable/clean_box.xml" <<'EOF'
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="0dp" />
</shape>
EOF
    cat >"$tmp_root/fixture/ui/CorsacDrawableFactory.kt" <<'EOF'
fun makeRounded(radiusPx: Float) = android.graphics.drawable.GradientDrawable().apply {
    cornerRadius = radiusPx
}
EOF
    cat >"$tmp_root/fixture/ui/OtherView.kt" <<'EOF'
fun resetSharp() = android.graphics.drawable.GradientDrawable().apply {
    cornerRadius = 0f
}
EOF
    RES_DIR="$tmp_root/fixture/res"
    ASSETS_DIR="$tmp_root/fixture/assets"
    UI_SRC_DIR="$tmp_root/fixture/ui"
    MANIFEST="$tmp_root/fixture/AndroidManifest.xml"
  }

  expect_pass() {
    local name="$1"
    total=$((total + 1))
    if run_audit >/dev/null 2>&1; then
      echo "PASS: $name"
      passed=$((passed + 1))
    else
      echo "FAIL (expected PASS): $name" >&2
    fi
  }

  expect_fail() {
    local name="$1"
    total=$((total + 1))
    if run_audit >/dev/null 2>&1; then
      echo "FAIL (expected FAIL): $name" >&2
    else
      echo "PASS: $name"
      passed=$((passed + 1))
    fi
  }

  reset_fixture
  expect_pass "baseline allows CorsacDrawableFactory.kt runtime radius and 0dp XML"

  reset_fixture
  cat >"$tmp_root/fixture/res/drawable/bad_box.xml" <<'EOF'
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <corners android:radius="8dp" />
</shape>
EOF
  expect_fail "rejects non-zero static XML android:radius"

  reset_fixture
  cat >"$tmp_root/fixture/res/values/bad_themes.xml" <<'EOF'
<resources>
    <style name="Bad.Theme">
        <item name="corsacCornerRadiusMedium">8dp</item>
    </style>
</resources>
EOF
  expect_fail "rejects non-zero static XML corsacCornerRadiusMedium"

  reset_fixture
  cat >"$tmp_root/fixture/ui/OtherView.kt" <<'EOF'
fun makeBad() = android.graphics.drawable.GradientDrawable().apply {
    cornerRadius = 12f
}
EOF
  expect_fail "rejects non-zero programmatic cornerRadius outside CorsacDrawableFactory.kt"

  reset_fixture
  cat >"$tmp_root/fixture/ui/OtherView.kt" <<'EOF'
val badColor = "#123456"
EOF
  expect_fail "rejects hardcoded hex color in Kotlin UI"

  reset_fixture
  cat >"$tmp_root/fixture/res/layout/bad_elev.xml" <<'EOF'
<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:elevation="4dp" />
EOF
  expect_fail "rejects non-zero elevation in layout XML"

  reset_fixture
  cat >"$tmp_root/fixture/res/layout/bad_api24.xml" <<'EOF'
<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:tooltipText="x" />
EOF
  expect_fail "rejects unguarded API 24+ tooltipText in layout XML"

  reset_fixture
  cat >"$tmp_root/fixture/res/layout/bad_tint.xml" <<'EOF'
<ImageView xmlns:android="http://schemas.android.com/apk/res/android"
    android:tint="@color/x" />
EOF
  expect_fail "rejects android:tint in layout XML"

  trap - EXIT
  rm -rf "$tmp_root"

  if (( passed != total )); then
    echo "audit-xml-api23: self-test FAIL ($passed/$total checks)" >&2
    exit 1
  fi
  echo "audit-xml-api23: self-test PASS ($passed/$total checks)"
}

if [[ "${1:-}" == "--self-test" ]]; then
  run_self_test
  exit 0
fi

if run_audit; then
  echo "audit-xml-api23: OK"
else
  exit 1
fi
