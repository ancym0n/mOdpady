package pl.modpady.app.i18n

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import pl.modpady.app.domain.model.WasteFraction
import java.io.File
import java.util.Locale

/** Fast, allocation-light `{key}` template substitution for JSON-localized strings. */
fun String.fmt(vararg args: Pair<String, Any?>): String {
    if (args.isEmpty() || !contains('{')) return this
    var out = this
    for ((key, value) in args) {
        out = out.replace("{$key}", value?.toString().orEmpty())
    }
    return out
}

@Immutable
@Serializable
data class AppStrings(
    val meta: MetaStrings = MetaStrings(),
    val app: BrandStrings = BrandStrings(),
    val common: CommonStrings = CommonStrings(),
    val home: HomeStrings = HomeStrings(),
    val calendarGrid: CalendarGridStrings = CalendarGridStrings(),
    val mapCard: MapCardStrings = MapCardStrings(),
    val locationEditor: LocationEditorStrings = LocationEditorStrings(),
    val onboarding: OnboardingStrings = OnboardingStrings(),
    val pdf: PdfStrings = PdfStrings(),
    val fractions: FractionsStrings = FractionsStrings(),
    val settings: SettingsStrings = SettingsStrings(),
    val snackbar: SnackbarStrings = SnackbarStrings(),
    val notifications: NotificationStrings = NotificationStrings(),
    val widget: WidgetStrings = WidgetStrings(),
    val calendarSync: CalendarSyncStrings = CalendarSyncStrings(),
    val dates: DateAndPluralStrings = DateAndPluralStrings(),
    val syncAndErrors: SyncAndErrorStrings = SyncAndErrorStrings(),
)

@Immutable
@Serializable
data class MetaStrings(
    val languageCode: String = "pl",
    val languageName: String = "Polski",
)

@Immutable
@Serializable
data class BrandStrings(
    val name: String = "mOdpady",
    val wordmarkPrefix: String = "m",
    val wordmarkMain: String = "Odpady",
    val splashSubtitle: String = "Harmonogram wywozu odpadów",
    val defaultCountry: String = "Polska",
    val warsawCity: String = "Warszawa",
    val wroclawCity: String = "Wrocław",
    val fallbackAddressName: String = "Adres",
)

@Immutable
@Serializable
data class CommonStrings(
    val all: String = "Wszystkie",
    val add: String = "Dodaj",
    val addAddress: String = "Dodaj adres",
    val addNextAddress: String = "Dodaj kolejny adres",
    val edit: String = "Edytuj",
    val editAddress: String = "Edytuj adres",
    val delete: String = "Usuń",
    val save: String = "Zapisz",
    val cancel: String = "Anuluj",
    val close: String = "Zamknij",
    val hide: String = "Ukryj",
    val back: String = "Wróć",
    val stepBack: String = "Wstecz",
    val next: String = "Dalej",
    val skip: String = "Pomiń",
    val retry: String = "Ponów",
    val clear: String = "Wyczyść",
    val choose: String = "Wybierz",
    val selected: String = "Wybrano",
    val refresh: String = "Odśwież",
    val settings: String = "Ustawienia",
    val open: String = "Otwórz",
    val share: String = "Udostępnij",
    val github: String = "GitHub",
    val downloadsFolder: String = "Pobrane",
    val phoneStorage: String = "Pamięć telefonu",
)

@Immutable
@Serializable
data class HomeStrings(
    val refreshingFallback: String = "Odświeżanie...",
    val updateAvailableTitle: String = "Dostępna wersja {version}",
    val updateDownloadingSubtitle: String = "Pobieranie aktualizacji ({percent}%)",
    val updateSavedSubtitle: String = "Zapisano w Pobranych: {file}",
    val updateReadySubtitle: String = "Nowa wersja jest gotowa do pobrania",
    val openDownloadsButton: String = "Otwórz Pobrane",
    val downloadUpdateButton: String = "Pobierz",
    val viewReleaseButton: String = "Zobacz zmiany",
    val scheduleChangeSingle: String = "Zmiana w harmonogramie",
    val scheduleChangeMany: String = "Zmiany w harmonogramie ({count})",
    val calendarPromptTitle: String = "Kalendarz Google",
    val calendarPromptSubtitle: String = "Dodawaj terminy wywozu do swojego kalendarza",
    val nearestSectionTitle: String = "Najbliższe wywozy",
    val nearestSortLabel: String = "Od najbliższego",
    val closestBadge: String = "Najbliżej",
    val noPlannedDates: String = "Brak zaplanowanych wywozów",
    val editNamedContentDesc: String = "Edytuj {name}",
    val detailsNamedContentDesc: String = "Harmonogram: {name}",
    val singleHeroEyebrow: String = "Najbliższy wywóz",
    val addressSectionTitle: String = "Adres",
    val onDemandFootnote: String = "Wywóz na zgłoszenie (19115): {fractions}",
    val scheduleSectionTitle: String = "Harmonogram",
    val viewList: String = "Lista",
    val viewCalendar: String = "Kalendarz",
    val pdfCardTitle: String = "Wydruk na lodówkę",
    val pdfCardSubtitle: String = "Czytelna kartka A4 z ikonami frakcji",
    val pdfCardBadge: String = "PDF",
    val emptyWithLocationsTitle: String = "Brak pobranego harmonogramu",
    val emptyWithLocationsBody: String = "Pobierz aktualne terminy wywozu dla swojego adresu",
    val emptyWithLocationsCta: String = "Pobierz harmonogram",
    val emptyNoLocationsTitle: String = "Dodaj swój adres",
    val emptyNoLocationsBody: String = "Wpisz miasto, ulicę i numer budynku. Obsługujemy Warszawę, Kraków, Wrocław, Gdańsk i ponad 6 800 gmin.",
    val emptyNoLocationsCta: String = "Dodaj adres",
)

