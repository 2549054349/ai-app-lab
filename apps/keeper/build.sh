#!/usr/bin/env bash
# 手搓 APK：aapt2 -> javac -> d8 -> 塞 dex -> zipalign -> apksigner
set -euo pipefail

SDK=/usr/lib/android-sdk
PROJ=$(cd "$(dirname "$0")" && pwd)
OUT=$PROJ/build
PKG=com.dsh.demo.keeper

BT=$(ls -d "$SDK"/build-tools/*/ 2>/dev/null | sort -V | tail -1)
ANDROID_JAR=$(ls "$SDK"/platforms/*/android.jar 2>/dev/null | sort -V | tail -1)
[ -n "${BT:-}" ] || { echo "找不到 build-tools"; exit 1; }
[ -n "${ANDROID_JAR:-}" ] || { echo "找不到 android.jar"; exit 1; }
echo "build-tools : $BT"
echo "android.jar : $ANDROID_JAR"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

# 1) 生成二进制清单 + 资源表，顺便出 R.java
RES_ARG=()
if [ -d "$PROJ/res" ]; then
  "${BT}aapt2" compile --dir "$PROJ/res" -o "$OUT/res.zip"
  RES_ARG=(-R "$OUT/res.zip")
fi

"${BT}aapt2" link \
  -o "$OUT/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -A "$PROJ/assets" \
  --auto-add-overlay \
  --min-sdk-version 21 \
  --target-sdk-version 23 \
  "${RES_ARG[@]}" \
  --java "$OUT/gen"

# 2) 编译 Java
mapfile -t SOURCES < <(find "$PROJ/src" "$OUT/gen" -name '*.java')
javac -source 8 -target 8 -encoding UTF-8 \
  -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" "${SOURCES[@]}" 2>&1 | grep -v '^warning:' || true

# 3) 转 dex
mapfile -t CLASSES < <(find "$OUT/classes" -name '*.class')
if command -v d8 >/dev/null 2>&1; then
  D8=(d8)
elif [ -f "$PROJ/lib/d8.jar" ]; then
  D8=(java -cp "$PROJ/lib/d8.jar" com.android.tools.r8.D8)
else
  echo "没有 d8，也没有 lib/d8.jar"; exit 1
fi
"${D8[@]}" --lib "$ANDROID_JAR" --min-api 21 --output "$OUT/dex" "${CLASSES[@]}"

# 4) classes.dex 放进 apk
python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile, shutil
apk, dex = sys.argv[1], sys.argv[2]
shutil.copy(apk, apk + ".tmp")
with zipfile.ZipFile(apk + ".tmp", "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
shutil.move(apk + ".tmp", apk)
print("dex 已写入 apk")
PY

# 5) 对齐 + 签名
"${BT}zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"

KS=$PROJ/debug.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
  echo "已生成调试签名"
fi

apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/keeper.apk" "$OUT/aligned.apk"
apksigner verify --print-certs "$OUT/keeper.apk" | head -2

ls -lh "$OUT/keeper.apk"
echo "完成: $OUT/keeper.apk"
