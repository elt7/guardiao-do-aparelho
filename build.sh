#!/bin/bash
# Build manual (sem Gradle): testes do motor + javac + d8 + aapt2 + zipalign + apksigner
#
# Pré-requisitos: JDK 17 (o d8 do build-tools 34 falha com JDK 21),
# Android SDK (platform android-34 + build-tools 34) e o comando zip.
# Defina JAVA_HOME e ANDROID_HOME, ou deixe uma pasta tools/ local com
# tools/jdk e tools/sdk — ela é usada automaticamente como reserva.
# Saída: ./guardiao-aparelho-v<versionName>.apk (mude com OUTPUT=/caminho.apk ./build.sh)
# v4.2.1: falha de forma explícita se faltar ferramenta, se algum teste
# falhar, se o classes.dex não entrar no APK ou se aparecer INTERNET.
set -euo pipefail
cd "$(dirname "$0")"
die() { echo "ERRO: $*" >&2; exit 1; }

if [ -z "${JAVA_HOME:-}" ] && [ -d "$PWD/tools/jdk" ]; then
  export JAVA_HOME="$PWD/tools/jdk"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$PWD/tools/sdk" ]; then
  export ANDROID_HOME="$PWD/tools/sdk"
fi
[ -n "${JAVA_HOME:-}" ] || die "defina JAVA_HOME (JDK 17) ou coloque um JDK em tools/jdk"
[ -n "${ANDROID_HOME:-}" ] || die "defina ANDROID_HOME (Android SDK) ou coloque o SDK em tools/sdk"
export PATH="$JAVA_HOME/bin:$PATH"

[ -x "$JAVA_HOME/bin/javac" ] || die "javac não encontrado em $JAVA_HOME/bin"
JV=$("$JAVA_HOME/bin/java" -version 2>&1 | head -1)
echo "$JV" | grep -q '"17\.' || die "JDK 17 obrigatório (encontrado: $JV)"
command -v zip >/dev/null 2>&1 || die "comando 'zip' não encontrado (instale o pacote zip)"
command -v unzip >/dev/null 2>&1 || die "comando 'unzip' não encontrado"

# build-tools: prefere a 34, senão a mais nova instalada
BT=""
for d in "$ANDROID_HOME"/build-tools/34* "$ANDROID_HOME"/build-tools/android-14 "$ANDROID_HOME"/build-tools/*; do
  [ -x "$d/aapt2" ] && BT="$d" && break
done
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
[ -n "$BT" ] || die "build-tools não encontrado em $ANDROID_HOME/build-tools"
[ -f "$AJAR" ] || die "platform android-34 não encontrada: $AJAR"
for t in d8 aapt2 zipalign apksigner; do [ -x "$BT/$t" ] || die "$t ausente em $BT"; done

VERSION_NAME=$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' app/AndroidManifest.xml | head -1)
VERSION_CODE=$(sed -n 's/.*android:versionCode="\([^"]*\)".*/\1/p' app/AndroidManifest.xml | head -1)
[ -n "$VERSION_NAME" ] && [ -n "$VERSION_CODE" ] || die "versionName/versionCode não encontrados no manifesto"
grep -q "static final String VERSION = \"$VERSION_NAME\";" app/src/com/diego/guardiaoaparelho/MainActivity.java \
  || die "VERSION em MainActivity.java diferente do versionName do manifesto ($VERSION_NAME)"

OUT="$PWD/build"
APK="${OUTPUT:-$PWD/guardiao-aparelho-v$VERSION_NAME.apk}"
rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/res" "$OUT/test"

echo "== testes do motor (TestMotor) =="
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -cp "$AJAR" -d "$OUT/test" \
  app/src/com/diego/guardiaoaparelho/MainActivity.java tests/TestMotor.java
if ! "$JAVA_HOME/bin/java" -cp "$OUT/test:$AJAR" com.diego.guardiaoaparelho.TestMotor \
    | tee "$OUT/testes.txt"; then
  die "testes falharam — APK não gerado"
fi

echo "== compilação =="
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -cp "$AJAR" -d "$OUT/classes" \
  app/src/com/diego/guardiaoaparelho/MainActivity.java

"$BT/d8" --lib "$AJAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')
[ -s "$OUT/dex/classes.dex" ] || die "d8 não gerou classes.dex"

"$BT/aapt2" compile --dir app/res -o "$OUT/res"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$AJAR" \
  --manifest app/AndroidManifest.xml "$OUT"/res/*.flat

(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex) || die "falha ao adicionar classes.dex"
unzip -l "$OUT/unsigned.apk" | grep -q ' classes.dex$' || die "classes.dex ausente no APK"

"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

# Chave de debug local (gerada uma vez, ignorada pelo git). Para instalar
# por cima de um APK anterior, use o MESMO debug.keystore daquele build.
if [ ! -f debug.keystore ]; then
  echo "AVISO: debug.keystore novo — APK não instala por cima de builds assinados com outra chave" >&2
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore debug.keystore \
    -alias androiddebugkey -storepass android -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=BR" >/dev/null 2>&1
fi

mkdir -p "$(dirname "$APK")"
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$APK" \
  "$OUT/aligned.apk"

echo "== verificação =="
"$BT/apksigner" verify --verbose "$APK" || die "apksigner verify falhou"
unzip -l "$APK" | grep ' classes.dex$' || die "classes.dex ausente no APK assinado"
BADGING=$("$BT/aapt2" dump badging "$APK")
echo "$BADGING" | head -6
echo "$BADGING" | grep -q "versionCode='$VERSION_CODE' versionName='$VERSION_NAME'" || die "versão no APK difere do manifesto"
echo "$BADGING" | grep -q "^sdkVersion:'26'" || die "minSdk diferente de 26"
echo "$BADGING" | grep -q "^targetSdkVersion:'34'" || die "targetSdk diferente de 34"
PERMS=$("$BT/aapt2" dump permissions "$APK")
echo "$PERMS"
echo "$PERMS" | grep -q "android.permission.INTERNET" && die "permissão INTERNET encontrada no APK"
NPERM=$(echo "$PERMS" | grep -c "uses-permission" || true)
[ "$NPERM" -eq 1 ] && echo "$PERMS" | grep -q "QUERY_ALL_PACKAGES" || die "esperado só QUERY_ALL_PACKAGES (encontradas: $NPERM)"
ls -la "$APK"
echo "OK: $APK"
