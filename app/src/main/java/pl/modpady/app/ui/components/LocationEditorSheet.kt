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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.modpady.app.data.remote.GoogleAddressResolver
import pl.modpady.app.domain.model.AddressSource
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import pl.modpady.app.ui.theme.bouncyPress
import pl.modpady.app.ui.theme.rememberAppHaptics

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LocationEditorSheet(
    editingLocation: LocationModel?,
    onSearchCities: suspend (String) -> CitySearchResult,
    onRetryLoadCities: suspend () -> Boolean,
    onPrepareCity: suspend (SupportedCity) -> Unit,
    onSearchAddressesInCity: suspend (SupportedCity, String) -> List<AddressSuggestion>,
    onInferCityForLocation: suspend (LocationModel) -> SupportedCity?,
    onResolveSuggestion: suspend (AddressSuggestion) -> ResolvedLocationDraft,
    onResolveTypedAddressInCity: suspend (SupportedCity, String, String) -> ResolvedLocationDraft,
    onResolveTypedAddress: suspend (String, String, String) -> ResolvedLocationDraft,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        streetAddress: String,
        postalCode: String,
        district: String,
        officialFullName: String?,
        addressPointId: String?,
        latitude: Double?,
        longitude: Double?,
    ) -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val le = strings.locationEditor
    val haptics = rememberAppHaptics()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var name by remember(editingLocation) { mutableStateOf(editingLocation?.name.orEmpty()) }
    var nameEditedManually by remember(editingLocation) { mutableStateOf(editingLocation != null) }
    var suggestedName by remember(editingLocation) { mutableStateOf<String?>(null) }

    var street by remember(editingLocation) { mutableStateOf(editingLocation?.streetAddress.orEmpty()) }
    var postalCode by remember(editingLocation) { mutableStateOf(editingLocation?.postalCode.orEmpty()) }
    var district by remember(editingLocation) { mutableStateOf(editingLocation?.district.orEmpty()) }
    var officialFullName by remember(editingLocation) { mutableStateOf(editingLocation?.officialFullName) }
    var addressPointId by remember(editingLocation) { mutableStateOf(editingLocation?.addressPointId) }
    var latitude by remember(editingLocation) { mutableStateOf(editingLocation?.latitude ?: 52.2297) }
    var longitude by remember(editingLocation) { mutableStateOf(editingLocation?.longitude ?: 21.0122) }
    var hasResolvedPreview by remember(editingLocation) { mutableStateOf(editingLocation != null) }
    var resolvedSource by remember(editingLocation) { mutableStateOf<AddressSource?>(null) }

    var selectedCity by remember(editingLocation) { mutableStateOf<SupportedCity?>(null) }
    var typedStreetQuery by remember(editingLocation) { mutableStateOf("") }
    var resolving by remember { mutableStateOf(false) }

    val cancelInteraction = remember { MutableInteractionSource() }
    val saveInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(editingLocation) {
        if (editingLocation != null) {
            selectedCity = onInferCityForLocation(editingLocation)
        }
    }

    val effectiveStreet = street.trim().ifBlank { typedStreetQuery.trim() }
    val canSave = (selectedCity != null || editingLocation != null) &&
        effectiveStreet.isNotBlank() &&
        !resolving

    val expandSpec = expandVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeIn(AppMotion.gentleFade(reduceMotion))
    val shrinkSpec = shrinkVertically(AppMotion.smoothIntSize(reduceMotion)) +
        fadeOut(AppMotion.gentleFade(reduceMotion))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.Surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .animateContentSize(AppMotion.smoothIntSize(reduceMotion))
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (editingLocation == null) le.addTitle else le.editTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = AppColors.InkPrimary,
            )

            CityAddressPicker(
                selectedCity = selectedCity,
                onSelectCity = { nextCity ->
                    selectedCity = nextCity
                    if (nextCity != null) {
                        district = nextCity.name
                    }
                    if (editingLocation == null) {
                        street = ""
                        postalCode = ""
                        officialFullName = null
                        addressPointId = null
                        hasResolvedPreview = false
                    } else if (nextCity == null) {
                        addressPointId = null
                    }
                },
                onSearchCities = onSearchCities,
                onRetryLoadCities = onRetryLoadCities,
                onPrepareCity = onPrepareCity,
                onSearchAddressesInCity = onSearchAddressesInCity,
                resolving = resolving,
                onStreetQueryChanged = { typedStreetQuery = it },
                onSuggestionSelected = { s ->
                    resolving = true
                    scope.launch {
                        val draft = onResolveSuggestion(s)
                        street = draft.streetAddress
                        postalCode = draft.postalCode
                        district = draft.district
                        officialFullName = draft.officialFullName
                        addressPointId = draft.addressPointId
                        latitude = draft.latitude
                        longitude = draft.longitude
                        resolvedSource = draft.source
                        suggestedName = draft.suggestedName
                        if (!nameEditedManually || name.isBlank()) {
                            name = draft.suggestedName
                        }
                        hasResolvedPreview = true
                        resolving = false
                    }
                },
            )

            // Clean recognized address + mini-map preview card
            AnimatedVisibility(
                visible = hasResolvedPreview || resolving,
                enter = expandSpec,
                exit = shrinkSpec,
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(0.5.dp, AppColors.Hairline, RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = AppColors.SurfaceSubtle,
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
                        ) {
                            CachedOsmTileMapPreview(lat = latitude, lon = longitude)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (resolving) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = AppColors.BrandRed,
                                    )
                                    Text(
                                        text = le.resolvingPointStatus,
                                        fontSize = 13.sp,
                                        color = AppColors.InkSecondary,
                                    )
                                }
                            } else {
                                if (street.isNotBlank()) {
                                    Text(
                                        text = street,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = AppColors.InkPrimary,
                                    )
                                    val cityLabel = district.takeIf { it.isNotBlank() }
                                        ?: if (resolvedSource == AddressSource.WARSAW_19115) strings.app.warsawCity else ""
                                    val subLine = listOf(postalCode, cityLabel)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" ")
                                    Text(
                                        text = subLine,
                                        fontSize = 13.sp,
                                        color = AppColors.InkSecondary,
                                    )
                                }

                                AnimatedVisibility(
                                    visible = !addressPointId.isNullOrBlank(),
                                    enter = expandSpec,
                                    exit = shrinkSpec,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppColors.SuccessGreenSoft)
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = AppColors.SuccessGreen,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        val sourceNote = if (resolvedSource == AddressSource.GOOGLE_PLACES ||
                                            resolvedSource == AddressSource.GOOGLE_GEOCODE
                                        ) {
                                            le.matchedViaGoogle
                                        } else {
                                            le.matchedDirect
                                        }
                                        Text(
                                            text = sourceNote,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = AppColors.SuccessGreen,
                                        )
                                    }
                                }
                                AnimatedVisibility(
                                    visible = hasResolvedPreview && addressPointId.isNullOrBlank() && street.isNotBlank(),
                                    enter = expandSpec,
                                    exit = shrinkSpec,
                                ) {
                                    Text(
                                        text = le.unmatchedPointWarning,
                                        fontSize = 12.sp,
                                        color = AppColors.WarningAmber,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(AppColors.WarningAmberBg)
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedCity != null || editingLocation != null,
                enter = expandSpec,
                exit = shrinkSpec,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Editable short label + one-tap suggested short name pill
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                nameEditedManually = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(le.labelFieldTitle) },
                            placeholder = { Text(le.labelFieldPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppColors.BrandRed,
                                unfocusedBorderColor = AppColors.BorderStrong,
                            ),
                        )

                        val quickLabels = remember(suggestedName, le.presetLabels) {
                            buildList {
                                suggestedName?.takeIf { it.isNotBlank() }?.let { add(it) }
                                le.presetLabels.forEach { preset ->
                                    if (none { it.equals(preset, ignoreCase = true) }) add(preset)
                                }
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            quickLabels.forEach { preset ->
                                val isChosen = name.trim().equals(preset, ignoreCase = true)
                                Text(
                                    text = preset,
                                    fontSize = 12.sp,
                                    fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isChosen) Color.White else AppColors.InkSecondary,
                                    modifier = Modifier
                                        .bouncyClickable(hapticTick = true) {
                                            name = preset
                                            nameEditedManually = true
                                        }
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isChosen) AppColors.BrandRed else AppColors.SurfaceSoft)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    // Street and postal code fields (auto-filled from city/address match, editable if needed)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = street,
                            onValueChange = {
                                street = it
                                addressPointId = null
                            },
                            modifier = Modifier.weight(1.5f),
                            label = { Text(le.streetFieldTitle) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppColors.BrandRed,
                                unfocusedBorderColor = AppColors.BorderStrong,
                            ),
                        )
                        OutlinedTextField(
                            value = postalCode,
                            onValueChange = {
                                postalCode = it
                                addressPointId = null
                            },
                            modifier = Modifier.weight(1f),
                            label = { Text(le.postalCodeFieldTitle) },
                            placeholder = { Text(le.postalCodePlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AppColors.BrandRed,
                                unfocusedBorderColor = AppColors.BorderStrong,
                            ),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !resolving,
                    interactionSource = cancelInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .bouncyPress(cancelInteraction, enabled = !resolving),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.5.dp, AppColors.BorderStrong),
                ) {
                    Text(strings.common.cancel, color = AppColors.InkPrimary, maxLines = 1)
                }
                Button(
                    onClick = {
                        scope.launch {
                            resolving = true
                            val city = selectedCity
                            val needsAutoResolve = addressPointId.isNullOrBlank() ||
                                street.isBlank() ||
                                !hasResolvedPreview
                            val draft = if (needsAutoResolve) {
                                runCatching {
                                    if (city != null) {
                                        onResolveTypedAddressInCity(city, effectiveStreet, postalCode.trim())
                                    } else {
                                        onResolveTypedAddress(effectiveStreet, postalCode.trim(), district)
                                    }
                                }.getOrNull()
                            } else null

                            val finalStreet = draft?.streetAddress?.ifBlank { effectiveStreet } ?: effectiveStreet
                            val finalPostal = postalCode.trim().ifBlank { draft?.postalCode.orEmpty() }
                            val finalDistrict = city?.name
                                ?: draft?.district?.takeIf { it.isNotBlank() }
                                ?: district.trim().ifBlank { "Polska" }
                            val finalOfficial = officialFullName ?: draft?.officialFullName
                            val finalPointId = addressPointId ?: draft?.addressPointId
                            val finalLat = draft?.latitude ?: latitude
                            val finalLon = draft?.longitude ?: longitude
                            val finalName = name.trim().ifEmpty {
                                draft?.suggestedName ?: GoogleAddressResolver.suggestShortLocationName(finalStreet)
                            }

                            resolving = false
                            haptics.confirm()
                            onSave(
                                finalName,
                                finalStreet,
                                finalPostal,
                                finalDistrict,
                                finalOfficial,
                                finalPointId,
                                finalLat,
                                finalLon,
                            )
                        }
                    },
                    enabled = canSave,
                    interactionSource = saveInteraction,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(52.dp)
                        .bouncyPress(saveInteraction, enabled = canSave),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.BrandRed,
                        contentColor = Color.White,
                        disabledContainerColor = AppColors.BrandRed.copy(alpha = 0.45f),
                        disabledContentColor = Color.White,
                    ),
                ) {
                    AnimatedContent(
                        targetState = resolving,
                        transitionSpec = {
                            fadeIn(AppMotion.gentleFade(reduceMotion)) togetherWith
                                fadeOut(AppMotion.gentleFade(reduceMotion, 120))
                        },
                        label = "saveAddrState",
                    ) { busy ->
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text(strings.common.save, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
