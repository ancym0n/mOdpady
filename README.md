<div align="center">

![mOdpady Banner](assets/banner.png)

<p>
  <a href="https://ancymon.dev/mOdpady/"><img src="https://img.shields.io/badge/Strona-ancymon.dev%2FmOdpady-C41230?labelColor=ECEEF4&style=for-the-badge" alt="Strona WWW" /></a>
  <a href="https://github.com/ancym0n/mOdpady/releases"><img src="https://img.shields.io/github/v/release/ancym0n/mOdpady?color=C41230&label=Wersja&labelColor=ECEEF4&style=for-the-badge" alt="Wersja" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/Licencja-GPLv3-1E8E3E?labelColor=ECEEF4&style=for-the-badge" alt="Licencja GPLv3" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?labelColor=ECEEF4&style=for-the-badge&logo=android&logoColor=34A853" alt="Android 8.0+" />
</p>

<p>
  <a href="https://github.com/ancym0n/mOdpady/releases/latest"><img src="https://img.shields.io/badge/Pobierz_APK-Najnowsze_wydanie-C41230?labelColor=FBECEF&style=for-the-badge&logo=android&logoColor=C41230" alt="Pobierz APK" /></a>
</p>

</div>

**mOdpady** to darmowa aplikacja na Androida do sprawdzania terminów wywozu śmieci. Zero reklam, zero kont i pełna praca offline. Zobacz interaktywny podgląd, edytor kartki A4 i listę miast na [ancymon.dev/mOdpady](https://ancymon.dev/mOdpady/).

<div align="center">

[![Podgląd aplikacji mOdpady](assets/demo-preview.webp)](https://ancymon.dev/mOdpady/#demo)

</div>

## Funkcje

- **Wiele adresów**: lista posortowana od najbliższego wywozu w całym kraju.
- **Widżety i alerty**: widżety na ekran główny, szybka ściągawka segregacji i przypomnienie o 19:00 dzień wcześniej.
- **Wydruk A4**: prosty PDF na lodówkę z ikonami frakcji, wyborem układu i rozmiarem druku.
- **Kopia i kalendarz**: lokalna kopia zapasowa, plik `.ics` oraz opcjonalny Kalendarz Google.
- **4 języki i aktualizacje**: interfejs po polsku, angielsku, ukraińsku i turecku oraz sprawdzanie nowych wydań na GitHubie.

![Najbliższe wywozy, kalendarz, powiadomienia i miasta](assets/showcase-app.png)

![Wydruk PDF, podgląd A4, kopia zapasowa i języki](assets/showcase-pdf.png)

## Miasta

### Działa teraz
- [x] **Warszawa** (`warszawa19115.pl` + parser PDF)
- [x] **Wrocław** (`ekosystem.wroc.pl`)
- [x] **Kraków, Poznań, Łódź, Katowice, Szczecin, Gdynia, Zielona Góra, Gorzów Wielkopolski** (bezpośrednie API miejskie)
- [x] **Bydgoszcz, Toruń, Lublin, Sosnowiec, Gliwice, Piaseczno** (dedykowane portale miejskie i harmonogramy XLSX)
- [x] **6 800+ miast i gmin w EcoHarmonogramie**, w tym Gdańsk, Białystok, Częstochowa, Rzeszów, Opole, Bielsko-Biała, Tychy, Sopot, Bytom, Zabrze i Pruszków

### Do dodania (obecnie wyłącznie skanowane PDF)
- [ ] Olsztyn, Kielce, Radom, Rybnik, Legionowo, Marki

## Instalacja

1. Pobierz `mOdpady.apk` z zakładki [Releases](https://github.com/ancym0n/mOdpady/releases/latest) lub ze strony [ancymon.dev/mOdpady](https://ancymon.dev/mOdpady/).
2. Zainstaluj na telefonie z Androidem 8.0 lub nowszym.
3. Wybierz swoje miasto lub gminę, a następnie znajdź ulicę i numer budynku.

## Budowanie

Wymagane do kompilacji: JDK 17 lub 21 oraz Android SDK 35 (bez kluczy API):

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

## Prywatność i licencja

Aplikacja nie zbiera żadnych danych i nie ma reklam. Szczegóły znajdziesz w [polityce prywatności](https://ancymon.dev/mOdpady/privacy/). Projekt niezależny na licencji [GNU General Public License v3.0](LICENSE).
