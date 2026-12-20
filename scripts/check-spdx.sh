#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

cd "$(dirname "$0")/.."

exclude_re='(^|/)(build|\.gradle|generated)/'
missing=0

while IFS= read -r -d '' file; do
  if [[ "$file" =~ $exclude_re ]]; then
    continue
  fi
  if ! head -n 5 "$file" | grep -q 'SPDX-License-Identifier:'; then
    echo "missing SPDX header: $file" >&2
    missing=1
  fi
done < <(git ls-files -z -- '*.kt' '*.kts' '*.java' '*.rs' '*.sh' '*.xml')

# The ishell logo is not GPL: every file that carries it must say so, REUSE
# style, in a `.license` file next to it or -- in res/, where AAPT refuses
# such a file -- in REUSE.toml.
logo_license='LicenseRef-ishell-trademark'
while IFS= read -r -d '' file; do
  [[ "$file" == *.license ]] && continue
  if [[ -f "$file.license" ]]; then
    grep -qx "SPDX-License-Identifier: $logo_license" "$file.license" && continue
  elif grep -qF "\"$file\"" REUSE.toml && grep -q "\"$logo_license\"" REUSE.toml; then
    continue
  fi
  echo "logo file not marked as $logo_license: $file" >&2
  missing=1
done < <(git ls-files -z -- \
  'docs/design/brand/*' \
  'app/src/main/assets/ascii/*' \
  'fastlane/metadata/android/*/images/icon.png' \
  'app/src/main/res/*ic_launcher_*.png' \
  'app/src/main/res/*ic_ishell_mark.png')

if [[ "$missing" -ne 0 ]]; then
  echo "one or more files are missing their SPDX license" >&2
  exit 1
fi

echo "all checked files carry their SPDX license"
