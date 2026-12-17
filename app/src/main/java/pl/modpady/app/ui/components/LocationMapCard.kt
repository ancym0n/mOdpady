package pl.modpady.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.BuildConfig
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.ui.theme.LocalAppStrings
import pl.modpady.app.ui.theme.LocalReduceMotion
import pl.modpady.app.ui.theme.AppColors
import pl.modpady.app.ui.theme.AppMotion
import pl.modpady.app.ui.theme.bouncyClickable
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.tan

private val tileHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
}

// Process-wide in-memory cache holding pre-converted ImageBitmaps (4 complete 3x3 grids) for 0-allocation draw frames
private val tileMemoryCache = LruCache<String, ImageBitmap>(36)

private val MapCardShape = RoundedCornerShape(20.dp)
private val MapPreviewTopShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/** Apple-clean single-address map card with smooth crossfade on address change and subtle pin drop. */
@Composable
fun LocationMapCard(
    location: LocationModel,
    modifier: Modifier = Modifier,
    mapHeight: Dp = 164.dp,
    showOpenButton: Boolean = true,
    onEdit: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(0.5.dp, AppColors.Hairline, MapCardShape),
        shape = MapCardShape,
        color = AppColors.Surface,
    ) {
        Column {
            AnimatedContent(
                targetState = location,
                transitionSpec = {
                    fadeIn(AppMotion.gentleFade(reduceMotion, 220)) togetherWith
                        fadeOut(AppMotion.gentleFade(reduceMotion, 150))
                },
                label = "locationMapCrossfade",
            ) { loc ->
                val lat = loc.latitude ?: 52.2297
                val lon = loc.longitude ?: 21.0122
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(mapHeight)
                            .clip(MapPreviewTopShape)
                            .background(Color(0xFFEEF1F5)),
                    ) {
                        if (BuildConfig.HAS_GOOGLE_MAPS_KEY) {
                            GoogleMapPreview(lat = lat, lon = lon, title = loc.name, snippet = loc.calendarLocationLine)
                        } else {
                            CachedOsmTileMapPreview(lat = lat, lon = lon)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = loc.streetAddress,
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 16.sp,
                                color = AppColors.InkPrimary,
                            )
                            val cityPart = listOf(loc.postalCode.trim(), loc.cityDisplayName)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                            val distPart = loc.district.trim()
                                .takeUnless { it.isBlank() || it.equals(loc.cityDisplayName, ignoreCase = true) }
                            val metaLine = listOfNotNull(cityPart, distPart).joinToString(", ")
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppColors.InkSecondary,
                            )
                        }
                        if (onEdit != null) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.Background)
                                    .border(0.5.dp, AppColors.Hairline, CircleShape)
                                    .bouncyClickable(hapticTick = true, onClick = onEdit),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = strings.common.editAddress,
                                    tint = AppColors.InkPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (showOpenButton) {
                val lat = location.latitude ?: 52.2297
                val lon = location.longitude ?: 21.0122
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = AppColors.Hairline,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .bouncyClickable(hapticTick = true) {
                            openInGoogleMaps(context, lat, lon, location.mapsSearchQuery)
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = null,
                        tint = AppColors.BrandRed,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.mapCard.openInGoogleMaps,
                        color = AppColors.BrandRed,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun GoogleMapPreview(lat: Double, lon: Double, title: String, snippet: String) {
    val pos = LatLng(lat, lon)
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(pos, 15.8f)
    }
    LaunchedEffect(lat, lon) {
        cameraState.position = CameraPosition.fromLatLngZoom(LatLng(lat, lon), 15.8f)
    }
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraState,
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            compassEnabled = false,
            mapToolbarEnabled = false,
            scrollGesturesEnabled = false,
            zoomGesturesEnabled = false,
            tiltGesturesEnabled = false,
            rotationGesturesEnabled = false,
        ),
    ) {
        Marker(
            state = MarkerState(position = pos),
            title = title,
            snippet = snippet,
        )
    }
}

