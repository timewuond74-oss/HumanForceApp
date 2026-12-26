#!/usr/bin/env bash
set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FONT_DIR="$SCRIPT_DIR/src/main/res/font"
mkdir -p "$FONT_DIR"

download_font() {
    local dest="$FONT_DIR/$1"
    local url="$2"
    echo "Downloading $1..."
    curl -fsSL "$url" -o "$dest"
}

# 1. Amiri (أميري)
download_font "amiri_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/amiri/Amiri-Regular.ttf"
download_font "amiri_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/amiri/Amiri-Bold.ttf"

# 2. Tajawal (تجوال)
download_font "tajawal_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/tajawal/Tajawal-Regular.ttf"
download_font "tajawal_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/tajawal/Tajawal-Bold.ttf"

# 3. Almarai (المراعي)
download_font "almarai_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/almarai/Almarai-Regular.ttf"
download_font "almarai_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/almarai/Almarai-Bold.ttf"

# 4. Scheherazade New (شهرزاد)
download_font "scheherazade_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/scheherazadenew/ScheherazadeNew-Regular.ttf"
download_font "scheherazade_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/scheherazadenew/ScheherazadeNew-Bold.ttf"

# 5. Cairo (القاهرة)
download_font "cairo_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"
download_font "cairo_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"

# 6. Noto Naskh Arabic (نوتو نسخ)
download_font "noto_naskh_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf"
download_font "noto_naskh_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf"

# 7. Noto Kufi Arabic (نوتو كوفي)
download_font "noto_kufi_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"
download_font "noto_kufi_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"

# 8. IBM Plex Sans Arabic (آي بي إم عربي)
download_font "ibm_plex_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf"
download_font "ibm_plex_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf"

# 9. Readex Pro (ريدكس برو)
download_font "readex_pro_regular.ttf" "https://github.com/google/fonts/raw/main/ofl/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"
download_font "readex_pro_bold.ttf" "https://github.com/google/fonts/raw/main/ofl/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"

echo "All Arabic fonts downloaded successfully into $FONT_DIR"