@Immutable
@Serializable
data class CalendarGridStrings(
    val prevMonthContentDesc: String = "Poprzedni miesiąc",
    val nextMonthContentDesc: String = "Następny miesiąc",
    val weekdaysHeader: List<String> = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "Sb", "Nd"),
    val noPickupOnDay: String = "Brak wywozu w tym dniu",
)

@Immutable
@Serializable
data class MapCardStrings(
    val openInGoogleMaps: String = "Otwórz w Mapach Google",
    val locationPinContentDesc: String = "Lokalizacja na mapie",
    val osmAttribution: String = "© OpenStreetMap",
)

@Immutable
@Serializable
data class LocationEditorStrings(
    val addTitle: String = "Dodaj adres",
    val editTitle: String = "Edytuj adres",
    val searchLabel: String = "Miasto, ulica i numer",
    val searchPlaceholder: String = "np. Marszałkowska 1 lub Gdańsk, Długa 1",
    val badgeGoogle: String = "Google",
    val badgeWarsaw: String = "19115",
    val badgeWroclaw: String = "Wrocław",
    val badgeEco: String = "Eco",
    val badgeMunicipal: String = "Miasto",
    val badgeMap: String = "Mapa",
    val emptySuggestionsHint: String = "Brak podpowiedzi. Wpisz miasto, ulicę i numer budynku.",
    val resolvingPointStatus: String = "Szukanie harmonogramu dla adresu...",
    val matchedViaGoogle: String = "Znaleziono harmonogram dla tego adresu",
    val matchedDirect: String = "Znaleziono harmonogram dla tego adresu",
    val unmatchedPointWarning: String = "Nie znaleźliśmy jeszcze harmonogramu. Dopisz numer budynku lub wybierz adres z listy.",
    val labelFieldTitle: String = "Nazwa miejsca (opcjonalnie)",
    val labelFieldPlaceholder: String = "np. Dom, Praca, Rodzice",
    val presetLabels: List<String> = listOf("Dom", "Praca", "Mieszkanie", "Rodzice"),
    val streetFieldTitle: String = "Ulica i numer",
    val postalCodeFieldTitle: String = "Kod",
    val postalCodePlaceholder: String = "00-001",
    val cityStepLabel: String = "Wybierz miasto lub gminę",
    val citySearchLabel: String = "Miasto lub gmina",
    val citySearchPlaceholder: String = "np. Warszawa, Kraków, Wrocław, Gdańsk",
    val popularCitiesTitle: String = "Popularne miasta",
    val supportedCitiesFootnote: String = "Obsługujemy ponad 6 800 miast i gmin w Polsce. Kolejne dodajemy w aktualizacjach.",
    val changeCityButton: String = "Zmień",
    val streetSearchLabel: String = "Ulica i numer budynku",
    val streetSearchPlaceholderGeneric: String = "np. Długa 1",
    val streetSearchPlaceholderWarsaw: String = "np. Marszałkowska 1",
    val streetSearchPlaceholderWroclaw: String = "np. Świdnicka 12",
    val streetEmptyHint: String = "Nie znaleziono ulicy w tym mieście. Sprawdź pisownię lub wpisz samą nazwę ulicy.",
    val unsupportedCityTitle: String = "To miasto nie jest jeszcze obsługiwane",
    val unsupportedNamedCityTitle: String = "{city} nie jest jeszcze obsługiwane",
    val unsupportedCityBody: String = "Kolejne miasta dodamy w przyszłych aktualizacjach. Wybierz inną miejscowość z obsługiwanej listy.",
    val homonymCityNotice: String = "Miasto {city} nie jest jeszcze obsługiwane. Powyższe wyniki dotyczą mniejszych miejscowości o tej samej nazwie.",
    val cityCatalogErrorTitle: String = "Nie udało się wczytać listy miast",
    val cityCatalogErrorBody: String = "Sprawdź połączenie z internetem i spróbuj ponownie.",
    val cityCatalogRetryButton: String = "Spróbuj ponownie",
    val villageAutoListHint: String = "Wybierz ulicę lub rejon z listy poniżej",
)

@Immutable
@Serializable
data class OnboardingStrings(
    val addFirstAddressCta: String = "Dodaj adres",
    val finishCta: String = "Otwórz harmonogram",
    val step1EmptyTitle: String = "Wybierz swoje miasto",
    val step1EmptyBody: String = "Najpierw wybierz miasto lub gminę, a potem znajdź swoją ulicę. Kolejne miasta dodajemy w aktualizacjach.",
    val step1ListTitle: String = "Zapisane adresy",
    val step1ListBody: String = "Możesz dodać kolejny adres lub przejść dalej",
    val step1SearchLabel: String = "Miasto, ulica i numer",
    val step1SearchPlaceholder: String = "np. Marszałkowska 1 lub Gdańsk, Długa 1",
    val step2Title: String = "Powiadomienia i kalendarz",
    val step2Body: String = "Włącz przypomnienia przed wywozem. Możesz też połączyć swój Kalendarz Google.",
    val step2NotifCardTitle: String = "Powiadomienia",
    val step2EveningTitle: String = "Przypomnienie wieczorem (19:00)",
    val step2EveningSubtitle: String = "Dzień przed wywozem",
    val step2UpdatesTitle: String = "Pasek postępu przy odświeżaniu",
    val step2UpdatesSubtitle: String = "Widoczny tylko podczas pobierania",
    val step2CalendarCardTitle: String = "Kalendarz Google",
    val step2CalendarSubtitle: String = "Opcjonalna synchronizacja terminów",
    val step2ShowCalendarsButton: String = "Wybierz kalendarz",
    val step2NoCalendars: String = "Brak dostępnych kalendarzy na telefonie",
    val step3SyncingTitle: String = "Pobieranie harmonogramu",
    val step3SyncingFallback: String = "Sprawdzanie najbliższych wywozów...",
    val step3ErrorTitle: String = "Nie udało się pobrać danych",
    val step3ErrorFallback: String = "Sprawdź połączenie z internetem i spróbuj ponownie",
    val step3ReadyTitle: String = "Harmonogram gotowy",
    val step3ReadyBody: String = "Zapisane terminy wywozu: {count}",
    val step3RetryButton: String = "Spróbuj ponownie",
)

