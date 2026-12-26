#!/bin/bash
# Build manual (sem Gradle): javac + d8 + aapt2 + zipalign + apksigner
#
# Pré-requisitos: JDK 17 e Android SDK (platform android-34 + build-tools 34).
# Defina JAVA_HOME e ANDROID_HOME, ou deixe uma pasta tools/ local com
# tools/jdk e tools/sdk — ela é usada automaticamente como reserva.
# Saída: ./guardiao-aparelho-v4.2.apk (mude com OUTPUT=/caminho.apk ./build.sh)
set -e
cd "$(dirname "$0")"

if [ -z "$JAVA_HOME" ] && [ -d "$PWD/tools/jdk" ]; then
  export JAVA_HOME="$PWD/tools/jdk"
fi
if [ -z "$ANDROID_HOME" ] && [ -d "$PWD/tools/sdk" ]; then
  export ANDROID_HOME="$PWD/tools/sdk"
fi
: "${JAVA_HOME:?Defina JAVA_HOME (JDK 17) ou coloque um JDK em tools/jdk}"
: "${ANDROID_HOME:?Defina ANDROID_HOME (Android SDK) ou coloque o SDK em tools/sdk}"
export PATH="$JAVA_HOME/bin:$PATH"

# build-tools: prefere a 34, senão a mais nova instalada
BT=""
for d in "$ANDROID_HOME"/build-tools/34* "$ANDROID_HOME"/build-tools/android-14 "$ANDROID_HOME"/build-tools/*; do
  [ -x "$d/aapt2" ] && BT="$d" && break
done
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
[ -n "$BT" ] || { echo "build-tools não encontrado em $ANDROID_HOME/build-tools"; exit 1; }
[ -f "$AJAR" ] || { echo "platform android-34 não encontrada: $AJAR"; exit 1; }

OUT="$PWD/build"
APK="${OUTPUT:-$PWD/guardiao-aparelho-v4.2.apk}"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res"

"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -cp "$AJAR" -d "$OUT/classes" \
  app/src/com/diego/guardiaoaparelho/MainActivity.java

"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

"$BT/aapt2" compile --dir app/res -o "$OUT/res"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJAR" \
  --manifest app/AndroidManifest.xml "$OUT"/res/*.flat

cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex && cd - >/dev/null

"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Chave de debug local (gerada uma vez, ignorada pelo git)
if [ ! -f debug.keystore ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore \
    -alias androiddebugkey -storepass android -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=BR" >/dev/null 2>&1
fi

mkdir -p "$(dirname "$APK")"
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$APK" \
  "$OUT/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "$APK" | head -5
"$BT/aapt2" dump badging "$APK" | head -6
"$BT/aapt2" dump permissions "$APK"
ls -la "$APK"
