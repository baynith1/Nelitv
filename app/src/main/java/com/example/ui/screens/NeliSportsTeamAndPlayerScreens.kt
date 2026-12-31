package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stadium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.FreeLiveScoreMatch
import com.example.data.LeagueStandingRow
import com.example.data.LiveMatchScheduleItem
import com.example.data.MatchPlayerLineupEntry
import com.example.data.NeliFreeSportsLiveEngine
import com.example.data.PlayerProfileData
import com.example.data.PlayerProfileRequest
import com.example.data.TeamProfileData
import com.example.data.TeamProfileRequest
import com.example.ui.theme.NeliAccentGreen
import com.example.ui.theme.NeliBorder
import com.example.ui.theme.NeliCardGradientBrush
import com.example.ui.theme.NeliGold
import com.example.ui.theme.NeliLiveRed
import com.example.ui.theme.NeliLogoButtonBrush
import com.example.ui.theme.NeliLogoVerticalBarBrush
import com.example.ui.theme.NeliMainBackgroundBrush
import com.example.ui.theme.NeliPink
import com.example.ui.theme.NeliSurface
import com.example.ui.theme.NeliSurfaceHighlight
import com.example.ui.theme.NeliSurfaceVariant
import com.example.ui.theme.NeliTextMuted
import com.example.ui.theme.NeliTextPrimary
import com.example.ui.theme.NeliTextSecondary
import com.example.ui.theme.NeliThemeManager
import com.example.ui.theme.NeliWarmOrange

private enum class TeamProfileTab(val label: String) {
    OVERVIEW("Overview"),
    SQUAD("Squad"),
    STANDINGS("Standings")
}

/**
 * Reusable League Standings Table strictly styled in NeliPlay's Pink/Orange/Obsidian & Pearl theme.
 * Powered 100% by ESPN's free public Standings API — tapping any club row opens [NeliTeamProfileScreen].
 */