@Immutable
@Serializable
data class PdfStrings(
    val sheetTitle: String = "Wydruk na lodówkę",
    val selectAtLeastOneAddress: String = "Wybierz co najmniej jeden adres",
    val selectAtLeastOneFraction: String = "Wybierz co najmniej jedną frakcję",
    val subtitleTemplate: String = "{pages} · {events}",
    val subtitleFallback: String = "Czytelny plan na kartce A4",
    val previewSelectAddress: String = "Wybierz adres",
    val previewAllAddresses: String = "Wszystkie adresy ({count})",
    val previewSeparatePages: String = "Osobne strony A4",
    val previewCombinedList: String = "Wspólna lista A4",
    val layoutSectionTitle: String = "Układ stron",
    val layoutSeparate: String = "Osobne strony",
    val layoutChronological: String = "Wspólna lista",
    val sortSectionTitle: String = "Kolejność",
    val sortByDate: String = "Według daty",
    val sortByFraction: String = "Według frakcji",
    val scaleSectionTitle: String = "Rozmiar druku",
    val scaleStandard: String = "Standard",
    val scaleStandardDesc: String = "Jeden adres na stronę A4 · zwięzły układ",
    val scaleLarge: String = "Duży",
    val scaleLargeDesc: String = "Większy tekst i ikony · wygodny na lodówkę",
    val scaleExtraLarge: String = "Bardzo duży",
    val scaleExtraLargeDesc: String = "Największy tekst · czytelny z daleka",
    val addressesSectionTitle: String = "Adresy",
    val fractionsSectionTitle: String = "Frakcje",
    val periodSectionTitle: String = "Zakres dat",
    val rangeNext30Days: String = "Najbliższe 30 dni",
    val rangeCurrentAndNextMonth: String = "Ten i przyszły miesiąc",
    val rangeAllAvailable: String = "Cały harmonogram",
    val createPdfButton: String = "Utwórz PDF",
    val readyBannerTitle: String = "PDF gotowy ({pages})",
    val saveToPhoneButton: String = "Zapisz na telefonie",
    val savedInDownloadsButton: String = "Zapisano w Pobranych",
    val savedOnPhoneLabel: String = "Zapisano na telefonie",
    val savedInFolderLabel: String = "Zapisano ({folder}): {file}",
    val shareChooserTitle: String = "Udostępnij harmonogram PDF",
    val shareSubject: String = "Harmonogram wywozu odpadów · mOdpady",
    val fileNamePrefix: String = "mOdpady-harmonogram",
    val docEyebrow: String = "HARMONOGRAM WYWOZU ODPADÓW",
    val docEyebrowContinuation: String = "HARMONOGRAM WYWOZU ODPADÓW (CIĄG DALSZY)",
    val docCombinedTitle: String = "Wszystkie adresy",
    val docContinuationSuffix: String = "(ciąg dalszy)",
    val docEmptyNotice: String = "Brak zaplanowanych wywozów w wybranym zakresie.",
    val docDateRangeTemplate: String = "{from} do {to}",
    val docOnDemandNote: String = "Wywóz na zgłoszenie: {fractions}.",
    val docFooterLeft: String = "mOdpady  |  Źródło: {source}  |  Wygenerowano: {date}",
    val docFooterPage: String = "Strona {page} z {total}",
    val docColDate: String = "DATA",
    val docColDay: String = "DZIEŃ",
    val docColAddress: String = "ADRES",
    val docColFraction: String = "FRAKCJA",
    val docWeekdaysShort: List<String> = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "Sb", "Nd"),
    val sourceWarsaw: String = "Warszawa 19115",
    val sourceWroclaw: String = "Ekosystem Wrocław",
    val sourceEco: String = "EcoHarmonogram",
    val sourceMunicipal: String = "Harmonogramy miejskie",
)

@Immutable
@Serializable
data class FractionTextEntry(
    val displayName: String,
    val shortName: String,
    val officialName: String,
    val containerLabel: String,
    val putIn: List<String>,
    val doNotPutIn: List<String>,
)

