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

**mOdpady** to darmowa aplikacja na Androida do sprawdzania terminów wywozu śmieci. Działa bez reklam, bez kont i offline. Interaktywny podgląd, edytor kartki A4 i listę miast sprawdzisz na [ancymon.dev/mOdpady](https://ancymon.dev/mOdpady/).

<div align="center">

[![Podgląd aplikacji mOdpady](assets/demo-preview.webp)](https://ancymon.dev/mOdpady/#demo)

</div>

## Funkcje

- Zapiszesz dowolne adresy w całym kraju i przejrzysz listę posortowaną od najbliższego wywozu.
- Dodasz kompaktowy albo średni widżet na ekran główny, sprawdzisz zasady segregacji 5 frakcji i ustawisz przypomnienie na 19:00 dzień wcześniej.
- Wyeksportujesz prosty plik PDF A4 na lodówkę z ikonami frakcji, wyborem układu oraz rozmiaru druku.
- Wykonasz lokalną kopię zapasową, wyeksportujesz plik `.ics` albo zsynchronizujesz terminy z Kalendarzem Google.
- Przełączysz interfejs między językiem polskim, angielskim, ukraińskim oraz tureckim i pobierzesz nowe wydania APK z GitHuba.

![Najbliższe wywozy, kalendarz, powiadomienia i miasta](assets/showcase-app.png)

![Wydruk PDF, podgląd A4, kopia zapasowa i języki](assets/showcase-pdf.png)

## Miasta

### Działa teraz
- [x] Warszawa przez system `warszawa19115.pl` oraz parser PDF
- [x] Wrocław przez system `ekosystem.wroc.pl`
- [x] Kraków, Poznań, Łódź, Katowice, Szczecin, Gdynia, Zielona Góra, Gorzów Wielkopolski przez bezpośrednie interfejsy miejskie
- [x] Bydgoszcz, Toruń, Lublin, Sosnowiec, Gliwice, Piaseczno przez portale miejskie i arkusze XLSX
- [x] Ponad 6 800 miast i gmin w EcoHarmonogramie, w tym Gdańsk, Białystok, Częstochowa, Rzeszów, Opole, Bielsko-Biała, Tychy, Sopot, Bytom, Zabrze oraz Pruszków

### Do dodania
Miasta publikujące harmonogramy wyłącznie jako skanowane pliki PDF:
- [ ] Olsztyn, Kielce, Radom, Rybnik, Legionowo, Marki

## Instalacja

1. Pobierz plik `mOdpady.apk` z zakładki [Releases](https://github.com/ancym0n/mOdpady/releases/latest) albo ze strony [ancymon.dev/mOdpady](https://ancymon.dev/mOdpady/).
2. Zainstaluj aplikację na telefonie z Androidem 8.0 lub nowszym.
3. Wybierz miasto albo gminę, a potem wskaż ulicę i numer budynku.

## Budowanie

Wymaga JDK 17 lub 21 oraz Android SDK 35 bez kluczy API:

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

## Prywatność i licencja

Aplikacja nie zbiera danych osobowych i nie wyświetla reklam. Zapisane adresy przechowujesz lokalnie w bazie Room, a szczegółowe zasady opisuje [polityka prywatności](https://ancymon.dev/mOdpady/privacy/). Kod działa na licencji [GNU General Public License v3.0](LICENSE).
