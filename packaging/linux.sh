#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
node packaging/stage.cjs
d=dist/deb
mkdir -p "$d/DEBIAN" "$d/usr/share/applications" "$d/usr/bin"
cat > "$d/DEBIAN/control" <<'EOF'
Package: watchlink-community
Version: 1.2.0
Architecture: amd64
Section: utils
Priority: optional
Maintainer: Victorngozi111 <172916470+Victorngozi111@users.noreply.github.com>
Depends: libgtk-3-0, libnss3, libxss1, libasound2 | libasound2t64, libgbm1, libnotify4, libxtst6, libdrm2, libx11-xcb1, libxkbcommon0, libatspi2.0-0
Suggests: scrcpy
Description: Local Android transfers and desktop companion
EOF
cat > "$d/usr/share/applications/watchlink.desktop" <<'EOF'
[Desktop Entry]
Name=WatchLink
Type=Application
Exec=/opt/watchlink/watchlink
Icon=folder-remote
Categories=Utility;
Terminal=false
EOF
ln -s /opt/watchlink/watchlink "$d/usr/bin/watchlink"
chmod 755 "$d/opt/watchlink/watchlink"
chmod 4755 "$d/opt/watchlink/chrome-sandbox"
dpkg-deb --root-owner-group -Zxz -z2 --build "$d" dist/WatchLink-Linux-amd64.deb
dpkg-deb --info dist/WatchLink-Linux-amd64.deb