@Immutable
@Serializable
data class FractionsStrings(
    val putInTitle: String = "Wrzucaj",
    val doNotPutInTitle: String = "Nie wrzucaj",
    val zm: FractionTextEntry = FractionTextEntry(
        displayName = "Zmieszane",
        shortName = "Zmieszane",
        officialName = "Zmieszane odpady komunalne",
        containerLabel = "Czarny pojemnik",
        putIn = listOf(
            "Resztki mięsa, kości i nabiału",
            "Zużyte ręczniki papierowe, chusteczki i paragony",
            "Zabrudzone i zatłuszczone opakowania z papieru",
            "Zbite naczynia, porcelana, pieluchy i kurz z odkurzacza",
        ),
        doNotPutIn = listOf(
            "Surowce do segregacji: papier, szkło, plastik i metal",
            "Leki, baterie i elektroodpady (oddaj do PSZOK-u lub apteki)",
            "Gruz budowlany, opony i farby",
        ),
    ),
    val mt: FractionTextEntry = FractionTextEntry(
        displayName = "Plastik i metal",
        shortName = "Plastik i metal",
        officialName = "Metale i tworzywa sztuczne",
        containerLabel = "Żółty pojemnik lub worek",
        putIn = listOf(
            "Zgniecione butelki plastikowe PET i nakrętki",
            "Opakowania po jogurtach, kosmetykach i chemii",
            "Kartony po mleku i sokach (Tetra Pak)",
            "Puszki aluminiowe, kapsle, zakrętki i folia aluminiowa",
            "Torby, reklamówki i worki foliowe",
        ),
        doNotPutIn = listOf(
            "Opakowania z resztkami leków lub farb",
            "Baterie, akumulatory i drobna elektronika",
            "Części samochodowe i styropian budowlany",
            "Brudne opakowania po olejach silnikowych",
        ),
    ),
    val op: FractionTextEntry = FractionTextEntry(
        displayName = "Papier",
        shortName = "Papier",
        officialName = "Papier",
        containerLabel = "Niebieski pojemnik lub worek",
        putIn = listOf(
            "Gazety, czasopisma, ulotki i katalogi",
            "Czyste pudełka kartonowe i tektura falista",
            "Zeszyty, książki i papier biurowy",
            "Torby papierowe i opakowania z papieru",
        ),
        doNotPutIn = listOf(
            "Zatłuszczony lub mokry papier (np. po pizzy)",
            "Ręczniki papierowe i zużyte chusteczki higieniczne",
            "Kartony po mleku i sokach (wrzuć do żółtego pojemnika)",
            "Paragony i wydruki z terminala (papier termiczny)",
        ),
    ),
    val os: FractionTextEntry = FractionTextEntry(
        displayName = "Szkło",
        shortName = "Szkło",
        officialName = "Szkło",
        containerLabel = "Zielony pojemnik lub worek",
        putIn = listOf(
            "Puste butelki szklane po napojach i żywności",
            "Słoiki bez zakrętek (wystarczy opróżnić, nie trzeba myć)",
            "Szklane opakowania po kosmetykach",
            "Szkło bezbarwne i kolorowe razem",
        ),
        doNotPutIn = listOf(
            "Ceramika, porcelana, fajans i doniczki",
            "Szklanki, kieliszki, żarówki i świetlówki",
            "Szyby okienne, lustra i naczynia żaroodporne",
            "Opakowania po lekach i termometry",
        ),
    ),
    val bk: FractionTextEntry = FractionTextEntry(
        displayName = "Bio",
        shortName = "Bio",
        officialName = "Bio (odpady kuchenne)",
        containerLabel = "Brązowy pojemnik",
        putIn = listOf(
            "Obierki i resztki warzyw oraz owoców",
            "Fusy po kawie i herbacie (bez plastikowych torebek)",
            "Skorupki jajek i czerstwe pieczywo",
            "Zwiędłe kwiaty cięte i drobne rośliny doniczkowe",
        ),
        doNotPutIn = listOf(
            "Mięso, kości, ości i tłuszcze zwierzęce",
            "Ziemia, kamienie i popiół z kominka",
            "Odchody zwierząt i żwirek z kuwety",
            "Worki foliowe (wyrzucaj luzem lub w worku papierowym)",
        ),
    ),
    val oz: FractionTextEntry = FractionTextEntry(
        displayName = "Zielone",
        shortName = "Zielone",
        officialName = "Odpady zielone",
        containerLabel = "Szary worek na odpady zielone",
        putIn = listOf(
            "Skoszona trawa i opadłe liście",
            "Drobne rozdrobnione gałęzie krzewów i drzew",
            "Chwasty i resztki roślin ogrodowych bez ziemi",
            "Kwiaty z ogrodu i zgrabione igliwie",
        ),
        doNotPutIn = listOf(
            "Ziemia, darń z korzeniami i kamienie",
            "Grube pnie, konary i impregnowane drewno",
            "Resztki kuchenne (wrzuć do brązowego pojemnika Bio)",
            "Donice plastikowe i sznurki",
        ),
    ),
    val wg: FractionTextEntry = FractionTextEntry(
        displayName = "Gabaryty",
        shortName = "Gabaryty",
        officialName = "Odpady wielkogabarytowe",
        containerLabel = "Wystaw przed posesję lub oddaj do PSZOK-u",
        putIn = listOf(
            "Stare meble: szafy, stoły, krzesła, fotele i kanapy",
            "Materace, dywany i wykładziny",
            "Wózki dziecięce, rowery i duże zabawki",
            "Duże donice i meble ogrodowe",
        ),
        doNotPutIn = listOf(
            "Sprzęt elektryczny i AGD (lodówki, pralki, telewizory)",
            "Gruz, okna, drzwi, wanny i ceramika łazienkowa",
            "Opony samochodowe i części pojazdów",
            "Drobne odpady zapakowane w zwykłe worki",
        ),
    ),
    val bg: FractionTextEntry = FractionTextEntry(
        displayName = "Bio gastr.",
        shortName = "Bio gastr.",
        officialName = "Bioodpady gastronomiczne",
        containerLabel = "Brązowy pojemnik gastronomiczny",
        putIn = listOf(
            "Resztki jedzenia pochodzenia roślinnego z kuchni",
            "Obierki warzyw, owoców i fusy po napojach",
            "Czerstwe pieczywo i niespożyte produkty bez opakowań",
            "Skorupki jajek",
        ),
        doNotPutIn = listOf(
            "Opakowania plastikowe, folie i tacki styropianowe",
            "Zużyty olej smażalniczy (wymaga osobnego odbioru)",
            "Szkło, sztućce jednorazowe i serwetki foliowane",
        ),
    ),
) {
    fun entryFor(fraction: WasteFraction): FractionTextEntry = when (fraction) {
        WasteFraction.ZM -> zm
        WasteFraction.MT -> mt
        WasteFraction.OP -> op
        WasteFraction.OS -> os
        WasteFraction.BK -> bk
        WasteFraction.OZ -> oz
        WasteFraction.WG -> wg
        WasteFraction.BG -> bg
    }
}

