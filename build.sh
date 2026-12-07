set -e
cd "$(dirname "$0")"
AJ=$HOME/android-sdk/a34.jar
rm -rf build && mkdir -p build/gen build/classes build/apk
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I $AJ -F build/apk/res.apk --min-sdk-version 21 --target-sdk-version 34
javac -source 8 -target 8 -nowarn -encoding UTF-8 -bootclasspath $AJ -classpath $AJ -d build/classes build/gen/com/skorpadel/app/R.java src/com/skorpadel/app/*.java 2>&1 | grep -v -e Picked -e "warning: \[options\]" || true
dalvik-exchange --dex --min-sdk-version=21 --output=build/apk/classes.dex build/classes
cp build/apk/res.apk build/unsigned.apk
(cd build/apk && zip -q ../unsigned.apk classes.dex)
zipalign -f -p 4 build/unsigned.apk build/aligned.apk
[ -f release.jks ] || keytool -genkeypair -keystore release.jks -alias skorpadel -keyalg RSA -keysize 2048 -validity 10000 -storepass skorpadel123 -keypass skorpadel123 -dname "CN=Skor Padel, O=Skor Padel, C=ID"
apksigner sign --ks release.jks --ks-pass pass:skorpadel123 --ks-key-alias skorpadel --min-sdk-version 21 --out build/SkorPadel.apk build/aligned.apk
apksigner verify -v build/SkorPadel.apk