@Composable
fun CachedOsmTileMapPreview(
    lat: Double,
    lon: Double,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val strings = LocalAppStrings.current
    val density = LocalDensity.current
    val pinDropPx = with(density) { (-10).dp.toPx() }

    val zoom = 16
    val (exactX, exactY) = remember(lat, lon) { latLonToTileDouble(lat, lon, zoom) }
    val centerTx = floor(exactX).toInt()
    val centerTy = floor(exactY).toInt()
    val fracX = (exactX - centerTx).toFloat()
    val fracY = (exactY - centerTy).toFloat()

    val cachedInitial = remember(centerTx, centerTy) {
        readMemoryTileGrid(zoom, centerTx, centerTy)
    }
    var tiles by remember(centerTx, centerTy) { mutableStateOf(cachedInitial) }
    val tileAlpha = remember(centerTx, centerTy) {
        Animatable(if (cachedInitial.size == 9) 1f else 0f)
    }

    LaunchedEffect(centerTx, centerTy) {
        if (tiles.size < 9) {
            tiles = loadTileGrid(context, zoom, centerTx, centerTy)
        }
        if (tiles.isNotEmpty() && tileAlpha.value < 1f) {
            tileAlpha.animateTo(1f, AppMotion.gentleFade(reduceMotion, 220))
        }
    }

    // Gentle spring settlement of location pin on mount / address change
    val pinOffsetY = remember(lat, lon) { Animatable(if (reduceMotion) 0f else pinDropPx) }
    val pinScale = remember(lat, lon) { Animatable(if (reduceMotion) 1f else 0.85f) }
    LaunchedEffect(lat, lon, reduceMotion) {
        if (reduceMotion) {
            pinOffsetY.snapTo(0f)
            pinScale.snapTo(1f)
        } else {
            launch { pinOffsetY.animateTo(0f, AppMotion.snappySpring(false)) }
            launch { pinScale.animateTo(1f, AppMotion.snappySpring(false)) }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(Color(0xFFF1F3F6))
            val currentAlpha = tileAlpha.value
            if (currentAlpha < 1f || tiles.isEmpty()) {
                val step = 36.dp.toPx()
                var gx = 0f
                while (gx < size.width) {
                    drawLine(Color(0xFFE4E7EC), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    gx += step
                }
                var gy = 0f
                while (gy < size.height) {
                    drawLine(Color(0xFFE4E7EC), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                    gy += step
                }
            }

            if (currentAlpha > 0f && tiles.isNotEmpty()) {
                val tileDrawPx = 256.dp.toPx().coerceAtMost(size.width * 0.72f).coerceAtLeast(180f)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val originX = cx - fracX * tileDrawPx
                val originY = cy - fracY * tileDrawPx
                val dim = tileDrawPx.roundToInt() + 1

                for (dx in -1..1) {
                    for (dy in -1..1) {
                        val img = tiles[centerTx + dx to centerTy + dy] ?: continue
                        val left = (originX + dx * tileDrawPx).roundToInt()
                        val top = (originY + dy * tileDrawPx).roundToInt()
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(left, top),
                            dstSize = IntSize(dim, dim),
                            alpha = currentAlpha,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    translationY = pinOffsetY.value
                    scaleX = pinScale.value
                    scaleY = pinScale.value
                }
                .size(34.dp)
                .clip(CircleShape)
                .background(AppColors.BrandRed)
                .border(2.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = LocalAppStrings.current.mapCard.locationPinContentDesc,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }

        Text(
            text = LocalAppStrings.current.mapCard.osmAttribution,
            fontSize = 9.sp,
            color = AppColors.InkSecondary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.85f))
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

private fun latLonToTileDouble(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val n = (1 shl zoom).toDouble()
    val x = (lon + 180.0) / 360.0 * n
    val latRad = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    val y = (1.0 - asinh(tan(latRad)) / PI) / 2.0 * n
    return x to y
}

private fun tileCacheKey(zoom: Int, tx: Int, ty: Int): String = "z${zoom}_${tx}_${ty}"

private fun readMemoryTileGrid(
    zoom: Int,
    centerTx: Int,
    centerTy: Int,
): Map<Pair<Int, Int>, ImageBitmap> {
    val maxTile = (1 shl zoom) - 1
    val out = HashMap<Pair<Int, Int>, ImageBitmap>(9)
    for (dx in -1..1) {
        for (dy in -1..1) {
            val tx = (centerTx + dx).coerceIn(0, maxTile)
            val ty = (centerTy + dy).coerceIn(0, maxTile)
            val cached = tileMemoryCache.get(tileCacheKey(zoom, tx, ty))
            if (cached != null) {
                out[tx to ty] = cached
            }
        }
    }
    return out
}

private suspend fun loadTileGrid(
    context: Context,
    zoom: Int,
    centerTx: Int,
    centerTy: Int,
): Map<Pair<Int, Int>, ImageBitmap> = withContext(Dispatchers.IO) {
    val cacheDir = File(context.cacheDir, "map_tiles").apply { mkdirs() }
    val out = HashMap<Pair<Int, Int>, ImageBitmap>(9)
    val maxTile = (1 shl zoom) - 1

    for (dx in -1..1) {
        for (dy in -1..1) {
            val tx = (centerTx + dx).coerceIn(0, maxTile)
            val ty = (centerTy + dy).coerceIn(0, maxTile)
            val key = tileCacheKey(zoom, tx, ty)
            val fromMem = tileMemoryCache.get(key)
            if (fromMem != null) {
                out[tx to ty] = fromMem
                continue
            }

            val file = File(cacheDir, "$key.png")
            var bmp = if (file.exists() && file.length() > 100) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            } else null

            if (bmp == null) {
                val tileUrls = listOf(
                    "https://tile.openstreetmap.org/$zoom/$tx/$ty.png",
                    "https://a.basemaps.cartocdn.com/rastertiles/voyager/$zoom/$tx/$ty.png",
                )
                for (tileUrl in tileUrls) {
                    bmp = runCatching {
                        val req = Request.Builder()
                            .url(tileUrl)
                            .header("User-Agent", "mOdpady/1.0 (Android; Municipal waste schedule client)")
                            .get()
                            .build()
                        tileHttpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use null
                            val bytes = resp.body?.bytes() ?: return@use null
                            runCatching { file.writeBytes(bytes) }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    }.getOrNull()
                    if (bmp != null) break
                }
            }

            if (bmp != null) {
                val img = bmp.asImageBitmap()
                tileMemoryCache.put(key, img)
                out[tx to ty] = img
            }
        }
    }
    out
}

fun openInGoogleMaps(context: Context, lat: Double, lon: Double, query: String) {
    val encodedQuery = Uri.encode(query)
    val geoUri = Uri.parse("geo:$lat,$lon?q=$lat,$lon($encodedQuery)")
    val mapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        setPackage("com.google.android.apps.maps")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(mapsIntent)
    } catch (_: Exception) {
        val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$encodedQuery")
        val fallback = Intent(Intent.ACTION_VIEW, webUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(fallback) }
    }
}