@Immutable
@Serializable
data class SettingsStrings(
    val screenTitle: String = "Ustawienia",
    val calendarTitle: String = "Kalendarz Google",
    val calendarDisconnected: String = "Niepołączony",
    val calendarConnectedAccount: String = "Konto: {account}",
    val calendarSyncedCount: String = "Zapisano w kalendarzu: {events}",
    val calendarReadyToSync: String = "Gotowy do synchronizacji",
    val calendarChooseAccountButton: String = "Połącz kalendarz",
    val calendarChangeAccountLabel: String = "Konto kalendarza",
    val calendarNoneFound: String = "Brak dostępnych kalendarzy na telefonie",
    val calendarPerFractionHint: String = "Każda frakcja trafia do kalendarza jako osobne wydarzenie we własnym kolorze",
    val calendarSyncButton: String = "Synchronizuj",
    val calendarDisconnectButton: String = "Odłącz",
    val calendarPurgeTitle: String = "Wyczyść wpisy z kalendarza",
    val calendarPurgeSubtitle: String = "Usuwa wyłącznie terminy dodane przez mOdpady",
    val pdfPrintButton: String = "Wydruk PDF",
    val icsExportButton: String = "Plik .ics",
    val icsShareChooserTitle: String = "Udostępnij plik kalendarza (.ics)",
    val addressesTitle: String = "Adresy",
    val widgetSectionTitle: String = "Adres na widżecie",
    val widgetDescription: String = "Układ widżetu sam dopasowuje się do rozmiaru od 2×1 do 4×3",
    val onDemandFootnote: String = "Wywóz na zgłoszenie: {fractions}",
    val backupTitle: String = "Kopia zapasowa",
    val backupLastSavedSubtitle: String = "Ostatnia kopia: {time}",
    val backupDefaultSubtitle: String = "Plik JSON w folderze Pobrane",
    val backupFileLabel: String = "Plik: {file}",
    val backupAddressCountLabel: String = "Zapisane adresy: {count}",
    val backupDescription: String = "Kopia zawiera Twoje adresy i ustawienia przypomnień. Dane nie opuszczają telefonu.",
    val backupSaveButton: String = "Zapisz kopię",
    val backupRestoreButton: String = "Przywróć",
    val backupFilePrefix: String = "mOdpady-kopia",
    val textScaleTitle: String = "Rozmiar tekstu",
    val textScaleStandard: String = "Standard",
    val textScaleLarge: String = "Duży",
    val textScaleExtraLarge: String = "Bardzo duży",
    val textScaleStandardSubtitle: String = "Zgodny z ustawieniami systemu",
    val textScaleLargeSubtitle: String = "Powiększone napisy na wszystkich ekranach",
    val textScaleExtraLargeSubtitle: String = "Największe napisy i maksymalna czytelność",
    val languageTitle: String = "Język",
    val languageSystemOption: String = "Systemowy",
    val languageSubtitleSystem: String = "Zgodny z językiem telefonu",
    val languageSubtitleManual: String = "Wybrany: {language}",
    val notificationsTitle: String = "Powiadomienia",
    val eveningReminderTitle: String = "Przypomnienie wieczorem ({hour}:00)",
    val eveningReminderSubtitle: String = "Dzień przed wywozem",
    val eveningHourLabel: String = "Godzina przypomnienia",
    val morningReminderTitle: String = "Przypomnienie rano ({hour}:00)",
    val morningReminderSubtitle: String = "W dniu wywozu",
    val morningHourLabel: String = "Godzina przypomnienia",
    val scheduleChangesSwitchTitle: String = "Zmiany w harmonogramie",
    val scheduleChangesSwitchSubtitle: String = "Powiadamiaj o przesunięciach i nowych miesiącach",
    val syncProgressSwitchTitle: String = "Pasek postępu przy odświeżaniu",
    val syncProgressSwitchSubtitle: String = "Widoczny na pasku powiadomień tylko podczas pobierania",
    val sendTestNotificationButton: String = "Wyślij powiadomienie testowe",
    val syncCardTitle: String = "Odświeżanie harmonogramu",
    val syncFrequencyLabel: String = "Automatyczne sprawdzanie w tle",
    val syncEvery12h: String = "Co 12 godz.",
    val syncDaily: String = "Raz dziennie",
    val syncEvery2d: String = "Co 2 dni",
    val syncMonthBoundaryTitle: String = "Częściej pod koniec miesiąca",
    val syncMonthBoundarySubtitle: String = "Szybciej pobiera harmonogram na kolejny miesiąc",
    val syncNowButton: String = "Odśwież teraz",
    val changeHistoryTitle: String = "Historia zmian",
    val batteryTitle: String = "Bateria i praca w tle",
    val batteryDescription: String = "Na telefonach Samsung, Xiaomi czy Motorola ustaw dla mOdpady tryb baterii „Bez ograniczeń”, aby przypomnienia zawsze przychodziły na czas.",
    val batteryOpenSettingsButton: String = "Ustawienia baterii",
    val aboutVersionLine: String = "Wersja {version} · aktualizacje z GitHuba",
    val aboutCoverageLine: String = "Warszawa · Wrocław · Gdańsk i gminy z EcoHarmonogramu",
    val aboutDownloadingUpdate: String = "Pobieranie wersji {version} ({percent}%)",
    val aboutDownloadedUpdate: String = "Pobrano plik {file}",
    val aboutAvailableUpdate: String = "Dostępna nowa wersja {version}",
    val aboutDownloadVersionButton: String = "Pobierz {version}",
    val aboutCheckUpdatesButton: String = "Sprawdź aktualizacje",
    val dialogSwitchCalendarTitle: String = "Zmienić kalendarz?",
    val dialogSwitchCalendarBody: String = "Czy przenieść dotychczasowe terminy wywozu ze starego kalendarza do nowego?",
    val dialogSwitchMoveButton: String = "Przenieś terminy",
    val dialogSwitchOnlyButton: String = "Zmień bez przenoszenia",
    val dialogPurgeTitle: String = "Usunąć terminy z kalendarza?",
    val dialogPurgeBody: String = "Usuniemy wyłącznie terminy wywozu dodane przez mOdpady. Twoje prywatne wydarzenia pozostaną bez zmian.",
    val dialogPurgeDisableCheckbox: String = "Wyłącz automatyczną synchronizację kalendarza",
    val dialogPurgeConfirmButton: String = "Usuń terminy",
    val dialogDeleteLocationTitle: String = "Usunąć „{name}”?",
    val dialogDeleteLocationBody: String = "Znikną zapisane terminy dla adresu {street} oraz powiązane wpisy z kalendarza.",
)

