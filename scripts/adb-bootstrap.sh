#!/usr/bin/env bash
# Sevz 0.1.30: One-shot ADB bootstrap for Kate's Galaxy Tab S11 (Android 16).
# Grants WRITE_SECURE_SETTINGS and exempts all three Source ecosystem apps from Doze/standby.
set -euo pipefail
for PKG in com.sourceai.sevz com.sourceai.sourcebots com.unfiltered.chat; do
  if adb shell pm path "$PKG" >/dev/null 2>&1; then
    echo "Configuring $PKG..."
    adb shell pm grant "$PKG" android.permission.WRITE_SECURE_SETTINGS || true
    adb shell dumpsys deviceidle whitelist +"$PKG" || true
    adb shell appops set "$PKG" RUN_IN_BACKGROUND allow || true
    adb shell appops set "$PKG" RUN_ANY_IN_BACKGROUND allow || true
  else
    echo "Skipping $PKG (not installed yet)"
  fi
done
echo "Done. Verify in Sevz -> Device Access -> Re-check status."
