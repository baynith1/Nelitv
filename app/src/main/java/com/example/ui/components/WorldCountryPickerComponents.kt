package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.ChannelRepository
import com.example.data.GlobalCountryChannelCatalog
import com.example.data.WorldIptvCountryDirectoryClient
import com.example.model.LiveChannel
import com.example.model.WorldCountriesDirectory
import com.example.model.WorldCountryEntry
import com.example.ui.theme.NeliGenreCyan
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliMagenta
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.launch

/**
 * Custom drawn circular World Map Globe icon (ocean blue sphere + continents + meridians/parallels).
 */
@Composable
fun DrawnWorldMapGlobeIcon(
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        // Ocean gradient fill
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF0C4A6E)),
                center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
                radius = radius * 1.35f
            ),
            radius = radius,
            center = center
        )

        // Stylized world continents (Americas, Europe/Africa, Asia)
        val landColor = Color(0xFF34D399)
        drawOval(
            color = landColor,
            topLeft = Offset(center.x - radius * 0.65f, center.y - radius * 0.45f),
            size = Size(radius * 0.48f, radius * 0.72f)
        )
        drawOval(
            color = landColor,
            topLeft = Offset(center.x - radius * 0.05f, center.y - radius * 0.55f),
            size = Size(radius * 0.52f, radius * 0.92f)
        )
        drawOval(
            color = landColor,
            topLeft = Offset(center.x + radius * 0.30f, center.y - radius * 0.42f),
            size = Size(radius * 0.44f, radius * 0.48f)
        )

        // Subtle meridian & equator lines
        val gridColor = Color.White.copy(alpha = 0.48f)
        drawLine(
            color = gridColor,
            start = Offset(center.x - radius * 0.92f, center.y),
            end = Offset(center.x + radius * 0.92f, center.y),
            strokeWidth = 1.1f
        )
        drawOval(
            color = gridColor,
            topLeft = Offset(center.x - radius * 0.42f, center.y - radius * 0.94f),
            size = Size(radius * 0.84f, radius * 1.88f),
            style = Stroke(width = 1.1f)
        )
        // Outer luminous ring
        drawCircle(
            color = Color.White.copy(alpha = 0.8f),
            radius = radius - 0.8f,
            center = center,
            style = Stroke(width = 1.4f)
        )
    }
}

/**
 * Top-right Live TV header controls placed right beside the Neliplay logo:
 * 1. Dedicated Live TV Search Button (searches Live TV channels only).
 * 2. Circular World Map Globe Country Pill:
 *    - Displays drawn World Map Globe + "All" when browsing All Nations.
 *    - Dynamically changes to Flag + Country Code (e.g. "🇺🇸 USA", "🇹🇿 TZ") when a country is selected.
 */
