#!/usr/bin/env bash
set -e

FONT_DIR="src/main/res/font"
mkdir -p "$FONT_DIR"

download_font() {
    local dest="$FONT_DIR/$1"
    local url="$2"
    if [ ! -f "$dest" ] || [ ! -s "$dest" ]; then
        echo "Downloading $1..."
        curl -fsSL "$url" -o "$dest" || echo "Warning: failed to download $1"
    fi
}

BASE="https://raw.githubusercontent.com/google/fonts/main/ofl"

download_font "amiri_regular.ttf" "$BASE/amiri/Amiri-Regular.ttf"
download_font "amiri_bold.ttf" "$BASE/amiri/Amiri-Bold.ttf"

download_font "cairo_regular.ttf" "$BASE/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"
download_font "cairo_bold.ttf" "$BASE/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"
download_font "cairo_heavy_regular.ttf" "$BASE/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"
download_font "cairo_heavy_bold.ttf" "$BASE/cairo/Cairo%5Bslnt%2Cwght%5D.ttf"

download_font "tajawal_regular.ttf" "$BASE/tajawal/Tajawal-Regular.ttf"
download_font "tajawal_bold.ttf" "$BASE/tajawal/Tajawal-Bold.ttf"
download_font "tajawal_heavy_regular.ttf" "$BASE/tajawal/Tajawal-ExtraBold.ttf"
download_font "tajawal_heavy_bold.ttf" "$BASE/tajawal/Tajawal-Black.ttf"

download_font "almarai_regular.ttf" "$BASE/almarai/Almarai-Regular.ttf"
download_font "almarai_bold.ttf" "$BASE/almarai/Almarai-Bold.ttf"
download_font "almarai_heavy_regular.ttf" "$BASE/almarai/Almarai-ExtraBold.ttf"
download_font "almarai_heavy_bold.ttf" "$BASE/almarai/Almarai-ExtraBold.ttf"

download_font "scheherazade_regular.ttf" "$BASE/scheherazadenew/ScheherazadeNew-Regular.ttf"
download_font "scheherazade_bold.ttf" "$BASE/scheherazadenew/ScheherazadeNew-Bold.ttf"

download_font "noto_naskh_regular.ttf" "$BASE/notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf"
download_font "noto_naskh_bold.ttf" "$BASE/notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf"

download_font "noto_kufi_regular.ttf" "$BASE/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"
download_font "noto_kufi_bold.ttf" "$BASE/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"
download_font "noto_kufi_heavy_regular.ttf" "$BASE/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"
download_font "noto_kufi_heavy_bold.ttf" "$BASE/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"

download_font "ibm_plex_regular.ttf" "$BASE/ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf"
download_font "ibm_plex_bold.ttf" "$BASE/ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf"
download_font "ibm_plex_heavy_regular.ttf" "$BASE/ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf"
download_font "ibm_plex_heavy_bold.ttf" "$BASE/ibmplexsansarabic/IBMPlexSansArabic-Bold.ttf"

download_font "readex_pro_regular.ttf" "$BASE/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"
download_font "readex_pro_bold.ttf" "$BASE/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"
download_font "readex_pro_heavy_regular.ttf" "$BASE/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"
download_font "readex_pro_heavy_bold.ttf" "$BASE/readexpro/ReadexPro%5BHEXP%2Cwght%5D.ttf"

download_font "rubik_regular.ttf" "$BASE/rubik/Rubik%5Bwght%5D.ttf"
download_font "rubik_bold.ttf" "$BASE/rubik/Rubik%5Bwght%5D.ttf"

download_font "changa_regular.ttf" "$BASE/changa/Changa%5Bwght%5D.ttf"
download_font "changa_bold.ttf" "$BASE/changa/Changa%5Bwght%5D.ttf"
download_font "changa_heavy_regular.ttf" "$BASE/changa/Changa%5Bwght%5D.ttf"
download_font "changa_heavy_bold.ttf" "$BASE/changa/Changa%5Bwght%5D.ttf"

download_font "el_messiri_regular.ttf" "$BASE/elmessiri/ElMessiri%5Bwght%5D.ttf"
download_font "el_messiri_bold.ttf" "$BASE/elmessiri/ElMessiri%5Bwght%5D.ttf"
download_font "el_messiri_heavy_regular.ttf" "$BASE/elmessiri/ElMessiri%5Bwght%5D.ttf"
download_font "el_messiri_heavy_bold.ttf" "$BASE/elmessiri/ElMessiri%5Bwght%5D.ttf"

download_font "lalezar_regular.ttf" "$BASE/lalezar/Lalezar-Regular.ttf"
download_font "lalezar_bold.ttf" "$BASE/lalezar/Lalezar-Regular.ttf"

download_font "lemonada_regular.ttf" "$BASE/lemonada/Lemonada%5Bwght%5D.ttf"
download_font "lemonada_bold.ttf" "$BASE/lemonada/Lemonada%5Bwght%5D.ttf"

download_font "markazi_regular.ttf" "$BASE/markazitext/MarkaziText%5Bwght%5D.ttf"
download_font "markazi_bold.ttf" "$BASE/markazitext/MarkaziText%5Bwght%5D.ttf"

download_font "mada_regular.ttf" "$BASE/mada/Mada%5Bwght%5D.ttf"
download_font "mada_bold.ttf" "$BASE/mada/Mada%5Bwght%5D.ttf"
download_font "mada_heavy_regular.ttf" "$BASE/mada/Mada%5Bwght%5D.ttf"
download_font "mada_heavy_bold.ttf" "$BASE/mada/Mada%5Bwght%5D.ttf"

download_font "reem_kufi_regular.ttf" "$BASE/reemkufi/ReemKufi%5Bwght%5D.ttf"
download_font "reem_kufi_bold.ttf" "$BASE/reemkufi/ReemKufi%5Bwght%5D.ttf"

download_font "aref_ruqaa_regular.ttf" "$BASE/arefruqaa/ArefRuqaa-Regular.ttf"
download_font "aref_ruqaa_bold.ttf" "$BASE/arefruqaa/ArefRuqaa-Bold.ttf"

download_font "harmattan_regular.ttf" "$BASE/harmattan/Harmattan-Regular.ttf"
download_font "harmattan_bold.ttf" "$BASE/harmattan/Harmattan-Bold.ttf"

echo "All Arabic regular and heavy bold fonts downloaded successfully."