@Composable
fun NeliLeagueStandingsSection(
    initialLeagueSlug: String = "eng.1",
    showLeagueSelector: Boolean = true,
    highlightTeamIds: Set<String> = emptySet(),
    highlightTeamNames: Set<String> = emptySet(),
    onOpenTeamProfile: (TeamProfileRequest) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedLeagueSlug by remember(initialLeagueSlug) {
        mutableStateOf(NeliFreeSportsLiveEngine.resolveLeagueSpec(initialLeagueSlug).slug)
    }
    var standings by remember(selectedLeagueSlug) { mutableStateOf<List<LeagueStandingRow>>(emptyList()) }
    var isLoading by remember(selectedLeagueSlug) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(selectedLeagueSlug, reloadNonce) {
        isLoading = true
        standings = NeliFreeSportsLiveEngine.fetchLeagueStandings(
            leagueSlug = selectedLeagueSlug,
            forceRefresh = reloadNonce > 0
        )
        isLoading = false
    }

    val activeLeague = remember(selectedLeagueSlug) {
        NeliFreeSportsLiveEngine.resolveLeagueSpec(selectedLeagueSlug)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("neli_league_standings_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (showLeagueSelector) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("standings_league_selector")
            ) {
                items(NeliFreeSportsLiveEngine.STANDINGS_LEAGUES, key = { it.slug }) { spec ->
                    val selected = spec.slug == selectedLeagueSlug
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable { selectedLeagueSlug = spec.slug }
                            .testTag("standings_league_pill_${spec.slug}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .then(
                                    if (selected) Modifier.background(NeliLogoButtonBrush)
                                    else Modifier
                                        .background(NeliSurfaceVariant)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(999.dp))
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = spec.shortName,
                                color = if (selected) Color.White else NeliTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(NeliCardGradientBrush)
                .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                .padding(vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.5.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(NeliLogoVerticalBarBrush)
                    )
                    Column {
                        Text(
                            text = "${activeLeague.displayName} Table",
                            color = NeliTextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = "Tap any club for Squad, Fixtures & Bio",
                            color = NeliTextMuted,
                            fontSize = 10.5.sp
                        )
                    }
                }
                IconButton(
                    onClick = { reloadNonce++ },
                    modifier = Modifier.testTag("standings_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh league standings",
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(NeliSurfaceVariant.copy(alpha = 0.7f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("#", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                Text("CLUB", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("P", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                Text("W", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                Text("D", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                Text("L", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                Text("GD", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(30.dp))
                Text("PTS", color = NeliPink, fontSize = 10.5.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.End, modifier = Modifier.width(32.dp))
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = NeliPink, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text("Loading live league standings...", color = NeliTextSecondary, fontSize = 12.sp)
                    }
                }
            } else if (standings.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EmojiEvents,
                        contentDescription = "Standings unavailable",
                        tint = NeliWarmOrange,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = "Standings table updating",
                        color = NeliTextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap refresh or choose another league above.",
                        color = NeliTextSecondary,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val totalRows = standings.size
                standings.forEachIndexed { idx, row ->
                    val isHighlighted = (row.teamId.isNotBlank() && row.teamId in highlightTeamIds) ||
                        highlightTeamNames.any { it.equals(row.teamName, ignoreCase = true) || it.equals(row.teamShortName, ignoreCase = true) }
                    val zoneColor = when {
                        row.rank <= 4 -> NeliPink
                        row.rank in 5..6 -> NeliWarmOrange
                        totalRows >= 16 && row.rank > totalRows - 3 -> NeliLiveRed
                        else -> Color.Transparent
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(
                                if (isHighlighted) NeliPink.copy(alpha = 0.14f)
                                else if (idx % 2 == 1) NeliSurfaceVariant.copy(alpha = 0.32f)
                                else Color.Transparent
                            )
                            .clickable {
                                onOpenTeamProfile(
                                    TeamProfileRequest(
                                        leagueSlug = row.leagueSlug,
                                        teamId = row.teamId,
                                        teamName = row.teamName,
                                        teamLogo = row.teamLogo
                                    )
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("standings_row_${row.rank}_${row.teamShortName}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.width(26.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(zoneColor)
                            )
                            Text(
                                text = row.rank.toString(),
                                color = if (row.rank <= 4) NeliTextPrimary else NeliTextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = if (row.rank <= 4) FontWeight.ExtraBold else FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            SportsCrestCircle(name = row.teamName, logoUrl = row.teamLogo, sizeDp = 24)
                            Text(
                                text = row.teamShortName,
                                color = if (isHighlighted) NeliPink else NeliTextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isHighlighted || row.rank <= 4) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text("${row.played}", color = NeliTextSecondary, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                        Text("${row.wins}", color = NeliTextSecondary, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                        Text("${row.draws}", color = NeliTextSecondary, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                        Text("${row.losses}", color = NeliTextSecondary, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                        Text(
                            text = if (row.goalDiff > 0) "+${row.goalDiff}" else "${row.goalDiff}",
                            color = when {
                                row.goalDiff > 0 -> NeliAccentGreen
                                row.goalDiff < 0 -> NeliLiveRed
                                else -> NeliTextSecondary
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(30.dp)
                        )
                        Text(
                            text = "${row.points}",
                            color = NeliTextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(32.dp)
                        )
                    }
                    if (idx < standings.lastIndex) {
                        HorizontalDivider(color = NeliBorder.copy(alpha = 0.45f), thickness = 0.6.dp)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StandingsLegendDot(color = NeliPink, label = "Top 4 / UCL")
                    StandingsLegendDot(color = NeliWarmOrange, label = "Europa")
                    StandingsLegendDot(color = NeliLiveRed, label = "Relegation")
                }
            }
        }
    }
}

@Composable
private fun StandingsLegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = label, color = NeliTextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Full-Screen Team Profile Page styled 100% in NeliPlay's app color theme.
 * Displays Club Crest, Standing/Record, Wikipedia Club Bio, Upcoming & Recent Fixtures,
 * full Squad Roster grouped by position (tappable to open Individual Player Profile), and League Table.
 */
@Composable
fun NeliTeamProfileScreen(
    request: TeamProfileRequest,
    onOpenPlayer: (PlayerProfileRequest) -> Unit,
    onOpenMatch: (LiveMatchScheduleItem) -> Unit,
    onOpenAnotherTeam: (TeamProfileRequest) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var selectedTab by remember(request.teamId, request.teamName) { mutableStateOf(TeamProfileTab.OVERVIEW) }
    var teamData by remember(request.teamId, request.teamName) { mutableStateOf<TeamProfileData?>(null) }
    var isLoading by remember(request.teamId, request.teamName) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(request, reloadNonce) {
        isLoading = true
        teamData = NeliFreeSportsLiveEngine.fetchTeamProfile(request, forceRefresh = reloadNonce > 0)
        isLoading = false
    }

    val displayName = teamData?.name?.ifBlank { request.teamName } ?: request.teamName
    val displayLogo = teamData?.logo?.ifBlank { request.teamLogo } ?: request.teamLogo
    val leagueLabel = teamData?.leagueName?.ifBlank {
        NeliFreeSportsLiveEngine.resolveLeagueSpec(request.leagueSlug).displayName
    } ?: NeliFreeSportsLiveEngine.resolveLeagueSpec(request.leagueSlug).displayName
    val resolvedTeamId = teamData?.teamId?.ifBlank { request.teamId } ?: request.teamId
    val resolvedLeagueSlug = teamData?.leagueSlug?.ifBlank { request.leagueSlug } ?: request.leagueSlug

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("neli_team_profile_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "team_hero_header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    NeliPink.copy(alpha = if (NeliThemeManager.isLightMode) 0.16f else 0.24f),
                                    NeliWarmOrange.copy(alpha = if (NeliThemeManager.isLightMode) 0.08f else 0.10f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("team_profile_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back from team profile",
                                    tint = NeliTextPrimary
                                )
                            }
                            Text(
                                text = "CLUB PROFILE",
                                color = NeliTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.2.sp
                            )
                            IconButton(
                                onClick = { reloadNonce++ },
                                modifier = Modifier.testTag("team_profile_refresh_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh club profile",
                                    tint = NeliWarmOrange
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(CircleShape)
                                .background(NeliSurface)
                                .border(2.dp, NeliLogoButtonBrush, CircleShape)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (displayLogo.isNotBlank()) {
                                AsyncImage(
                                    model = displayLogo,
                                    contentDescription = "$displayName crest",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = displayName.take(3).uppercase(),
                                    color = NeliPink,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Text(
                            text = displayName,
                            color = NeliTextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(NeliLogoButtonBrush)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = leagueLabel,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            val standing = teamData?.standingSummary.orEmpty()
                            if (standing.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(NeliSurfaceVariant)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = standing,
                                        color = NeliGold,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        val venue = teamData?.venue.orEmpty()
                        val record = teamData?.recordSummary.orEmpty()
                        if (venue.isNotBlank() || record.isNotBlank()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (record.isNotBlank()) {
                                    Text(
                                        text = "Record: $record",
                                        color = NeliTextSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (venue.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Stadium,
                                            contentDescription = "Stadium",
                                            tint = NeliWarmOrange,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = venue,
                                            color = NeliTextSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "team_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NeliSurface)
                        .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TeamProfileTab.entries.forEach { tab ->
                        val active = selectedTab == tab
                        val countSuffix = if (tab == TeamProfileTab.SQUAD && (teamData?.squad?.isNotEmpty() == true)) {
                            " (${teamData?.squad?.size ?: 0})"
                        } else ""
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .then(if (active) Modifier.background(NeliLogoButtonBrush) else Modifier)
                                .clickable { selectedTab = tab }
                                .testTag("team_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${tab.label}$countSuffix",
                                color = if (active) Color.White else NeliTextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (isLoading && teamData == null) {
                item(key = "team_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(color = NeliPink, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                            Text("Loading club squad, fixtures & bio...", color = NeliTextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                when (selectedTab) {
                    TeamProfileTab.OVERVIEW -> {
                        val upcoming = teamData?.upcomingMatches.orEmpty()
                        val recent = teamData?.recentMatches.orEmpty()
                        val wikiBio = teamData?.wikiSummary.orEmpty()

                        if (upcoming.isNotEmpty()) {
                            item(key = "team_upcoming_section") {
                                TeamMatchesCardSection(
                                    title = "Upcoming Fixtures",
                                    matches = upcoming,
                                    onOpenMatch = { onOpenMatch(it.toScheduleItem()) }
                                )
                            }
                        }

                        if (recent.isNotEmpty()) {
                            item(key = "team_recent_section") {
                                TeamMatchesCardSection(
                                    title = "Recent Results",
                                    matches = recent,
                                    onOpenMatch = { onOpenMatch(it.toScheduleItem()) }
                                )
                            }
                        }

                        item(key = "team_wiki_bio") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(NeliCardGradientBrush)
                                    .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.5.dp)
                                            .height(16.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(NeliLogoVerticalBarBrush)
                                    )
                                    Text(
                                        text = "About $displayName",
                                        color = NeliTextPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                                if (teamData?.wikiDescription?.isNotBlank() == true) {
                                    Text(
                                        text = teamData!!.wikiDescription,
                                        color = NeliWarmOrange,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = wikiBio.ifBlank {
                                        "Club profile synced automatically from ESPN Sports & Wikipedia. Tap Squad to explore individual players or Standings for the full league table."
                                    },
                                    color = NeliTextSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }

                    TeamProfileTab.SQUAD -> {
                        val squad = teamData?.squad.orEmpty()
                        if (squad.isEmpty()) {
                            item(key = "team_empty_squad") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(NeliSurface)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                                        .padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Groups,
                                        contentDescription = "Squad unavailable",
                                        tint = NeliWarmOrange,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = "Squad Roster Updating",
                                        color = NeliTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Open any match for this club to tap Starting XI players directly.",
                                        color = NeliTextSecondary,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            val groupedSquad = groupSquadByPosition(squad)
                            groupedSquad.forEach { (groupTitle, players) ->
                                item(key = "squad_hdr_$groupTitle") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(15.dp)
                                                .clip(RoundedCornerShape(99.dp))
                                                .background(NeliLogoVerticalBarBrush)
                                        )
                                        Text(
                                            text = "$groupTitle (${players.size})",
                                            color = NeliTextPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                items(players, key = { "sq_${it.athleteId.ifBlank { it.name }}_${it.jersey}" }) { player ->
                                    TeamSquadPlayerRow(
                                        player = player,
                                        onClick = {
                                            onOpenPlayer(
                                                PlayerProfileRequest(
                                                    playerName = player.name,
                                                    jersey = player.jersey,
                                                    position = player.position,
                                                    headshotUrl = player.headshotUrl,
                                                    age = player.age,
                                                    height = player.height,
                                                    nationality = player.nationality,
                                                    clubName = displayName,
                                                    clubId = resolvedTeamId,
                                                    clubLogo = displayLogo,
                                                    leagueSlug = resolvedLeagueSlug
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    TeamProfileTab.STANDINGS -> {
                        item(key = "team_standings_embedded") {
                            Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                                NeliLeagueStandingsSection(
                                    initialLeagueSlug = resolvedLeagueSlug,
                                    showLeagueSelector = false,
                                    highlightTeamIds = setOfNotNull(resolvedTeamId.takeIf { it.isNotBlank() }),
                                    highlightTeamNames = setOf(displayName, teamData?.shortName.orEmpty()),
                                    onOpenTeamProfile = onOpenAnotherTeam
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamMatchesCardSection(
    title: String,
    matches: List<FreeLiveScoreMatch>,
    onOpenMatch: (FreeLiveScoreMatch) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(NeliCardGradientBrush)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height(16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NeliLogoVerticalBarBrush)
            )
            Text(
                text = title,
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black
            )
        }
        matches.take(5).forEach { m ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliSurfaceVariant)
                    .border(
                        width = 1.dp,
                        color = if (m.isLive) NeliPink.copy(alpha = 0.6f) else NeliBorder.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onOpenMatch(m) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SportsCrestCircle(name = m.homeTeam, logoUrl = m.homeLogo, sizeDp = 24)
                    Text(
                        text = m.homeShortName,
                        color = NeliTextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = if (m.homeScore != null && m.awayScore != null) "${m.homeScore} - ${m.awayScore}" else "VS",
                        color = NeliTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = m.statusClock,
                        color = when {
                            m.isLive -> NeliPink
                            m.isEnded -> NeliTextMuted
                            else -> NeliWarmOrange
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = m.awayShortName,
                        color = NeliTextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    SportsCrestCircle(name = m.awayTeam, logoUrl = m.awayLogo, sizeDp = 24)
                }
            }
        }
    }
}

@Composable
private fun TeamSquadPlayerRow(
    player: MatchPlayerLineupEntry,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NeliSurface)
            .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("squad_player_row_${player.name}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(NeliSurfaceVariant)
                    .border(1.2.dp, NeliPink.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (player.headshotUrl.isNotBlank()) {
                    AsyncImage(
                        model = player.headshotUrl,
                        contentDescription = "${player.name} portrait",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = player.jersey.ifBlank { player.shortName.take(2).uppercase() },
                        color = NeliPink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = player.name,
                    color = NeliTextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaParts = buildList {
                    if (player.jersey.isNotBlank()) add("#${player.jersey}")
                    if (player.position.isNotBlank()) add(player.position)
                    if (player.age.isNotBlank()) add("${player.age} yrs")
                    if (player.nationality.isNotBlank()) add(player.nationality)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        color = NeliTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open ${player.name} profile",
            tint = NeliWarmOrange,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Full-Screen Individual Player Profile powered by ESPN Roster Data + Free Wikipedia Public REST API,
 * styled 100% in NeliPlay's Pink/Orange/Obsidian & Pearl theme.
 */
@Composable
fun NeliPlayerProfileScreen(
    request: PlayerProfileRequest,
    onOpenClub: (TeamProfileRequest) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    var playerData by remember(request.playerName, request.clubName) { mutableStateOf<PlayerProfileData?>(null) }
    var isLoading by remember(request.playerName, request.clubName) { mutableStateOf(true) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(request, reloadNonce) {
        isLoading = true
        playerData = NeliFreeSportsLiveEngine.fetchPlayerProfile(request, forceRefresh = reloadNonce > 0)
        isLoading = false
    }

    val name = playerData?.name?.ifBlank { request.playerName } ?: request.playerName
    val jersey = playerData?.jersey?.ifBlank { request.jersey } ?: request.jersey
    val position = playerData?.position?.ifBlank { request.position } ?: request.position
    val clubName = playerData?.clubName?.ifBlank { request.clubName } ?: request.clubName
    val clubLogo = playerData?.clubLogo?.ifBlank { request.clubLogo } ?: request.clubLogo
    val photoUrl = playerData?.photoUrl?.ifBlank { request.headshotUrl } ?: request.headshotUrl
    val age = playerData?.age?.ifBlank { request.age } ?: request.age
    val height = playerData?.height?.ifBlank { request.height } ?: request.height
    val nationality = playerData?.nationality?.ifBlank { request.nationality } ?: request.nationality

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("neli_player_profile_screen")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "player_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    NeliPink.copy(alpha = if (NeliThemeManager.isLightMode) 0.18f else 0.28f),
                                    NeliWarmOrange.copy(alpha = if (NeliThemeManager.isLightMode) 0.10f else 0.14f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    if (clubLogo.isNotBlank()) {
                        AsyncImage(
                            model = clubLogo,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(180.dp)
                                .align(Alignment.Center)
                                .alpha(0.11f)
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("player_profile_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back from player profile",
                                    tint = NeliTextPrimary
                                )
                            }
                            Text(
                                text = "PLAYER PROFILE",
                                color = NeliTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.2.sp
                            )
                            IconButton(
                                onClick = { reloadNonce++ },
                                modifier = Modifier.testTag("player_profile_refresh_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh player bio",
                                    tint = NeliWarmOrange
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .clip(CircleShape)
                                .background(NeliSurface)
                                .border(2.5.dp, NeliLogoButtonBrush, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (photoUrl.isNotBlank()) {
                                AsyncImage(
                                    model = photoUrl,
                                    contentDescription = "$name photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "$name avatar",
                                    tint = NeliPink,
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                        }

                        Text(
                            text = name,
                            color = NeliTextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            textAlign = TextAlign.Center
                        )

                        val subtitle = playerData?.wikiDescription.orEmpty().ifBlank {
                            listOfNotNull(
                                position.takeIf { it.isNotBlank() },
                                clubName.takeIf { it.isNotBlank() }
                            ).joinToString(" • ")
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = NeliWarmOrange,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            item(key = "player_quick_stats") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(NeliCardGradientBrush)
                        .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Player Overview",
                            color = NeliTextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(NeliPink.copy(alpha = 0.16f))
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "Live Profile",
                                color = NeliPink,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerStatColumn(
                            label = "Jersey",
                            value = if (jersey.isNotBlank()) "#$jersey" else "—",
                            accent = NeliPink,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(NeliBorder)
                        )
                        PlayerStatColumn(
                            label = "Position",
                            value = position.ifBlank { "PRO" }.uppercase(),
                            accent = NeliWarmOrange,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(NeliBorder)
                        )
                        Column(
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = clubName.isNotBlank()) {
                                    onOpenClub(
                                        TeamProfileRequest(
                                            leagueSlug = playerData?.leagueSlug?.ifBlank { request.leagueSlug } ?: request.leagueSlug,
                                            teamId = playerData?.clubId?.ifBlank { request.clubId } ?: request.clubId,
                                            teamName = clubName,
                                            teamLogo = clubLogo
                                        )
                                    )
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("player_profile_club_btn"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(text = "Club", color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (clubLogo.isNotBlank()) {
                                    SportsCrestCircle(name = clubName, logoUrl = clubLogo, sizeDp = 18)
                                }
                                Text(
                                    text = clubName.ifBlank { "Club" },
                                    color = NeliTextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    val extraAttributes = buildList {
                        if (age.isNotBlank()) add("Age" to "$age yrs")
                        if (height.isNotBlank()) add("Height" to height)
                        if (nationality.isNotBlank()) add("Nation" to nationality)
                    }
                    if (extraAttributes.isNotEmpty()) {
                        HorizontalDivider(color = NeliBorder.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            extraAttributes.forEach { (k, v) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(NeliSurfaceVariant)
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(text = k, color = NeliTextMuted, fontSize = 10.sp)
                                    Text(
                                        text = v,
                                        color = NeliTextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "player_wiki_bio_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(NeliCardGradientBrush)
                        .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .height(16.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(NeliLogoVerticalBarBrush)
                            )
                            Text(
                                text = "Biography & Career",
                                color = NeliTextPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(NeliSurfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = "Wikipedia source",
                                tint = NeliWarmOrange,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Wikipedia",
                                color = NeliTextSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isLoading) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(color = NeliPink, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Fetching player bio from Wikipedia...", color = NeliTextSecondary, fontSize = 12.sp)
                        }
                    } else {
                        val bioText = playerData?.wikiBioExtract.orEmpty()
                        if (bioText.isNotBlank()) {
                            Text(
                                text = bioText,
                                color = NeliTextPrimary.copy(alpha = 0.92f),
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(NeliSurfaceVariant)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SportsSoccer,
                                    contentDescription = "Bio pending",
                                    tint = NeliWarmOrange,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Wikipedia biography for $name is currently unavailable offline. Pull or tap refresh when connected.",
                                    color = NeliTextSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerStatColumn(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(text = label, color = NeliTextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = value,
            color = accent,
            fontSize = 19.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SportsCrestCircle(
    name: String,
    logoUrl: String,
    sizeDp: Int
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(NeliSurfaceHighlight.copy(alpha = 0.65f))
            .border(0.8.dp, NeliBorder, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = "$name crest",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
            )
        } else {
            Text(
                text = name.take(2).uppercase(),
                color = NeliTextPrimary,
                fontSize = (sizeDp / 2.6f).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

private fun groupSquadByPosition(squad: List<MatchPlayerLineupEntry>): List<Pair<String, List<MatchPlayerLineupEntry>>> {
    val gks = mutableListOf<MatchPlayerLineupEntry>()
    val defs = mutableListOf<MatchPlayerLineupEntry>()
    val mids = mutableListOf<MatchPlayerLineupEntry>()
    val fwds = mutableListOf<MatchPlayerLineupEntry>()
    val others = mutableListOf<MatchPlayerLineupEntry>()

    squad.forEach { p ->
        val pos = p.position.uppercase()
        when {
            pos.contains("GK") || pos.contains("GOAL") || pos == "G" -> gks.add(p)
            pos.contains("D") || pos.contains("CB") || pos.contains("LB") || pos.contains("RB") || pos.contains("BACK") -> defs.add(p)
            pos.contains("M") || pos.contains("CM") || pos.contains("CDM") || pos.contains("CAM") -> mids.add(p)
            pos.contains("F") || pos.contains("ST") || pos.contains("W") || pos.contains("ATT") || pos.contains("CF") -> fwds.add(p)
            else -> others.add(p)
        }
    }

    return buildList {
        if (gks.isNotEmpty()) add("Goalkeepers" to gks)
        if (defs.isNotEmpty()) add("Defenders" to defs)
        if (mids.isNotEmpty()) add("Midfielders" to mids)
        if (fwds.isNotEmpty()) add("Forwards" to fwds)
        if (others.isNotEmpty()) add("Squad Players" to others)
    }
}
