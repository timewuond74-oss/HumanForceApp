#!/usr/bin/env bash
# شغّله مرة واحدة من جذر المشروع (يحتاج إنترنت وقت التنزيل فقط)
set -euo pipefail
DIR=app/src/main/res/font
B=https://raw.githubusercontent.com/google/fonts/main/ofl
mkdir -p "$DIR"
get() { curl -fL "$B/$1" -o "$DIR/$2"; }
for w in Regular Bold; do
  l=$(echo "$w" | tr 'A-Z' 'a-z')
  get "amiri/Amiri-$w.ttf" "amiri_$l.ttf"
  get "tajawal/Tajawal-$w.ttf" "tajawal_$l.ttf"
  get "almarai/Almarai-$w.ttf" "almarai_$l.ttf"
  get "scheherazadenew/ScheherazadeNew-$w.ttf" "scheherazade_$l.ttf"
done
echo "تم تنزيل 8 خطوط في $DIR"
