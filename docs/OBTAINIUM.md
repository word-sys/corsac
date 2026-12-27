<!-- SPDX-License-Identifier: MPL-2.0 -->
# Obtaining Updates with Obtainium & IzzyOnDroid Metadata

Corsac publishes separate signed per-ABI APKs on [GitHub Releases](https://github.com/word-sys/corsac/releases) with no Google Play dependency.

## Obtainium Setup

1. Install **Obtainium** and tap **Add App**.
2. Enter the repository URL:
   ```text
   https://github.com/word-sys/corsac
   ```
3. Under **Filter Release APKs by Regular Expression**, choose the pattern matching your device ABI:
   - **64-bit (`arm64-v8a`, modern devices, 16 KB ELF aligned):**
     ```regex
     .*arm64-v8a-release\.apk$
     ```
   - **32-bit (`armeabi-v7a`, legacy / 3 GB RAM devices):**
     ```regex
     .*armeabi-v7a-release\.apk$
     ```
4. Save and tap **Install**. Obtainium tracks future GitHub releases and verifies update signatures automatically.

### Quick Import Snippets

Save one of the JSON snippets below and import it from Obtainium's **Import/Export** menu.

**`arm64-v8a`:**

```json
{
  "id": "io.github.word_sys.corsac",
  "url": "https://github.com/word-sys/corsac",
  "author": "word-sys",
  "name": "Corsac",
  "additionalSettings": "{\"apkFilterRegEx\":\".*arm64-v8a-release\\\\.apk$\",\"includePrereleases\":false}"
}
```

**`armeabi-v7a`:**

```json
{
  "id": "io.github.word_sys.corsac",
  "url": "https://github.com/word-sys/corsac",
  "author": "word-sys",
  "name": "Corsac",
  "additionalSettings": "{\"apkFilterRegEx\":\".*armeabi-v7a-release\\\\.apk$\",\"includePrereleases\":false}"
}
```

## Verifying Releases

Every GitHub Release includes `SHA256SUMS` and `MPL-2.0-SOURCE-OFFER.txt`:

```bash
sha256sum -c SHA256SUMS
apksigner verify --verbose --print-certs corsac-<version>-arm64-v8a-release.apk
```

Switching from a debug APK to a signed release APK requires uninstalling the debug build first because signing keys differ.

## Fastlane / IzzyOnDroid Metadata

Standard store listing metadata lives under `fastlane/metadata/android/en-US/`:

- `title.txt` — app name (`Corsac`)
- `short_description.txt` — concise summary (`<= 80` characters)
- `full_description.txt` — plain-text feature and privacy overview
