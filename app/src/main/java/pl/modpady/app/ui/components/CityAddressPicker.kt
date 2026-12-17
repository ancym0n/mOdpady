package pl.modpady.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.modpady.app.data.remote.GoogleAddressResolver
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CityProviderType
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.i18n.fmt
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.rememberAppHaptics

/**
 * Clean Apple iOS-style two-step picker:
 * Step 1: Select a supported city or municipality (with unsupported-city gate & offline retry),
 * Step 2: Search street & building number inside the chosen city.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CityAddressPicker(
    selectedCity: SupportedCity?,
    onSelectCity: (SupportedCity?) -> Unit,
    onSearchCities: suspend (String) -> CitySearchResult,
    onRetryLoadCities: suspend () -> Boolean,
    onPrepareCity: suspend (SupportedCity) -> Unit,
    onSearchAddressesInCity: suspend (SupportedCity, String) -> List<AddressSuggestion>,
    resolving: Boolean,
    onSuggestionSelected: (AddressSuggestion) -> Unit,
    onStreetQueryChanged: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val le = strings.locationEditor
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()

    var cityQuery by remember { mutableStateOf("") }
    var cityResult by remember {
        mutableStateOf(
            CitySearchResult(
                matches = GoogleAddressResolver.FEATURED_CITIES,
                catalogLoaded = true,
            )
        )
    }
    var searchingCity by remember { mutableStateOf(false) }
    var citySearchCompleted by remember { mutableStateOf(false) }
    var retryingCatalog by remember { mutableStateOf(false) }
    var retryCounter by remember { mutableIntStateOf(0) }

    var streetQuery by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<AddressSuggestion>>(emptyList()) }
    var searchingStreet by remember { mutableStateOf(false) }
    var streetSearchCompleted by remember { mutableStateOf(false) }
    var hasAutoVillageList by remember { mutableStateOf(false) }

    val expandSpec = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeIn(AppMotion.gentleFade(reduceMotion))
    val shrinkSpec = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeOut(AppMotion.gentleFade(reduceMotion))

    LaunchedEffect(cityQuery, selectedCity, retryCounter) {
        if (selectedCity != null) return@LaunchedEffect
        val q = cityQuery.trim()
        if (q.length < 2) {
            cityResult = CitySearchResult(
                matches = GoogleAddressResolver.FEATURED_CITIES,
                catalogLoaded = true,
            )
            searchingCity = false
            citySearchCompleted = false
            return@LaunchedEffect
        }
        searchingCity = true
        citySearchCompleted = false
        delay(160)
        cityResult = onSearchCities(q)
        searchingCity = false
        citySearchCompleted = true
    }

    LaunchedEffect(selectedCity) {
        streetQuery = ""
        onStreetQueryChanged("")
        suggestions = emptyList()
        streetSearchCompleted = false
        hasAutoVillageList = false
        val city = selectedCity ?: return@LaunchedEffect
        searchingStreet = true
        onPrepareCity(city)
        val initial = onSearchAddressesInCity(city, "")
        if (streetQuery.isBlank() && initial.isNotEmpty()) {
            suggestions = initial
            hasAutoVillageList = true
        }
        searchingStreet = false
    }

    LaunchedEffect(selectedCity, streetQuery) {
        val city = selectedCity ?: return@LaunchedEffect
        onStreetQueryChanged(streetQuery)
        val q = streetQuery.trim()
        if (q.isEmpty()) {
            streetSearchCompleted = false
            searchingStreet = false
            val initial = onSearchAddressesInCity(city, "")
            suggestions = initial
            hasAutoVillageList = initial.isNotEmpty()
            return@LaunchedEffect
        }
        hasAutoVillageList = false
        val minLen = when (city.provider) {
            CityProviderType.WARSAW_19115 -> 3
            CityProviderType.WROCLAW_EKOSYSTEM -> 2
            CityProviderType.ECO_HARMONOGRAM -> 1
            CityProviderType.MUNICIPAL_PORTAL -> 1
        }
        if (q.length < minLen) {
            suggestions = emptyList()
            searchingStreet = false
            streetSearchCompleted = false
            return@LaunchedEffect
        }
        searchingStreet = true
        streetSearchCompleted = false
        delay(220)
        suggestions = onSearchAddressesInCity(city, q)
        searchingStreet = false
        streetSearchCompleted = true
    }

    AnimatedContent(
        targetState = selectedCity,
        transitionSpec = {
            fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                fadeOut(AppMotion.gentleFade(reduceMotion, 120))
        },
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(AppMotion.smoothIntSize(reduceMotion)),
        label = "cityAddressStage",
    ) { city ->
        if (city == null) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = cityQuery,
                    onValueChange = { cityQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(le.citySearchLabel) },
                    placeholder = { Text(le.citySearchPlaceholder) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = AppColors.InkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        when {
                            searchingCity || retryingCatalog -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.BrandRed,
                            )
                            cityQuery.isNotEmpty() -> IconButton(
                                onClick = { cityQuery = "" },
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = strings.common.clear,
                                    tint = AppColors.InkTertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.BrandRed,
                        unfocusedBorderColor = AppColors.BorderStrong,
                    ),
                )

                if (cityQuery.trim().length < 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = le.popularCitiesTitle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.InkSecondary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GoogleAddressResolver.FEATURED_CITIES.forEach { featured ->
                                Text(
                                    text = featured.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppColors.InkPrimary,
                                    modifier = Modifier
                                        .bouncyClickable(hapticTick = true) {
                                            onSelectCity(featured)
                                        }
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(AppColors.SurfaceSoft)
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                        Text(
                            text = le.supportedCitiesFootnote,
                            fontSize = 12.sp,
                            color = AppColors.InkTertiary,
                            lineHeight = 16.sp,
                        )
                    }
                } else {
                    AnimatedVisibility(
                        visible = cityResult.matches.isNotEmpty(),
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AppColors.SurfaceSubtle)
                                    .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(14.dp)),
                            ) {
                                cityResult.matches.forEachIndexed { idx, candidate ->
                                    if (idx > 0) {
                                        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                haptics.tick()
                                                onSelectCity(candidate)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.LocationCity,
                                            contentDescription = null,
                                            tint = AppColors.BrandRed,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = candidate.name,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                                color = AppColors.InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (candidate.subtitle.isNotBlank()) {
                                                Text(
                                                    text = candidate.subtitle,
                                                    fontSize = 12.sp,
                                                    color = AppColors.InkSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = AppColors.InkTertiary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            cityResult.unsupportedMajorCityName?.let { majorName ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AppColors.WarningAmberBg)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = AppColors.WarningAmber,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = le.homonymCityNotice.fmt("city" to majorName),
                                        fontSize = 12.sp,
                                        color = AppColors.WarningAmber,
                                        lineHeight = 16.sp,
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = citySearchCompleted && !searchingCity && cityResult.matches.isEmpty() && !cityResult.catalogLoaded,
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(AppColors.SurfaceSubtle)
                                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = le.cityCatalogErrorTitle,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = AppColors.InkPrimary,
                            )
                            Text(
                                text = le.cityCatalogErrorBody,
                                fontSize = 12.sp,
                                color = AppColors.InkSecondary,
                                lineHeight = 17.sp,
                            )
                            OutlinedButton(
                                onClick = {
                                    if (!retryingCatalog) {
                                        haptics.tick()
                                        retryingCatalog = true
                                        scope.launch {
                                            onRetryLoadCities()
                                            retryingCatalog = false
                                            retryCounter++
                                        }
                                    }
                                },
                                modifier = Modifier.heightIn(min = 40.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = AppColors.BrandRed,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = le.cityCatalogRetryButton,
                                    color = AppColors.BrandRed,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = citySearchCompleted && !searchingCity && cityResult.matches.isEmpty() && cityResult.catalogLoaded,
                        enter = expandSpec,
                        exit = shrinkSpec,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(AppColors.WarningAmberBg)
                                .padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.LocationOff,
                                contentDescription = null,
                                tint = AppColors.WarningAmber,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val title = cityResult.unsupportedMajorCityName?.let {
                                    le.unsupportedNamedCityTitle.fmt("city" to it)
                                } ?: le.unsupportedCityTitle
                                Text(
                                    text = title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = AppColors.InkPrimary,
                                )
                                Text(
                                    text = le.unsupportedCityBody,
                                    fontSize = 12.sp,
                                    color = AppColors.InkSecondary,
                                    lineHeight = 17.sp,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppColors.SurfaceSubtle)
                        .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = AppColors.BrandRed,
                        modifier = Modifier.size(19.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = city.name,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = AppColors.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (city.subtitle.isNotBlank()) {
                            Text(
                                text = city.subtitle,
                                fontSize = 12.sp,
                                color = AppColors.InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = le.changeCityButton,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.BrandRed,
                        modifier = Modifier
                            .bouncyClickable(hapticTick = true) { onSelectCity(null) }
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppColors.BrandRedSoft)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                val streetPlaceholder = when (city.provider) {
                    CityProviderType.WARSAW_19115 -> le.streetSearchPlaceholderWarsaw
                    CityProviderType.WROCLAW_EKOSYSTEM -> le.streetSearchPlaceholderWroclaw
                    CityProviderType.ECO_HARMONOGRAM,
                    CityProviderType.MUNICIPAL_PORTAL -> le.streetSearchPlaceholderGeneric
                }

                OutlinedTextField(
                    value = streetQuery,
                    onValueChange = { streetQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(le.streetSearchLabel) },
                    placeholder = { Text(streetPlaceholder) },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = AppColors.InkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        when {
                            searchingStreet || resolving -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = AppColors.BrandRed,
                            )
                            streetQuery.isNotEmpty() -> IconButton(
                                onClick = {
                                    streetQuery = ""
                                    onStreetQueryChanged("")
                                },
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = strings.common.clear,
                                    tint = AppColors.InkTertiary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.BrandRed,
                        unfocusedBorderColor = AppColors.BorderStrong,
                    ),
                )

                AnimatedVisibility(
                    visible = suggestions.isNotEmpty(),
                    enter = expandSpec,
                    exit = shrinkSpec,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hasAutoVillageList && streetQuery.isBlank()) {
                            Text(
                                text = le.villageAutoListHint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColors.InkSecondary,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AppColors.SurfaceSubtle)
                                .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(14.dp)),
                        ) {
                            suggestions.take(8).forEachIndexed { idx, s ->
                                if (idx > 0) {
                                    HorizontalDivider(thickness = 0.5.dp, color = AppColors.Hairline)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !resolving) {
                                            haptics.tick()
                                            streetQuery = ""
                                            onStreetQueryChanged("")
                                            suggestions = emptyList()
                                            onSuggestionSelected(s)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.LocationOn,
                                        contentDescription = null,
                                        tint = AppColors.BrandRed,
                                        modifier = Modifier.size(19.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.streetAddress,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = AppColors.InkPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val sub = listOf(s.postalCode, s.district)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" ")
                                            .ifBlank { s.fullName }
                                        Text(
                                            text = sub,
                                            fontSize = 12.sp,
                                            color = AppColors.InkSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val badgeText = when (s.source) {
                                        AddressSource.GOOGLE_PLACES, AddressSource.GOOGLE_GEOCODE -> le.badgeGoogle
                                        AddressSource.WARSAW_19115 -> le.badgeWarsaw
                                        AddressSource.WROCLAW_EKOSYSTEM -> le.badgeWroclaw
                                        AddressSource.ECO_HARMONOGRAM -> le.badgeEco
                                        AddressSource.MUNICIPAL_PORTAL -> le.badgeMunicipal
                                        AddressSource.FALLBACK_GEOCODE -> le.badgeMap
                                    }
                                    Text(
                                        text = badgeText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AppColors.InkTertiary,
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = streetSearchCompleted && !searchingStreet && suggestions.isEmpty() && streetQuery.trim().length >= 2,
                    enter = expandSpec,
                    exit = shrinkSpec,
                ) {
                    Text(
                        text = le.streetEmptyHint,
                        fontSize = 12.sp,
                        color = AppColors.InkSecondary,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}
