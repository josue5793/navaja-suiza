#!/usr/bin/env bash
# Compila y firma Navaja Suiza sin Gradle: aapt2 + kotlinc + d8 + zipalign + apksigner.
# Requisitos: JDK 17, Kotlin compiler y Android SDK (platforms;android-34, build-tools;34.0.0).
# Uso: ./build.sh   (rutas por defecto en ~/workspace/.tools)
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK_ROOT:-$HOME/workspace/.tools/android-sdk}"
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/.tools/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC="${KOTLINC:-$HOME/workspace/.tools/kotlinc/bin/kotlinc}"
STDLIB="$HOME/workspace/.tools/kotlinc/lib/kotlin-stdlib.jar"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
VERSION_CODE="${VERSION_CODE:-3}"
VERSION_NAME="${VERSION_NAME:-0.1.2-fase1}"

rm -rf build
mkdir -p build/compiled build/classes build/dex

echo "==> Pruebas del parseo"
"$KOTLINC" src/com/josue/navajasuiza/Models.kt src/com/josue/navajasuiza/Parser.kt \
  src/com/josue/navajasuiza/Actualizacion.kt test/ParserTest.kt \
  -include-runtime -d build/parser-test.jar
java -jar build/parser-test.jar

echo "==> Compilando recursos"
"$BT/aapt2" compile --dir res -o build/compiled

echo "==> Enlazando APK"
"$BT/aapt2" link \
  -o build/unsigned.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  build/compiled/*.flat

echo "==> Compilando Kotlin"
find src -name '*.kt' > build/sources.txt
"$KOTLINC" @build/sources.txt -classpath "$ANDROID_JAR" -jvm-target 17 -d build/classes

echo "==> Generando classes.dex con d8"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output build/dex \
  $(find build/classes -name '*.class') "$STDLIB"

echo "==> Empaquetando y alineando"
(cd build/dex && zip -q ../unsigned.apk classes*.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

KEYSTORE="navaja-suiza.keystore"
if [ ! -f "$KEYSTORE" ]; then
  echo "==> Generando keystore local de desarrollo"
  keytool -genkeypair -keystore "$KEYSTORE" -alias navaja-suiza \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=Navaja Suiza, O=Josue, C=MX" >/dev/null 2>&1
fi

echo "==> Firmando APK (firma de desarrollo)"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias navaja-suiza \
  --ks-pass pass:android --key-pass pass:android \
  --out build/Navaja-Suiza-fase1.apk build/aligned.apk

echo "==> Verificando firma"
"$BT/apksigner" verify --verbose build/Navaja-Suiza-fase1.apk
ls -lh build/Navaja-Suiza-fase1.apk
sha256sum build/Navaja-Suiza-fase1.apk
