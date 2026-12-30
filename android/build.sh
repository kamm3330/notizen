#!/bin/bash
# EN: Builds Notizen.apk without Gradle (aapt2, javac, d8, apksigner). ANDROID_HOME = SDK, KEYSTORE = own signing key.
# DE: Baut Notizen.apk ohne Gradle (aapt2, javac, d8, apksigner). ANDROID_HOME = SDK, KEYSTORE = eigener Signaturschlüssel.
# FR: Construit Notizen.apk sans Gradle (aapt2, javac, d8, apksigner). ANDROID_HOME = SDK, KEYSTORE = clé de signature.
set -eo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/root/android-sdk}; BT=$SDK/build-tools/35.0.0; JAR=$SDK/platforms/android-35/android.jar
KS=${KEYSTORE:-notizen.keystore}; B=../build/android
rm -rf $B && mkdir -p $B/{res,gen,classes,dex,assets/web} ../dist
python3 ../i18n/build.py; cp -r ../web/* $B/assets/web/
$BT/aapt2 compile --dir res -o $B/res/res.zip
$BT/aapt2 link -o $B/app.apk -I $JAR --manifest AndroidManifest.xml -A $B/assets --java $B/gen $B/res/res.zip
javac -encoding UTF-8 -source 11 -target 11 -nowarn -Xlint:-options -classpath $JAR -d $B/classes $(find src ../core $B/gen -name '*.java') 2>&1 | { grep -v '^Hinweis' || true; }
$BT/d8 --release --min-api 26 --lib $JAR --output $B/dex $(find $B/classes -name '*.class') 2>$B/d8.log || { cat $B/d8.log; exit 1; }
(cd $B/dex && zip -q ../app.apk classes*.dex)
$BT/zipalign -f 4 $B/app.apk $B/aligned.apk
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass notizen -keypass notizen -alias notizen -keyalg RSA -keysize 2048 -validity 20000 -dname "CN=notizen" >/dev/null 2>&1
$BT/apksigner sign --ks "$KS" --ks-pass pass:notizen --out ../dist/Notizen.apk $B/aligned.apk
rm -f ../dist/Notizen.apk.idsig; $BT/apksigner verify ../dist/Notizen.apk && ls -la ../dist/Notizen.apk
