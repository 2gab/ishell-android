#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail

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

if [[ "$missing" -ne 0 ]]; then
  echo "one or more files are missing an SPDX-License-Identifier header" >&2
  exit 1
fi

echo "all checked files carry an SPDX-License-Identifier header"