@Immutable
@Serializable
data class SnackbarStrings(
    val updateAvailable: String = "Dostępna nowa wersja {version}",
    val updateUpToDate: String = "Masz najnowszą wersję ({version})",
    val updateDownloaded: String = "Zapisano w Pobranych: {file}",
    val updateDownloadFailed: String = "Nie udało się pobrać aktualizacji · otwórz wydanie na GitHubie",
    val openDownloadsForApkHint: String = "Otwórz folder Pobrane i zainstaluj pobrany plik",
    val openDownloadsToInstallHint: String = "Otwórz folder Pobrane, aby zainstalować nową wersję",
    val backupSavedInFolder: String = "Zapisano kopię ({folder}): {file}",
    val backupSavedCount: String = "Zapisano kopię zapasową (adresy: {count})",
    val backupSaveFailed: String = "Nie udało się zapisać kopii zapasowej",
    val backupInvalidFile: String = "Ten plik kopii zapasowej jest nieprawidłowy",
    val backupRestoredAddresses: String = "Przywrócono kopię zapasową (nowe adresy: {count})",
    val backupRestoredSettingsOnly: String = "Przywrócono ustawienia · adresy były już na liście",
    val scheduleUpdatedWithChanges: String = "Zaktualizowano harmonogram · zmiany: {count}",
    val scheduleUpToDate: String = "Harmonogram jest aktualny",
    val noActiveLocations: String = "Dodaj najpierw adres",
    val locationAdded: String = "Dodano adres {name}",
    val locationSaved: String = "Zapisano: {name}",
    val locationDeleted: String = "Usunięto adres {name}",
    val calendarAddedEvents: String = "Dodano {events} do {target}",
    val calendarUpdatedEvents: String = "Zaktualizowano kalendarz (terminy: {count})",
    val calendarUpToDateEvents: String = "Kalendarz jest aktualny (terminy: {count})",
    val calendarNoUpcomingEvents: String = "Brak nadchodzących terminów do zapisania",
    val calendarDisconnected: String = "Odłączono kalendarz",
    val calendarPermissionRequired: String = "Zezwól na dostęp do kalendarza",
    val calendarSelectAccountFirst: String = "Wybierz najpierw kalendarz",
    val calendarPurgePermissionRequired: String = "Zezwól na dostęp do kalendarza, aby usunąć wpisy",
    val calendarDeletedEntries: String = "Usunięto {entries} z Kalendarza Google",
    val calendarNothingToDelete: String = "Nie znaleziono wpisów do usunięcia",
    val icsNoEventsToExport: String = "Brak terminów do wyeksportowania",
    val pdfCreateFailed: String = "Nie udało się przygotować pliku PDF",
    val pdfSavedInFolder: String = "Zapisano PDF w folderze {folder}: {file}",
    val pdfSavedOnPhone: String = "Zapisano PDF na telefonie",
    val pdfSaveFailed: String = "Nie udało się zapisać pliku PDF",
    val pdfNoViewerApp: String = "Brak aplikacji do otwierania PDF · użyj opcji Zapisz lub Udostępnij",
    val testNotificationSent: String = "Wysłano powiadomienie testowe",
    val enableNotificationsInSystem: String = "Włącz powiadomienia w ustawieniach systemu",
)

@Immutable
@Serializable
data class NotificationStrings(
    val channelSyncName: String = "Odświeżanie i zapis plików",
    val channelSyncDesc: String = "Tymczasowy pasek postępu podczas odświeżania harmonogramu i zapisywania plików.",
    val channelChangesName: String = "Zmiany w harmonogramie",
    val channelChangesDesc: String = "Powiadomienia o przesuniętych terminach i nowych miesiącach.",
    val channelRemindersName: String = "Przypomnienia o wywozie",
    val channelRemindersDesc: String = "Wieczorne i poranne przypomnienia przed wywozem odpadów.",
    val eveningReminderTitle: String = "Jutro wywóz · {location}",
    val eveningReminderBody: String = "Wystaw pojemniki: {fractions} ({date})",
    val morningReminderTitle: String = "Dzisiaj wywóz · {location}",
    val morningReminderBody: String = "Pamiętaj o wystawieniu: {fractions}",
    val testTitle: String = "Jutro wywóz · przykład",
    val testBody: String = "Plastik i metal, Papier · powiadomienia działają prawidłowo",
    val changeMovedTitle: String = "Zmiana terminu wywozu",
    val changeCancelledTitle: String = "Odwołany termin wywozu",
    val changeAddedTitle: String = "Nowe terminy wywozu",
    val syncDefaultDetail: String = "Odświeżanie harmonogramu...",
    val syncStartDetail: String = "Sprawdzanie terminów wywozu...",
    val syncDownloadingDetail: String = "Pobieranie harmonogramu: {name} ({percent}%)",
    val syncUpdatingDetail: String = "Zapisywanie zmian...",
    val pdfGeneratingTitle: String = "Tworzenie PDF",
    val pdfPreparingDetail: String = "Układanie stron A4...",
    val pdfPageProgressDetail: String = "Strona {page} z {total}",
    val pdfSavingTitle: String = "Zapisywanie PDF",
    val icsExportingTitle: String = "Eksport kalendarza (.ics)",
    val icsPreparingDetail: String = "Tworzenie pliku z terminami...",
    val backupSavingTitle: String = "Zapisywanie kopii zapasowej",
    val backupLoadingTitle: String = "Przywracanie kopii zapasowej",
    val backupLoadingDetail: String = "Wczytywanie adresów i ustawień...",
    val updateDownloadingTitle: String = "Pobieranie aktualizacji",
    val updateVersionDetail: String = "Wersja {version}",
    val updateVersionPercentDetail: String = "Wersja {version} ({percent}%)",
)

