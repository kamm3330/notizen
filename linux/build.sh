#!/bin/bash
# EN: Builds the AppImages: ./build.sh [x86_64|aarch64 ...]. Parts: Electron, a JDK with jmods and the AppImage runtime
#     (folder BAUSTEINE: jdk-x86_64, jdk-aarch64, runtime-x86_64, runtime-aarch64).
# DE: Baut die AppImages: ./build.sh [x86_64|aarch64 ...]. Bausteine: Electron, ein JDK mit jmods und die AppImage-Laufzeit
#     (Ordner BAUSTEINE: jdk-x86_64, jdk-aarch64, runtime-x86_64, runtime-aarch64).
# FR: Construit les AppImages : ./build.sh [x86_64|aarch64 ...]. Composants : Electron, un JDK avec jmods et le moteur AppImage
#     (dossier BAUSTEINE : jdk-x86_64, jdk-aarch64, runtime-x86_64, runtime-aarch64).
set -eo pipefail
cd "$(dirname "$0")/.."
VER=$(sed -n 's/.* VERSION = "\([^"]*\)".*/\1/p' core/de/notizen/Core.java); EL=45.8.2; ALT=${BAUSTEINE:-/root/ai/mediathek-appimage/cache}
mkdir -p build/jar cache dist; python3 i18n/build.py
rm -rf build/jar/*; javac -nowarn -encoding UTF-8 --release 11 -cp libs/android-json.jar -d build/jar core/de/notizen/*.java linux/Main.java 2>&1 | { grep -v Hinweis || true; }
bau() {
  local A=$1 E J; [ $A = x86_64 ] && E=x64 || E=arm64
  local D=build/AppDir-$A; rm -rf $D; mkdir -p $D
  [ -f cache/electron-v$EL-linux-$E.zip ] || curl -fsSL -o cache/electron-v$EL-linux-$E.zip https://github.com/electron/electron/releases/download/v$EL/electron-v$EL-linux-$E.zip
  unzip -q cache/electron-v$EL-linux-$E.zip -d $D
  mv $D/electron $D/notizen; rm -f $D/resources/default_app.asar $D/chrome-sandbox
  find $D/locales -type f ! -regex '.*/\(de\|en-US\|en-GB\|fr\)\.pak' -delete
  mkdir -p $D/resources/{app,core}
  cp linux/app/* $D/resources/app/; cp -r web $D/resources/web; cp build/icon.png $D/resources/app/icon.png
  jar cf $D/resources/core/notizen.jar -C build/jar .; cp libs/android-json.jar $D/resources/core/json.jar
  $ALT/jdk-x86_64/bin/jlink --module-path $ALT/jdk-$A/jmods --add-modules java.base,java.logging,java.xml,jdk.crypto.ec,jdk.localedata --include-locales=de,en,fr --strip-java-debug-attributes --no-header-files --no-man-pages --compress 0 --output $D/resources/jre
  test -x $D/resources/jre/bin/java && test -f $D/resources/jre/lib/server/libjvm.so && test -x $D/notizen
  cp build/icon.png $D/notizen.png; ln -s notizen.png $D/.DirIcon; mkdir -p $D/usr/share/doc/notizen; cp LICENSE LIZENZEN.txt $D/usr/share/doc/notizen/ 
  printf '[Desktop Entry]\nType=Application\nName=Notizen\nComment=Notizen mit Abgleich im WLAN\nExec=AppRun %%U\nIcon=notizen\nCategories=Office;Utility;\nStartupWMClass=notizen\nX-AppImage-Version=%s\n' $VER > $D/notizen.desktop
  cat > $D/AppRun <<'R'
#!/bin/sh
H="$(dirname "$(readlink -f "$0")")"
# EN: Newer Ubuntu versions forbid AppImages the browser sandbox; the interface only shows its own local pages.
# DE: Neuere Ubuntu-Versionen verbieten AppImages die Browser-Sandbox; die Oberfläche zeigt nur eigene, lokale Seiten.
# FR: Les versions récentes d'Ubuntu interdisent la sandbox du navigateur aux AppImages ; seules des pages locales sont affichées.
if unshare -Ur true 2>/dev/null; then exec "$H/notizen" "$@"; else exec "$H/notizen" --no-sandbox "$@"; fi
R
  chmod +x $D/AppRun
  rm -f build/$A.sqfs; mksquashfs $D build/$A.sqfs -root-owned -noappend -comp zstd -Xcompression-level 15 -quiet -no-progress
  cat $ALT/runtime-$A build/$A.sqfs > dist/Notizen-$VER-$A.AppImage; chmod +x dist/Notizen-$VER-$A.AppImage; rm build/$A.sqfs
  ls -la dist/Notizen-$VER-$A.AppImage
}
rsvg-convert -w 256 web/icon.svg -o build/icon.png 2>/dev/null || convert -background none -density 300 web/icon.svg -resize 256x256 build/icon.png
for a in ${@:-x86_64 aarch64}; do bau $a & p="$p $!"; done; for i in $p; do wait $i; done