@Composable
fun LiveTvHeaderControls(
    selectedCountry: WorldCountryEntry,
    isLoadingCountry: Boolean,
    onOpenLiveTvSearch: () -> Unit,
    onOpenCountryDirectory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAll = selectedCountry.code.equals("ALL", ignoreCase = true)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Special Live TV Search Button
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .background(Color(0xC40A1022))
                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                .clickable(onClick = onOpenLiveTvSearch)
                .padding(10.dp)
                .testTag("live_tv_header_search_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search Live TV Channels",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        // 2. World Map Globe / Flag Country Selector Pill
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    if (isAll) {
                        Brush.horizontalGradient(listOf(Color(0xD90A1328), Color(0xD9162242)))
                    } else {
                        NeliLogoButtonBrush
                    }
                )
                .border(
                    width = 1.2.dp,
                    color = if (isAll) NeliGenreCyan.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(24.dp)
                )
                .clickable(onClick = onOpenCountryDirectory)
                .padding(horizontal = 11.dp, vertical = 8.dp)
                .testTag("live_tv_header_globe_btn"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isAll) {
                DrawnWorldMapGlobeIcon(size = 21.dp)
                Text(
                    text = "All",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            } else {
                Text(
                    text = selectedCountry.flag,
                    fontSize = 16.sp
                )
                Text(
                    text = selectedCountry.shortDisplayCode,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (isLoadingCountry) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 1.8.dp,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/**
 * Horizontal World Country Quick Picker Bar for the Live TV tab.
 * ALWAYS shows "All Nations" and "🇹🇿 Tanzania" right at the front, followed by featured world countries
 * and an "All 195+ Countries (A–Z)" trigger.
 */
@Composable
fun WorldCountryQuickBar(
    selectedCountryCode: String,
    isLoadingCountry: Boolean,
    isTanzaniaUser: Boolean,
    isTvDevice: Boolean,
    onSelectCountry: (WorldCountryEntry) -> Unit,
    onOpenAllCountriesPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val quickCountries = remember(selectedCountryCode, isTanzaniaUser) {
        buildList {
            add(WorldCountriesDirectory.ALL_NATIONS)
            // Always place Tanzania prominently right beside All Nations so TZ is visible in the country tab everywhere
            val tz = WorldCountriesDirectory.byCode["TZ"]
            if (tz != null) add(tz)
            WorldCountriesDirectory.featuredQuickPickCountries
                .filterNot { it.code == "TZ" }
                .forEach { add(it) }
            val active = WorldCountriesDirectory.findByCodeOrName(selectedCountryCode)
            if (active != null && active.code != "ALL" && none { it.code == active.code }) {
                add(2.coerceAtMost(size), active)
            }
        }
    }

    LazyRow(
        contentPadding = PaddingValues(
            horizontal = if (isTvDevice) 24.dp else 18.dp,
            vertical = 6.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_tv_world_country_bar")
    ) {
        items(
            items = quickCountries,
            key = { "country_pill_${it.code}" },
            contentType = { "country_pill" }
        ) { country ->
            val isSelected = selectedCountryCode.equals(country.code, ignoreCase = true)
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .then(
                        if (isSelected) {
                            Modifier.background(NeliLogoButtonBrush)
                        } else {
                            Modifier.background(Color(0xFF10182C))
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) NeliGenreCyan else Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable { onSelectCountry(country) }
                    .padding(horizontal = 13.dp, vertical = 9.dp)
                    .testTag("country_pill_${country.code.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = country.flag,
                    fontSize = 14.sp
                )
                Text(
                    text = country.name,
                    color = if (isSelected) Color.White else Color(0xFFDCE4F5),
                    fontSize = if (isTvDevice) 13.sp else 12.5.sp,
                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                if (isSelected && isLoadingCountry) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }

        // "All 195+ Countries (A–Z)" Directory Button
        item(key = "country_pill_browse_all", contentType = "country_browse_all") {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF161F38))
                    .border(1.dp, NeliGenreCyan.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenAllCountriesPicker)
                    .padding(horizontal = 13.dp, vertical = 9.dp)
                    .testTag("browse_all_countries_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = "All Countries A-Z",
                    tint = NeliGenreCyan,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "A–Z Countries",
                    color = NeliGenreCyan,
                    fontSize = if (isTvDevice) 13.sp else 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Full-Screen Alphabetical (A–Z) World Countries Page with Flags in Front.
 * Triggered when tapping the top Globe ("All") button or "A–Z Countries" chip.
 */
@Composable
fun WorldCountriesPickerSheet(
    selectedCountryCode: String,
    onSelectCountry: (WorldCountryEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val alphabeticalGrouped = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        val sorted = WorldCountriesDirectory.allCountries
            .sortedBy { it.name.lowercase() }
        val filtered = if (q.isBlank()) {
            sorted
        } else {
            sorted.filter {
                it.name.lowercase().contains(q) ||
                    it.code.lowercase().contains(q) ||
                    it.shortDisplayCode.lowercase().contains(q) ||
                    it.region.lowercase().contains(q)
            }
        }
        filtered.groupBy { it.name.first().uppercaseChar() }
            .toSortedMap()
            .entries
            .map { it.key to it.value }
    }

    // Build letter -> LazyColumn index map for instant A-Z quick jump
    val letterIndexMap = remember(alphabeticalGrouped, searchQuery) {
        val map = LinkedHashMap<Char, Int>()
        var idx = if (searchQuery.isBlank()) 1 else 0 // account for "All Nations" top row
        alphabeticalGrouped.forEach { (letter, countries) ->
            map[letter] = idx
            idx += 1 + countries.size
        }
        map
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF070B18),
            modifier = Modifier
                .fillMaxSize()
                .testTag("world_countries_picker_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Header with Globe icon + Title + Close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        DrawnWorldMapGlobeIcon(size = 28.dp)
                        Column {
                            Text(
                                text = "All Countries (A–Z)",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Choose any nation to watch all its Live TV channels",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_countries_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Countries List",
                            tint = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search input
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search country (e.g. Tanzania, United States, UK)...",
                            color = Color(0xFF8A99B5),
                            fontSize = 13.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Countries",
                            tint = NeliGenreCyan
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear Search",
                                    tint = Color(0xFF94A3B8)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF111A33),
                        unfocusedContainerColor = Color(0xFF111A33),
                        focusedBorderColor = NeliGenreCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        cursorColor = NeliGenreCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("world_country_search_input")
                )

                // A-Z Alphabet Quick Jump Strip
                if (letterIndexMap.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("country_alphabet_jump_bar")
                    ) {
                        items(letterIndexMap.keys.toList(), key = { "alpha_$it" }) { letter ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF131D38))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        val targetIdx = letterIndexMap[letter] ?: return@clickable
                                        scope.launch {
                                            listState.animateScrollToItem(targetIdx)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter.toString(),
                                    color = NeliGenreCyan,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Full A-Z Countries List with Flags in Front
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (searchQuery.isBlank()) {
                        item(key = "sheet_country_all_nations") {
                            CountrySheetRow(
                                country = WorldCountriesDirectory.ALL_NATIONS,
                                isSelected = selectedCountryCode.equals("ALL", ignoreCase = true),
                                onClick = {
                                    onSelectCountry(WorldCountriesDirectory.ALL_NATIONS)
                                    onDismiss()
                                }
                            )
                        }
                    }

                    alphabeticalGrouped.forEach { (letter, countries) ->
                        item(key = "alpha_header_$letter") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp, bottom = 3.dp, start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(NeliLogoButtonBrush),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letter.toString(),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                Text(
                                    text = "${countries.size} ${if (countries.size == 1) "country" else "countries"}",
                                    color = Color(0xFF8A99B5),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        items(
                            items = countries,
                            key = { "sheet_country_${it.code}" }
                        ) { country ->
                            CountrySheetRow(
                                country = country,
                                isSelected = selectedCountryCode.equals(country.code, ignoreCase = true),
                                onClick = {
                                    onSelectCountry(country)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountrySheetRow(
    country: WorldCountryEntry,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) Color(0xFF182548) else Color(0xFF0F172D))
            .border(
                width = 1.dp,
                color = if (isSelected) NeliMagenta else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("sheet_country_row_${country.code.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (country.code == "ALL") {
            DrawnWorldMapGlobeIcon(size = 24.dp)
        } else {
            Text(
                text = country.flag,
                fontSize = 22.sp
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = country.name,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (country.code == "ALL") {
                    "All Nations • Global Live TV Channels"
                } else {
                    "${country.region} • ${country.shortDisplayCode}"
                },
                color = Color(0xFF94A3B8),
                fontSize = 11.5.sp,
                maxLines = 1
            )
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliMagenta),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Dedicated Live TV-Only Search Modal opened from the Search button beside the Neliplay logo on Live TV.
 * Searches built-in channels, curated world channels, active country channels, AND dynamically loads
 * any matching country's live channels when the user types a country name (e.g. "USA", "Tanzania", "Kenya").
 */
@Composable
fun LiveTvDedicatedSearchModal(
    baseChannels: List<LiveChannel>,
    activeCountryChannels: List<LiveChannel>,
    onSelectChannel: (LiveChannel) -> Unit,
    onSelectCountry: (WorldCountryEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var fetchedCountryMatches by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var isFetchingCountry by remember { mutableStateOf(false) }

    val matchingCountries = remember(query) {
        val q = query.trim().lowercase()
        if (q.length < 2) emptyList()
        else WorldCountriesDirectory.allCountries.filter {
            it.name.lowercase().contains(q) ||
                it.code.lowercase() == q ||
                it.shortDisplayCode.lowercase() == q
        }.take(4)
    }

    // If user types a country name (e.g., "United States", "Kenya", "India"), fetch its live channels automatically!
    LaunchedEffect(matchingCountries.firstOrNull()?.code) {
        val firstCountry = matchingCountries.firstOrNull()
        if (firstCountry == null) {
            fetchedCountryMatches = emptyList()
            isFetchingCountry = false
        } else {
            isFetchingCountry = true
            fetchedCountryMatches = WorldIptvCountryDirectoryClient.fetchCountryChannels(
                context = context,
                countryCode = firstCountry.code,
                baseChannels = baseChannels
            )
            isFetchingCountry = false
        }
    }

    val allSearchableChannels = remember(baseChannels, activeCountryChannels, fetchedCountryMatches) {
        val merged = LinkedHashMap<String, LiveChannel>()
        fun add(ch: LiveChannel) {
            if (ChannelRepository.isExcludedChannel(ch.name, ch.id)) return
            val key = ChannelRepository.normalizeChannelMatchKey(ch.name).ifBlank { ch.id.lowercase() }
            if (!merged.containsKey(key)) merged[key] = ch
        }
        baseChannels.forEach(::add)
        activeCountryChannels.forEach(::add)
        GlobalCountryChannelCatalog.curatedWorldChannels.forEach { add(it.toLiveChannel()) }
        fetchedCountryMatches.forEach(::add)
        merged.values.toList()
    }

    val filteredChannels = remember(query, allSearchableChannels) {
        val q = query.trim().lowercase()
        if (q.isBlank()) {
            allSearchableChannels.take(36)
        } else {
            allSearchableChannels.filter { ch ->
                ch.name.lowercase().contains(q) ||
                    ch.country.lowercase().contains(q) ||
                    ch.countryCode.lowercase() == q ||
                    ch.description.lowercase().contains(q) ||
                    ch.categories.any { it.lowercase().contains(q) }
            }.take(60)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF070B18),
            modifier = Modifier
                .fillMaxSize()
                .testTag("live_tv_dedicated_search_modal")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LiveTv,
                            contentDescription = null,
                            tint = NeliMagenta,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Search Live TV",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_live_tv_search_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Live TV Search",
                            tint = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = "Search channel, country, sports, news, kids...",
                            color = Color(0xFF8A99B5),
                            fontSize = 13.5.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Live TV",
                            tint = NeliGenreCyan
                        )
                    },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear",
                                    tint = Color(0xFF94A3B8)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF111A33),
                        unfocusedContainerColor = Color(0xFF111A33),
                        focusedBorderColor = NeliMagenta,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        cursorColor = NeliMagenta
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_tv_search_input")
                )

                // Quick Country Match Chips if user typed a country name
                if (matchingCountries.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(matchingCountries, key = { "search_country_${it.code}" }) { country ->
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color(0xFF172445))
                                    .border(1.dp, NeliGenreCyan.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                                    .clickable {
                                        onSelectCountry(country)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(text = country.flag, fontSize = 15.sp)
                                Text(
                                    text = "Open ${country.name}",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                if (isFetchingCountry) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = NeliGenreCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Loading live channels...",
                            color = NeliGenreCyan,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredChannels.isEmpty()) {
                        item(key = "live_search_empty") {
                            Text(
                                text = "No Live TV channels matched \"$query\". Try another channel name or country.",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.5.sp,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    } else {
                        items(
                            items = filteredChannels,
                            key = { "live_search_item_${it.id}" }
                        ) { ch ->
                            val flag = remember(ch.countryCode, ch.country) {
                                WorldCountriesDirectory.findByCodeOrName(
                                    ch.countryCode.ifBlank { ch.country }
                                )?.flag ?: if (ch.isTanzaniaChannel) "🇹🇿" else "🌍"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF0F172D))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                    .clickable {
                                        onDismiss()
                                        onSelectChannel(ch)
                                    }
                                    .padding(10.dp)
                                    .testTag("live_tv_search_result_${ch.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF16203B)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = ch.thumbnailUrl.ifBlank {
                                            ChannelRepository.resolveGuaranteedChannelLogoUrl(ch)
                                        },
                                        contentDescription = ch.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.name,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$flag ${ch.country.ifBlank { if (ch.isTanzaniaChannel) "Tanzania" else "International" }} • ${ch.category}",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(NeliLiveRed.copy(alpha = 0.18f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "LIVE",
                                        color = NeliWarmOrange,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Watch ${ch.name}",
                                    tint = NeliGenreCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