@Immutable
@Serializable
data class WidgetStrings(
    val pickerName: String = "mOdpady · najbliższe wywozy",
    val pickerDescription: String = "Najbliższe terminy wywozu z ikonami frakcji, automatycznie dopasowane do rozmiaru.",
    val emptyTitle: String = "Dodaj adres",
    val emptySubtitle: String = "Stuknij, aby ustawić harmonogram",
    val noDatesShort: String = "Brak terminów",
    val noDatesLong: String = "Brak zaplanowanych wywozów",
    val nextLabel: String = "Kolejny:",
    val thenTemplate: String = "{name} · kolejny {date}",
    val upcomingHeader: String = "KOLEJNE TERMINY",
)

@Immutable
@Serializable
data class CalendarSyncStrings(
    val eventTitleTemplate: String = "{fraction} ({location})",
    val descFractionPrefix: String = "Frakcja: {fraction}",
    val descAddressPrefix: String = "Adres: {address}",
    val descSourceLine: String = "Źródło: {source}",
    val descAppLine: String = "Aplikacja: mOdpady",
    val icsCalendarTitle: String = "mOdpady · harmonogram wywozu",
    val icsShareSubject: String = "Harmonogram wywozu odpadów · mOdpady",
    val providerGoogle: String = "Google",
    val providerOutlook: String = "Outlook",
    val providerPhone: String = "Telefon",
    val providerDefault: String = "Kalendarz",
    val targetDefaultGenitive: String = "Kalendarza",
    val targetGoogleGenitive: String = "Kalendarza Google",
)

@Immutable
@Serializable
data class DateAndPluralStrings(
    val daysAgo: String = "{count} dni temu",
    val yesterday: String = "Wczoraj",
    val today: String = "Dzisiaj",
    val tomorrow: String = "Jutro",
    val dayAfterTomorrow: String = "Pojutrze",
    val inDays: String = "Za {count} dni",
    val monthsNominative: List<String> = listOf("styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec", "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień"),
    val monthsGenitive: List<String> = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia"),
    val monthsAbbrev: List<String> = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru"),
    val weekdaysFull: List<String> = listOf("Poniedziałek", "Wtorek", "Środa", "Czwartek", "Piątek", "Sobota", "Niedziela"),
    val weekdaysShort: List<String> = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "Sb", "Nd"),
    val weekdaysCompact: List<String> = listOf("pon.", "wt.", "śr.", "czw.", "pt.", "sob.", "niedz."),
    val syncedToday: String = "Odświeżono o {time}",
    val syncedYesterday: String = "Odświeżono wczoraj o {time}",
    val syncedOnDate: String = "Odświeżono {date}",
    val syncedFallback: String = "Warszawa 19115",
    val pluralEventOne: String = "{count} termin",
    val pluralEventFew: String = "{count} terminy",
    val pluralEventMany: String = "{count} terminów",
    val pluralNewTermOne: String = "{count} nowy termin",
    val pluralNewTermFew: String = "{count} nowe terminy",
    val pluralNewTermMany: String = "{count} nowych terminów",
    val pluralEntryOne: String = "{count} wpis",
    val pluralEntryFew: String = "{count} wpisy",
    val pluralEntryMany: String = "{count} wpisów",
    val pluralPageOne: String = "{count} strona",
    val pluralPageFew: String = "{count} strony",
    val pluralPageMany: String = "{count} stron",
)

@Immutable
@Serializable
data class SyncAndErrorStrings(
    val statusChecking: String = "Sprawdzanie harmonogramu...",
    val statusDownloading: String = "Odświeżanie: {name}...",
    val statusCalendarSync: String = "Aktualizacja kalendarza...",
    val logDetectedChanges: String = "Wykryte zmiany: {count}",
    val logUpToDate: String = "Harmonogram aktualny ({names})",
    val diffMoved: String = "{fraction} ({location}): zmiana terminu z {oldDate} na {newDate}",
    val diffCancelled: String = "{fraction} ({location}): odwołano wywóz {oldDate}",
    val diffAdded: String = "{fraction} ({location}): nowy termin {newDate}",
    val diffMonthAdded: String = "{location}: dodano {terms} na {month} {year}",
    val diffInitial: String = "Pobrano harmonogram dla adresu {location} (do {horizonEnd}, terminy: {count})",
    val errorFetchGeneric: String = "Nie udało się odświeżyć harmonogramu dla adresu {name}",
    val errorWarsawLayoutOrBreak: String = "Serwis Warszawa 19115 jest chwilowo niedostępny. Wcześniej pobrane terminy pozostają widoczne.",
    val errorWarsawTechBreakSaved: String = "Trwa przerwa techniczna w serwisie Warszawa 19115. Zapisane terminy są nadal dostępne.",
    val errorWarsawTechBreakOngoing: String = "Serwis Warszawa 19115 ma przerwę techniczną. Wcześniej pobrane terminy są nadal widoczne.",
    val errorWarsawAddressNotFound: String = "Nie znaleźliśmy adresu „{street}” w serwisie Warszawa 19115. Sprawdź ulicę i numer budynku.",
    val errorWarsawPropertyExcluded: String = "Ten adres nie jest objęty miejskim wywozem odpadów (np. zarządca ma własną umowę).",
    val errorWarsawPropertyVerify: String = "Serwis 19115 nie udostępnia jeszcze pełnych danych dla tego adresu. Sprawdź numer budynku lub wybierz go ponownie.",
    val errorWarsawUnsupportedDistrict: String = "Harmonogram dla tej dzielnicy jest publikowany osobno: {url}",
    val errorWarsawNoSchedule: String = "Warszawa 19115 nie opublikowała jeszcze harmonogramu dla tego adresu",
    val errorWarsawUnavailable: String = "Serwis Warszawa 19115 chwilowo nie odpowiada. Spróbuj ponownie za chwilę.",
    val errorWarsawUnexpectedResponse: String = "Nie udało się odczytać danych z serwisu Warszawa 19115. Spróbuj ponownie później.",
    val errorWarsawEmptyPickups: String = "Brak zaplanowanych wywozów dla tego adresu",
    val errorWarsawOffline: String = "Brak połączenia z internetem lub serwis 19115 nie odpowiada. Zapisane terminy są nadal dostępne offline.",
    val errorEcoInvalidId: String = "Nie udało się rozpoznać adresu w EcoHarmonogramie. Wyszukaj i wybierz go ponownie.",
    val errorEcoNoActivePeriod: String = "Gmina nie opublikowała jeszcze aktualnego harmonogramu w EcoHarmonogramie",
    val errorEcoNoSchedule: String = "Brak opublikowanego harmonogramu dla tego adresu w EcoHarmonogramie",
    val errorEcoHttp: String = "Serwis EcoHarmonogram chwilowo nie odpowiada (kod {code}). Spróbuj ponownie za chwilę.",
    val errorWroclawHttp: String = "Serwis Ekosystem Wrocław chwilowo nie odpowiada (kod {code}). Spróbuj ponownie za chwilę.",
    val errorWroclawInvalidId: String = "Nie udało się rozpoznać adresu w Ekosystemie Wrocław. Wyszukaj i wybierz go ponownie.",
    val errorWroclawFetchHttp: String = "Nie udało się pobrać harmonogramu z Ekosystemu Wrocław (kod {code}). Spróbuj ponownie za chwilę.",
    val errorWroclawEmptyPickups: String = "Brak zaplanowanych wywozów dla tego adresu w Ekosystemie Wrocław",
)

/**
 * Central JSON-backed string catalog (`app/src/main/assets/i18n/<lang>.json`).
 * Editing `assets/i18n/pl.json` or adding `assets/i18n/en.json` updates text across the entire app
 * without touching UI Composables, formatters, notifications, or PDF layout code.
 */
object AppStringsRepository {

    const val DEFAULT_LANGUAGE = "pl"
    val SUPPORTED_LANGUAGES = listOf("pl", "en", "uk", "tr")
    private const val ASSETS_DIR = "i18n"

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _stringsFlow = MutableStateFlow(loadBundledOrFallback())
    val stringsFlow: StateFlow<AppStrings> = _stringsFlow.asStateFlow()

    @Volatile
    private var initializedFromAssets = false

    val current: AppStrings
        get() = _stringsFlow.value

    /** Loads `assets/i18n/<language>.json` (falling back automatically to `assets/i18n/pl.json`). */
    fun init(context: Context, preferredLanguage: String? = null) {
        applyLanguage(context, preferredLanguage)
    }

    fun applyLanguage(context: Context, languagePreference: String?) {
        val raw = languagePreference?.lowercase(Locale.ROOT)?.trim()
        val requested = if (raw.isNullOrBlank() || raw == "system") {
            Locale.getDefault().language.lowercase(Locale.ROOT).trim()
        } else {
            raw
        }
        val normalized = when (requested) {
            "ua" -> "uk"
            else -> requested
        }
        val loaded = readAssetLanguage(context, normalized)
            ?: readAssetLanguage(context, DEFAULT_LANGUAGE)
            ?: AppStrings()
        _stringsFlow.value = loaded
        initializedFromAssets = true
    }

    fun ensureInitialized(context: Context) {
        if (!initializedFromAssets) {
            init(context)
        }
    }

    /** Lists all `<lang>.json` codes bundled inside `assets/i18n/`. */
    fun availableLanguages(context: Context): List<String> =
        runCatching {
            context.assets.list(ASSETS_DIR)
                ?.filter { it.endsWith(".json", ignoreCase = true) }
                ?.map { it.substringBeforeLast('.') }
                ?.sorted()
                .orEmpty()
        }.getOrDefault(listOf(DEFAULT_LANGUAGE))

    fun parseJson(rawJson: String): AppStrings =
        jsonParser.decodeFromString(rawJson.trimStart('\uFEFF'))

    fun encodePrettyJson(strings: AppStrings = AppStrings()): String =
        jsonParser.encodeToString(strings)

    fun setForTesting(custom: AppStrings) {
        _stringsFlow.value = custom
    }

    fun resetToDefault() {
        _stringsFlow.value = loadBundledOrFallback()
    }

    private fun readAssetLanguage(context: Context, langCode: String): AppStrings? =
        runCatching {
            context.assets.open("$ASSETS_DIR/$langCode.json").use { stream ->
                val raw = stream.bufferedReader(Charsets.UTF_8).readText()
                parseJson(raw)
            }
        }.getOrNull()

    /** Allows JVM unit tests (without Android `Context`) to read `src/main/assets/i18n/pl.json` directly. */
    private fun loadBundledOrFallback(): AppStrings {
        val candidates = listOf(
            File("src/main/assets/i18n/pl.json"),
            File("app/src/main/assets/i18n/pl.json"),
        )
        for (file in candidates) {
            if (file.isFile) {
                val parsed = runCatching { parseJson(file.readText(Charsets.UTF_8)) }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return AppStrings()
    }
}
