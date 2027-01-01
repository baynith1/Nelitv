package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.FreeLiveScoreMatch
import com.example.data.LiveMatchScheduleItem
import com.example.data.MatchDetailSummaryData
import com.example.data.MatchPlayerLineupEntry
import com.example.data.NeliFreeSportsLiveEngine
import com.example.data.NeliMatchAlertsManager
import com.example.data.PlayerProfileRequest
import com.example.data.TeamLineupSheet
import com.example.data.TeamProfileRequest
import com.example.model.LiveChannel
import com.example.player.LivePlayerController
import com.example.player.PlayerUiState
import com.example.ui.theme.NeliAccentGreen
import com.example.ui.theme.NeliBlackBlueDeep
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
import com.example.ui.theme.NeliWarmOrange
import kotlinx.coroutines.delay

private enum class MatchDetailTab(val label: String) {
    STATS("Analytics"),
    LINEUP("Line-Up"),
    TABLE("Table"),
    MORE("Matches")
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * Dedicated Standalone Live Match Player & Match Center screen — themed 100% in NeliPlay's
 * Pink/Orange/Obsidian & Pearl palette (Light & Dark mode aware).
 * Tapping either club crest opens [NeliTeamProfileScreen]; tapping any player on the pitch,
 * bench, or key events opens [NeliPlayerProfileScreen] with Wikipedia bio & photo.
 */
@OptIn(UnstableApi::class)
@Composable
fun NeliStandaloneMatchPlayerScreen(
    match: LiveMatchScheduleItem,
    allChannels: List<LiveChannel>,
    allMatches: List<LiveMatchScheduleItem>,
    onSelectAnotherMatch: (LiveMatchScheduleItem) -> Unit,
    onSelectLiveChannel: (LiveChannel) -> Unit,
    onOpenTeamProfile: (TeamProfileRequest) -> Unit = {},
    onOpenPlayerProfile: (PlayerProfileRequest) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }

    var isLandscapeFullscreen by remember(match.id) { mutableStateOf(false) }
    var showPlayerControls by remember { mutableStateOf(true) }
    var selectedTab by remember(match.id) {
        mutableStateOf(
            if (match.manualStatus.equals("ended", ignoreCase = true)) MatchDetailTab.STATS
            else MatchDetailTab.STATS
        )
    }
    var selectedLineupSide by remember(match.id) { mutableIntStateOf(0) }

    var clockNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            clockNowMs = System.currentTimeMillis()
        }
    }

    LaunchedEffect(showPlayerControls, isLandscapeFullscreen) {
        if (showPlayerControls) {
            delay(4_500L)
            showPlayerControls = false
        }
    }

    DisposableEffect(isLandscapeFullscreen, activity) {
        if (activity != null) {
            val window = activity.window
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            if (isLandscapeFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (activity != null && isLandscapeFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler {
        if (isLandscapeFullscreen) {
            isLandscapeFullscreen = false
        } else {
            onBack()
        }
    }

    val freeLiveScores by NeliFreeSportsLiveEngine.liveScores.collectAsState()
    val remindedIds by NeliMatchAlertsManager.remindedMatchIds.collectAsState()
    val userVotes by NeliMatchAlertsManager.userMatchVotes.collectAsState()

    LaunchedEffect(Unit) {
        NeliFreeSportsLiveEngine.startAutoRefresh()
    }

    val linkedEspnMatch: FreeLiveScoreMatch? = remember(match, freeLiveScores) {
        NeliFreeSportsLiveEngine.findMatchingLiveScoreForSchedule(match, freeLiveScores)
    }

    val effectiveLeagueSlug = remember(match, linkedEspnMatch) {
        match.espnLeagueSlug.ifBlank { linkedEspnMatch?.leagueSlug.orEmpty() }
            .ifBlank { NeliFreeSportsLiveEngine.resolveLeagueSpec(match.leagueLabel).slug }
    }
    val effectiveTeamAId = remember(match, linkedEspnMatch) {
        match.teamAId.ifBlank { linkedEspnMatch?.homeTeamId.orEmpty() }
    }
    val effectiveTeamBId = remember(match, linkedEspnMatch) {
        match.teamBId.ifBlank { linkedEspnMatch?.awayTeamId.orEmpty() }
    }

    var matchSummary by remember(match.id, linkedEspnMatch?.eventId) {
        mutableStateOf<MatchDetailSummaryData?>(null)
    }
    var isLoadingSummary by remember(match.id, linkedEspnMatch?.eventId) {
        mutableStateOf(false)
    }

    LaunchedEffect(match.id, linkedEspnMatch?.eventId, linkedEspnMatch?.leagueSlug) {
        val slug = match.espnLeagueSlug.ifBlank { linkedEspnMatch?.leagueSlug.orEmpty() }
        val eventId = match.espnEventId.ifBlank { linkedEspnMatch?.eventId.orEmpty() }
        if (slug.isNotBlank() && eventId.isNotBlank()) {
            isLoadingSummary = true
            matchSummary = NeliFreeSportsLiveEngine.fetchMatchSummary(slug, eventId)
            isLoadingSummary = false
        }
    }

    val isLiveNow = remember(match, clockNowMs, linkedEspnMatch) {
        when {
            match.manualStatus.equals("ended", ignoreCase = true) -> false
            match.manualStatus.equals("live", ignoreCase = true) -> true
            NeliMatchAlertsManager.isMatchLiveNow(match, clockNowMs) -> true
            linkedEspnMatch?.isLive == true -> true
            else -> false
        }
    }
    val isEnded = remember(match, clockNowMs, linkedEspnMatch) {
        when {
            match.manualStatus.equals("ended", ignoreCase = true) -> true
            match.manualStatus.equals("live", ignoreCase = true) -> false
            NeliMatchAlertsManager.isMatchFinished(match, clockNowMs) -> true
            linkedEspnMatch?.isEnded == true && !match.hasTemporaryStreamUrl -> true
            else -> false
        }
    }
    LaunchedEffect(match.id, isEnded) {
        if (isEnded) {
            selectedTab = MatchDetailTab.STATS
        }
    }

    val playableChannel: LiveChannel? = remember(match, allChannels, isLiveNow, isEnded) {
        if (!isLiveNow || isEnded) null
        else NeliMatchAlertsManager.resolvePlayableChannelForMatch(allChannels, match)
    }

    val playerController = remember(playableChannel?.streamUrl) {
        playableChannel?.let { ch -> LivePlayerController(context.applicationContext, ch) }
    }
    DisposableEffect(playerController) {
        onDispose { runCatching { playerController?.release() } }
    }

    val displayScoreA = match.scoreA ?: linkedEspnMatch?.homeScore
    val displayScoreB = match.scoreB ?: linkedEspnMatch?.awayScore
    val displayClockLabel = when {
        isEnded -> linkedEspnMatch?.statusClock?.takeIf { it.isNotBlank() } ?: "FULL TIME"
        isLiveNow -> linkedEspnMatch?.statusClock?.takeIf { it.isNotBlank() } ?: "LIVE"
        else -> NeliMatchAlertsManager.formatLiveCountdownHms(match, clockNowMs)
    }
    val supportStats = remember(match.id, userVotes) {
        NeliMatchAlertsManager.getFanSupportStats(match, userVotes)
    }

    val openTeamA = {
        onOpenTeamProfile(
            TeamProfileRequest(
                leagueSlug = effectiveLeagueSlug,
                teamId = effectiveTeamAId.ifBlank { matchSummary?.homeLineup?.teamId.orEmpty() },
                teamName = match.teamA,
                teamLogo = match.teamALogo
            )
        )
    }
    val openTeamB = {
        onOpenTeamProfile(
            TeamProfileRequest(
                leagueSlug = effectiveLeagueSlug,
                teamId = effectiveTeamBId.ifBlank { matchSummary?.awayLineup?.teamId.orEmpty() },
                teamName = match.teamB,
                teamLogo = match.teamBLogo
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NeliMainBackgroundBrush)
            .testTag("standalone_match_player_screen")
    ) {
        if (isLandscapeFullscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { showPlayerControls = !showPlayerControls }
            ) {
                MatchPlayerStageContent(
                    match = match,
                    playableChannel = playableChannel,
                    playerController = playerController,
                    isLiveNow = isLiveNow,
                    isEnded = isEnded,
                    displayScoreA = displayScoreA,
                    displayScoreB = displayScoreB,
                    displayClockLabel = displayClockLabel,
                    isReminded = match.id in remindedIds,
                    isFullscreen = true,
                    showControls = showPlayerControls,
                    onToggleControls = { showPlayerControls = !showPlayerControls },
                    onToggleFullscreen = { isLandscapeFullscreen = false },
                    onBack = { isLandscapeFullscreen = false },
                    onToggleReminder = { NeliMatchAlertsManager.toggleMatchReminder(context, match) },
                    onTapTeamA = openTeamA,
                    onTapTeamB = openTeamB
                )
            }
        } else {
            val combinedOtherMatches = remember(allMatches, freeLiveScores, match.id) {
                buildList {
                    addAll(allMatches.filter { it.id != match.id })
                    freeLiveScores.forEach { espn ->
                        val converted = espn.toScheduleItem()
                        if (converted.id != match.id &&
                            none {
                                it.teamA.equals(converted.teamA, true) &&
                                    it.teamB.equals(converted.teamB, true)
                            }
                        ) {
                            add(converted)
                        }
                    }
                }.take(18)
            }

            val openEventPlayerProfile: (String, String) -> Unit = { playerName, teamName ->
                val isHome = teamName.equals(match.teamA, ignoreCase = true)
                onOpenPlayerProfile(
                    PlayerProfileRequest(
                        playerName = playerName,
                        clubName = teamName.ifBlank { if (isHome) match.teamA else match.teamB },
                        clubId = if (isHome) effectiveTeamAId else effectiveTeamBId,
                        clubLogo = if (isHome) match.teamALogo else match.teamBLogo,
                        leagueSlug = effectiveLeagueSlug
                    )
                )
            }

            val openLineupPlayerProfile: (MatchPlayerLineupEntry, Int) -> Unit = { player, side ->
                val isHome = side == 0
                onOpenPlayerProfile(
                    PlayerProfileRequest(
                        playerName = player.name,
                        jersey = player.jersey,
                        position = player.position,
                        headshotUrl = player.headshotUrl,
                        age = player.age,
                        height = player.height,
                        nationality = player.nationality,
                        clubName = if (isHome) match.teamA else match.teamB,
                        clubId = if (isHome) effectiveTeamAId else effectiveTeamBId,
                        clubLogo = if (isHome) match.teamALogo else match.teamBLogo,
                        leagueSlug = effectiveLeagueSlug
                    )
                )
            }

            val onTapOtherMatch: (LiveMatchScheduleItem, Boolean) -> Unit = { other, otherLive ->
                if (!other.usesStandaloneMatchPlayer && otherLive) {
                    val ch = NeliMatchAlertsManager.resolvePlayableChannelForMatch(allChannels, other)
                    if (ch != null) onSelectLiveChannel(ch)
                    else onSelectAnotherMatch(other)
                } else {
                    onSelectAnotherMatch(other)
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                val isWideTabletLayout = maxWidth >= 680.dp

                if (isWideTabletLayout) {
                    // Tablet / Foldable / TV Adaptive 2-Pane Sports Hub Layout
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Left Pane: 16:9 Stage + Live/Final Scoreboard Card
                        LazyColumn(
                            modifier = Modifier
                                .weight(0.47f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "tablet_match_stage") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(NeliBlackBlueDeep)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
                                        .clickable { showPlayerControls = !showPlayerControls }
                                        .testTag("standalone_match_player_stage")
                                ) {
                                    MatchPlayerStageContent(
                                        match = match,
                                        playableChannel = playableChannel,
                                        playerController = playerController,
                                        isLiveNow = isLiveNow,
                                        isEnded = isEnded,
                                        displayScoreA = displayScoreA,
                                        displayScoreB = displayScoreB,
                                        displayClockLabel = displayClockLabel,
                                        isReminded = match.id in remindedIds,
                                        isFullscreen = false,
                                        showControls = showPlayerControls,
                                        onToggleControls = { showPlayerControls = !showPlayerControls },
                                        onToggleFullscreen = { isLandscapeFullscreen = true },
                                        onBack = onBack,
                                        onToggleReminder = { NeliMatchAlertsManager.toggleMatchReminder(context, match) },
                                        onTapTeamA = openTeamA,
                                        onTapTeamB = openTeamB
                                    )
                                }
                            }
                            item(key = "tablet_match_scoreboard_card") {
                                MatchCenterScoreboardCard(
                                    match = match,
                                    isLiveNow = isLiveNow,
                                    isEnded = isEnded,
                                    scoreA = displayScoreA,
                                    scoreB = displayScoreB,
                                    clockLabel = displayClockLabel,
                                    supportStats = supportStats,
                                    onVoteA = { NeliMatchAlertsManager.voteForMatchTeam(context, match.id, true) },
                                    onVoteB = { NeliMatchAlertsManager.voteForMatchTeam(context, match.id, false) },
                                    onTapTeamA = openTeamA,
                                    onTapTeamB = openTeamB
                                )
                            }
                        }

                        // Right Pane: Pinned Tabs + Independent Scrollable Analytics / Line-Up / Table / Matches
                        Column(
                            modifier = Modifier
                                .weight(0.53f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(NeliSurface)
                                    .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                MatchDetailTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .then(if (selected) Modifier.background(NeliLogoButtonBrush) else Modifier)
                                            .clickable { selectedTab = tab }
                                            .testTag("match_tab_${tab.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tab.label,
                                            color = if (selected) Color.White else NeliTextSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                when (selectedTab) {
                                    MatchDetailTab.STATS -> {
                                        item(key = "tablet_match_stats_panel") {
                                            MatchStatsAndInfoPanel(
                                                match = match,
                                                summary = matchSummary,
                                                isLoading = isLoadingSummary,
                                                isLiveNow = isLiveNow,
                                                isEnded = isEnded,
                                                onOpenEventPlayer = openEventPlayerProfile
                                            )
                                        }
                                    }
                                    MatchDetailTab.LINEUP -> {
                                        item(key = "tablet_match_lineup_panel") {
                                            MatchPitchLineupPanel(
                                                match = match,
                                                summary = matchSummary,
                                                isLoading = isLoadingSummary,
                                                selectedSide = selectedLineupSide,
                                                onSelectSide = { selectedLineupSide = it },
                                                onOpenPlayer = openLineupPlayerProfile
                                            )
                                        }
                                    }
                                    MatchDetailTab.TABLE -> {
                                        item(key = "tablet_match_league_table_panel") {
                                            NeliLeagueStandingsSection(
                                                initialLeagueSlug = effectiveLeagueSlug,
                                                showLeagueSelector = true,
                                                highlightTeamIds = setOfNotNull(
                                                    effectiveTeamAId.takeIf { it.isNotBlank() },
                                                    effectiveTeamBId.takeIf { it.isNotBlank() }
                                                ),
                                                highlightTeamNames = setOf(match.teamA, match.teamB),
                                                onOpenTeamProfile = onOpenTeamProfile
                                            )
                                        }
                                    }
                                    MatchDetailTab.MORE -> {
                                        if (combinedOtherMatches.isEmpty()) {
                                            item(key = "tablet_no_more_matches") {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(NeliSurface)
                                                        .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
                                                        .padding(20.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = "No other matches scheduled right now.",
                                                        color = NeliTextSecondary,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                            }
                                        } else {
                                            items(combinedOtherMatches, key = { "tablet_other_${it.id}" }) { other ->
                                                val otherLive = NeliMatchAlertsManager.isMatchLiveNow(other, clockNowMs)
                                                val otherEnded = NeliMatchAlertsManager.isMatchFinished(other, clockNowMs)
                                                val otherEspn = NeliFreeSportsLiveEngine.findMatchingLiveScoreForSchedule(other, freeLiveScores)
                                                CompactOtherMatchRow(
                                                    item = other,
                                                    isLive = otherLive || otherEspn?.isLive == true,
                                                    isEnded = otherEnded,
                                                    scoreA = other.scoreA ?: otherEspn?.homeScore,
                                                    scoreB = other.scoreB ?: otherEspn?.awayScore,
                                                    onClick = { onTapOtherMatch(other, otherLive) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Phone Compact Vertical Layout
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(NeliBlackBlueDeep)
                                .clickable { showPlayerControls = !showPlayerControls }
                                .testTag("standalone_match_player_stage")
                        ) {
                            MatchPlayerStageContent(
                                match = match,
                                playableChannel = playableChannel,
                                playerController = playerController,
                                isLiveNow = isLiveNow,
                                isEnded = isEnded,
                                displayScoreA = displayScoreA,
                                displayScoreB = displayScoreB,
                                displayClockLabel = displayClockLabel,
                                isReminded = match.id in remindedIds,
                                isFullscreen = false,
                                showControls = showPlayerControls,
                                onToggleControls = { showPlayerControls = !showPlayerControls },
                                onToggleFullscreen = { isLandscapeFullscreen = true },
                                onBack = onBack,
                                onToggleReminder = { NeliMatchAlertsManager.toggleMatchReminder(context, match) },
                                onTapTeamA = openTeamA,
                                onTapTeamB = openTeamB
                            )
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "match_scoreboard_card") {
                                MatchCenterScoreboardCard(
                                    match = match,
                                    isLiveNow = isLiveNow,
                                    isEnded = isEnded,
                                    scoreA = displayScoreA,
                                    scoreB = displayScoreB,
                                    clockLabel = displayClockLabel,
                                    supportStats = supportStats,
                                    onVoteA = { NeliMatchAlertsManager.voteForMatchTeam(context, match.id, true) },
                                    onVoteB = { NeliMatchAlertsManager.voteForMatchTeam(context, match.id, false) },
                                    onTapTeamA = openTeamA,
                                    onTapTeamB = openTeamB
                                )
                            }

                            // 4 NeliPlay-Themed Tabs: Analytics | Line-Up | Table | Matches
                            item(key = "match_center_tabs") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(NeliSurface)
                                        .border(1.dp, NeliBorder, RoundedCornerShape(14.dp))
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MatchDetailTab.entries.forEach { tab ->
                                        val selected = selectedTab == tab
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .then(if (selected) Modifier.background(NeliLogoButtonBrush) else Modifier)
                                                .clickable { selectedTab = tab }
                                                .testTag("match_tab_${tab.name.lowercase()}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = tab.label,
                                                color = if (selected) Color.White else NeliTextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            when (selectedTab) {
                                MatchDetailTab.STATS -> {
                                    item(key = "match_stats_panel") {
                                        MatchStatsAndInfoPanel(
                                            match = match,
                                            summary = matchSummary,
                                            isLoading = isLoadingSummary,
                                            isLiveNow = isLiveNow,
                                            isEnded = isEnded,
                                            onOpenEventPlayer = openEventPlayerProfile
                                        )
                                    }
                                }

                                MatchDetailTab.LINEUP -> {
                                    item(key = "match_lineup_panel") {
                                        MatchPitchLineupPanel(
                                            match = match,
                                            summary = matchSummary,
                                            isLoading = isLoadingSummary,
                                            selectedSide = selectedLineupSide,
                                            onSelectSide = { selectedLineupSide = it },
                                            onOpenPlayer = openLineupPlayerProfile
                                        )
                                    }
                                }

                                MatchDetailTab.TABLE -> {
                                    item(key = "match_league_table_panel") {
                                        NeliLeagueStandingsSection(
                                            initialLeagueSlug = effectiveLeagueSlug,
                                            showLeagueSelector = true,
                                            highlightTeamIds = setOfNotNull(
                                                effectiveTeamAId.takeIf { it.isNotBlank() },
                                                effectiveTeamBId.takeIf { it.isNotBlank() }
                                            ),
                                            highlightTeamNames = setOf(match.teamA, match.teamB),
                                            onOpenTeamProfile = onOpenTeamProfile
                                        )
                                    }
                                }

                                MatchDetailTab.MORE -> {
                                    if (combinedOtherMatches.isEmpty()) {
                                        item(key = "no_more_matches") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(NeliSurface)
                                                    .border(1.dp, NeliBorder, RoundedCornerShape(16.dp))
                                                    .padding(20.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "No other matches scheduled right now.",
                                                    color = NeliTextSecondary,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    } else {
                                        items(combinedOtherMatches, key = { "other_${it.id}" }) { other ->
                                            val otherLive = NeliMatchAlertsManager.isMatchLiveNow(other, clockNowMs)
                                            val otherEnded = NeliMatchAlertsManager.isMatchFinished(other, clockNowMs)
                                            val otherEspn = NeliFreeSportsLiveEngine.findMatchingLiveScoreForSchedule(other, freeLiveScores)
                                            CompactOtherMatchRow(
                                                item = other,
                                                isLive = otherLive || otherEspn?.isLive == true,
                                                isEnded = otherEnded,
                                                scoreA = other.scoreA ?: otherEspn?.homeScore,
                                                scoreB = other.scoreB ?: otherEspn?.awayScore,
                                                onClick = { onTapOtherMatch(other, otherLive) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MatchPlayerStageContent(
    match: LiveMatchScheduleItem,
    playableChannel: LiveChannel?,
    playerController: LivePlayerController?,
    isLiveNow: Boolean,
    isEnded: Boolean,
    displayScoreA: Int?,
    displayScoreB: Int?,
    displayClockLabel: String,
    isReminded: Boolean,
    isFullscreen: Boolean,
    showControls: Boolean,
    onToggleControls: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onToggleReminder: () -> Unit,
    onTapTeamA: () -> Unit,
    onTapTeamB: () -> Unit
) {
    val hasActiveVideo = isLiveNow && !isEnded && playableChannel != null && playerController != null

    if (hasActiveVideo && playerController != null) {
        val uiState by playerController.uiState.collectAsState()
        val playbackInfo by playerController.playbackInfo.collectAsState()

        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = playerController.getPlayer()
                    }
                },
                update = { view ->
                    val p = playerController.getPlayer()
                    if (view.player != p) view.player = p
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onToggleControls() }
            )

            when (val state = uiState) {
                is PlayerUiState.Loading, is PlayerUiState.Buffering -> {
                    CircularProgressIndicator(
                        color = NeliWarmOrange,
                        strokeWidth = 3.dp,
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.Center)
                    )
                }

                is PlayerUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(14.dp))
                            .background(NeliBlackBlueDeep.copy(alpha = 0.92f))
                            .border(1.dp, NeliPink.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = state.userFriendlyMessage.ifBlank { "Stream reconnecting..." },
                            color = Color.White,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(NeliLogoButtonBrush)
                                .clickable { playerController.retry() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Retry stream",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text("Retry Stream", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                else -> Unit
            }

            if (showControls) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.62f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.68f)
                                )
                            )
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("standalone_match_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back from match player",
                                    tint = Color.White
                                )
                            }
                            Text(
                                text = match.matchTitle,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(NeliLogoButtonBrush)
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { playerController.togglePlayPause() }) {
                                Icon(
                                    imageVector = if (playbackInfo.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playbackInfo.isPlaying) "Pause stream" else "Play stream",
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = { playerController.toggleMute() }) {
                                Icon(
                                    imageVector = if (playbackInfo.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (playbackInfo.isMuted) "Unmute stream" else "Mute stream",
                                    tint = Color.White
                                )
                            }
                            Text(
                                text = playbackInfo.activeVideoResolutionLabel.ifBlank { "ABR AUTO" },
                                color = NeliGold,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("standalone_match_fullscreen_btn")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen landscape",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    } else {
        // NeliPlay-themed 16:9 Cinema Match Stage (Obsidian + Pink/Orange radial glow)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF331129),
                            Color(0xFF140D22),
                            NeliBlackBlueDeep
                        )
                    )
                )
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .testTag("standalone_match_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back from match view",
                    tint = Color.White
                )
            }

            val badgeText = when {
                isEnded -> "MATCH ENDED"
                isLiveNow -> "LIVE NOW"
                else -> "UPCOMING"
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .then(
                        when {
                            isEnded -> Modifier.background(Color(0xFF2B324A))
                            isLiveNow -> Modifier.background(NeliLogoButtonBrush)
                            else -> Modifier.background(NeliWarmOrange)
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    MatchTeamCrestBadge(
                        name = match.teamA,
                        logoUrl = match.teamALogo,
                        sizeDp = 54,
                        onDarkStage = true,
                        onClick = onTapTeamA
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (displayScoreA != null && displayScoreB != null) {
                                "$displayScoreA : $displayScoreB"
                            } else {
                                "VS"
                            },
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = displayClockLabel,
                            color = if (isLiveNow) NeliPink else NeliGold,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    MatchTeamCrestBadge(
                        name = match.teamB,
                        logoUrl = match.teamBLogo,
                        sizeDp = 54,
                        onDarkStage = true,
                        onClick = onTapTeamB
                    )
                }

                val stageHint = when {
                    isEnded -> "Full Time • Tap any club or player for full stats & bio"
                    isLiveNow -> "LIVE NOW • Auto-updated Score, Pitch Line-Up & Table"
                    else -> "Kickoff at ${match.kickoffLabelEat} • Tap crests for club profile"
                }
                Text(
                    text = stageHint,
                    color = Color(0xFFD6DEEE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                if (!isEnded && !isLiveNow) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (isReminded) Modifier.background(NeliAccentGreen)
                                else Modifier.background(NeliLogoButtonBrush)
                            )
                            .clickable(onClick = onToggleReminder)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag("standalone_match_remind_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isReminded) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                            contentDescription = "Toggle kickoff reminder",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isReminded) "Reminder Set" else "Remind Me at Kickoff",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchTeamCrestBadge(
    name: String,
    logoUrl: String,
    sizeDp: Int,
    onDarkStage: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(
                if (onDarkStage) Color.White.copy(alpha = 0.14f)
                else NeliSurfaceHighlight.copy(alpha = 0.7f)
            )
            .border(
                width = 1.dp,
                color = if (onDarkStage) NeliPink.copy(alpha = 0.45f) else NeliBorder,
                shape = CircleShape
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = "$name logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            )
        } else {
            Text(
                text = name.take(2).uppercase(),
                color = if (onDarkStage) Color.White else NeliTextPrimary,
                fontSize = (sizeDp / 3).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}

@Composable
private fun MatchCenterScoreboardCard(
    match: LiveMatchScheduleItem,
    isLiveNow: Boolean,
    isEnded: Boolean,
    scoreA: Int?,
    scoreB: Int?,
    clockLabel: String,
    supportStats: NeliMatchAlertsManager.MatchFanSupportStats,
    onVoteA: () -> Unit,
    onVoteB: () -> Unit,
    onTapTeamA: () -> Unit,
    onTapTeamB: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
                text = match.leagueLabel.ifBlank { "LIVE MATCH" },
                color = NeliWarmOrange,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = when {
                    isEnded -> "FT • Ended"
                    isLiveNow -> "● $clockLabel"
                    else -> "${match.date} • ${match.kickoffLabelEat}"
                },
                color = when {
                    isLiveNow -> NeliPink
                    isEnded -> NeliTextMuted
                    else -> NeliGold
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onTapTeamA)
                    .padding(vertical = 4.dp)
                    .testTag("match_scoreboard_team_a"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MatchTeamCrestBadge(name = match.teamA, logoUrl = match.teamALogo, sizeDp = 46)
                Text(
                    text = match.teamA,
                    color = NeliTextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "View Club ›",
                    color = NeliPink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Text(
                    text = if (scoreA != null && scoreB != null) "$scoreA : $scoreB" else "VS",
                    color = NeliTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black
                )
                if (match.channelName.isNotBlank()) {
                    Text(
                        text = match.channelName,
                        color = NeliTextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onTapTeamB)
                    .padding(vertical = 4.dp)
                    .testTag("match_scoreboard_team_b"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MatchTeamCrestBadge(name = match.teamB, logoUrl = match.teamBLogo, sizeDp = 46)
                Text(
                    text = match.teamB,
                    color = NeliTextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "View Club ›",
                    color = NeliWarmOrange,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Fan Support Vote Bar strictly in NeliPink vs NeliWarmOrange
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onVoteA)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ThumbUp,
                        contentDescription = "Support ${match.teamA}",
                        tint = if (supportStats.userVoteSide == "A") NeliPink else NeliTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${supportStats.teamAPercent}%",
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "${supportStats.totalSupporters} Fans cheering",
                    color = NeliTextMuted,
                    fontSize = 11.sp
                )
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onVoteB)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${supportStats.teamBPercent}%",
                        color = NeliTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.Default.ThumbUp,
                        contentDescription = "Support ${match.teamB}",
                        tint = if (supportStats.userVoteSide == "B") NeliWarmOrange else NeliTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NeliSurfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(supportStats.teamAPercent.coerceIn(5, 95).toFloat())
                        .background(NeliPink)
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(supportStats.teamBPercent.coerceIn(5, 95).toFloat())
                        .background(NeliWarmOrange)
                )
            }
        }
    }
}

@Composable
private fun MatchPitchLineupPanel(
    match: LiveMatchScheduleItem,
    summary: MatchDetailSummaryData?,
    isLoading: Boolean,
    selectedSide: Int,
    onSelectSide: (Int) -> Unit,
    onOpenPlayer: (MatchPlayerLineupEntry, Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliCardGradientBrush)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(match.teamA, match.teamB).forEachIndexed { idx, teamTitle ->
                val active = selectedSide == idx
                val sideAccent = if (idx == 0) NeliPink else NeliWarmOrange
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) sideAccent.copy(alpha = 0.22f) else NeliSurfaceVariant)
                        .border(
                            width = 1.dp,
                            color = if (active) sideAccent else NeliBorder,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectSide(idx) }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = teamTitle,
                        color = if (active) NeliTextPrimary else NeliTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val activeSheet: TeamLineupSheet? = if (selectedSide == 0) summary?.homeLineup else summary?.awayLineup

        if (isLoading) {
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
                    CircularProgressIndicator(color = NeliPink, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    Text("Loading Starting XI line-up...", color = NeliTextSecondary, fontSize = 12.sp)
                }
            }
        } else if (activeSheet == null || activeSheet.starters.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NeliSurfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SportsSoccer,
                    contentDescription = "Line-up pending",
                    tint = NeliWarmOrange,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "Official Starting XI Pending",
                    color = NeliTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pitch line-ups appear automatically ~45 minutes before kickoff. Meanwhile, tap either Club Crest above to view full Squad & Players!",
                    color = NeliTextSecondary,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Formation: ${activeSheet.formation}",
                    color = if (selectedSide == 0) NeliPink else NeliWarmOrange,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Tap any player for Bio",
                    color = NeliTextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            FootballPitchFormationCanvas(
                lineup = activeSheet,
                accentColor = if (selectedSide == 0) NeliPink else NeliWarmOrange,
                onTapPlayer = { player -> onOpenPlayer(player, selectedSide) }
            )

            if (activeSheet.substitutes.isNotEmpty()) {
                Text(
                    text = "Substitutes (Tap for Player Profile)",
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeSheet.substitutes.take(10).forEach { sub ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(NeliSurfaceVariant)
                                .border(0.8.dp, NeliBorder.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                .clickable { onOpenPlayer(sub, selectedSide) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(if (selectedSide == 0) NeliPink.copy(alpha = 0.2f) else NeliWarmOrange.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = sub.jersey.ifBlank { "•" },
                                        color = if (selectedSide == 0) NeliPink else NeliWarmOrange,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = sub.name,
                                    color = NeliTextPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (sub.position.isNotBlank()) {
                                    Text(
                                        text = sub.position,
                                        color = NeliTextMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Open ${sub.name} profile",
                                    tint = NeliWarmOrange,
                                    modifier = Modifier.size(16.dp)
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
private fun FootballPitchFormationCanvas(
    lineup: TeamLineupSheet,
    accentColor: Color,
    onTapPlayer: (MatchPlayerLineupEntry) -> Unit
) {
    val rows: List<List<MatchPlayerLineupEntry>> = remember(lineup) {
        val counts = lineup.formation.split("-")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..6 }
        val rowSizes = if (counts.sum() == 10) listOf(1) + counts else listOf(1, 4, 3, 3)
        val players = lineup.starters.take(11)
        val grouped = mutableListOf<List<MatchPlayerLineupEntry>>()
        var cursor = 0
        rowSizes.forEach { sz ->
            if (cursor < players.size) {
                val end = (cursor + sz).coerceAtMost(players.size)
                grouped.add(players.subList(cursor, end))
                cursor = end
            }
        }
        if (cursor < players.size) {
            grouped.add(players.subList(cursor, players.size))
        }
        grouped.reversed()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(352.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0A2E1F))
            .border(1.2.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .testTag("football_pitch_lineup_canvas")
    ) {
        val pitchWidth = maxWidth

        Canvas(modifier = Modifier.fillMaxSize()) {
            val stripeCount = 8
            val stripeH = size.height / stripeCount
            for (s in 0 until stripeCount) {
                drawRect(
                    color = if (s % 2 == 0) Color(0xFF0C3B28) else Color(0xFF0A3221),
                    topLeft = Offset(0f, s * stripeH),
                    size = Size(size.width, stripeH)
                )
            }
            val lineColor = Color.White.copy(alpha = 0.24f)
            val stroke = Stroke(width = 2.2f)
            val pad = 16f
            drawRect(
                color = lineColor,
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2, size.height - pad * 2),
                style = stroke
            )
            drawLine(
                color = lineColor,
                start = Offset(pad, size.height / 2f),
                end = Offset(size.width - pad, size.height / 2f),
                strokeWidth = 2.2f
            )
            drawCircle(
                color = lineColor,
                radius = size.width * 0.14f,
                center = Offset(size.width / 2f, size.height / 2f),
                style = stroke
            )
            val penW = size.width * 0.56f
            val penH = size.height * 0.14f
            drawRect(
                color = lineColor,
                topLeft = Offset((size.width - penW) / 2f, pad),
                size = Size(penW, penH),
                style = stroke
            )
            drawRect(
                color = lineColor,
                topLeft = Offset((size.width - penW) / 2f, size.height - pad - penH),
                size = Size(penW, penH),
                style = stroke
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            rows.forEach { linePlayers ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    linePlayers.forEach { player ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width((pitchWidth / (linePlayers.size.coerceAtLeast(3) + 0.4f)).coerceAtMost(86.dp))
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onTapPlayer(player) }
                                .padding(vertical = 2.dp)
                                .testTag("pitch_player_${player.shortName}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (player.headshotUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = player.headshotUrl,
                                        contentDescription = player.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = player.jersey.ifBlank { player.position.take(2) },
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = player.shortName,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(NeliBlackBlueDeep.copy(alpha = 0.78f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchStatsAndInfoPanel(
    match: LiveMatchScheduleItem,
    summary: MatchDetailSummaryData?,
    isLoading: Boolean = false,
    isLiveNow: Boolean,
    isEnded: Boolean,
    onOpenEventPlayer: (String, String) -> Unit
) {
    val goalEvents = remember(summary) {
        summary?.keyEvents.orEmpty().filter { it.type.contains("Goal", ignoreCase = true) }
    }
    val cardEvents = remember(summary) {
        summary?.keyEvents.orEmpty().filter {
            it.type.contains("Card", ignoreCase = true)
        }
    }
    val otherEvents = remember(summary) {
        summary?.keyEvents.orEmpty().filterNot {
            it.type.contains("Goal", ignoreCase = true) || it.type.contains("Card", ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(NeliCardGradientBrush)
            .border(1.dp, NeliBorder, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section 1: Loading State when fetching match telemetry
        if (isLoading && summary == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliSurfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = NeliPink,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (isEnded) "Loading final match stats, goal scorers & cards..."
                    else "Loading live match analytics & timeline...",
                    color = NeliTextSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Section 2: Goal Scorers (Wafungaji)
        if (goalEvents.isNotEmpty()) {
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
                    text = "Goal Scorers (${goalEvents.size})",
                    color = NeliTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            goalEvents.forEach { ev ->
                MatchEventAnalyticsRow(
                    minute = ev.minute,
                    badge = "⚽",
                    playerName = ev.playerName,
                    teamName = ev.teamName,
                    accentColor = NeliAccentGreen,
                    onClick = { onOpenEventPlayer(ev.playerName, ev.teamName) }
                )
            }
        }

        // Section 3: Cards & Discipline (Kadi za Njano & Nyekundu)
        if (cardEvents.isNotEmpty()) {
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
                    text = "Cards & Discipline (${cardEvents.size})",
                    color = NeliTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            cardEvents.forEach { ev ->
                val isRed = ev.type.contains("Red", ignoreCase = true)
                MatchEventAnalyticsRow(
                    minute = ev.minute,
                    badge = if (isRed) "🟥" else "🟨",
                    playerName = ev.playerName,
                    teamName = ev.teamName,
                    accentColor = if (isRed) NeliLiveRed else NeliGold,
                    onClick = { onOpenEventPlayer(ev.playerName, ev.teamName) }
                )
            }
        }

        // Section 4: Visual Dual-Side Match Analytics Comparison Bars
        if (summary != null && summary.stats.isNotEmpty()) {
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
                        text = if (isEnded) "Full-Time Match Analytics" else "Live Match Analytics",
                        color = NeliTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = match.teamA,
                    color = NeliPink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = match.teamB,
                    color = NeliWarmOrange,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
            summary.stats.forEach { stat ->
                val homeNum = stat.homeValue.replace("%", "").trim().toFloatOrNull() ?: 0f
                val awayNum = stat.awayValue.replace("%", "").trim().toFloatOrNull() ?: 0f
                val total = (homeNum + awayNum).coerceAtLeast(0.001f)
                val homeRatio = if (homeNum == 0f && awayNum == 0f) 0.5f else (homeNum / total).coerceIn(0.06f, 0.94f)
                val awayRatio = (1f - homeRatio).coerceIn(0.06f, 0.94f)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NeliSurfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stat.homeValue, color = NeliPink, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        Text(stat.label, color = NeliTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(stat.awayValue, color = NeliWarmOrange, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(NeliSurfaceHighlight),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(homeRatio)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(NeliPink)
                        )
                        Box(
                            modifier = Modifier
                                .weight(awayRatio)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(NeliWarmOrange)
                        )
                    }
                }
            }
        } else if (!isLoading && goalEvents.isEmpty() && cardEvents.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NeliSurfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = if (isEnded) "Detailed box-score statistics are not published for this fixture yet. Final score & match info are shown below."
                    else "Live match stats, goal scorers & cards will populate here automatically once kickoff telemetry begins.",
                    color = NeliTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        // Section 5: Other Key Events (Subs / Highlights)
        if (otherEvents.isNotEmpty()) {
            Text(
                text = "Match Timeline",
                color = NeliTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold
            )
            otherEvents.take(8).forEach { ev ->
                MatchEventAnalyticsRow(
                    minute = ev.minute,
                    badge = "•",
                    playerName = ev.playerName,
                    teamName = ev.teamName,
                    accentColor = NeliWarmOrange,
                    onClick = { onOpenEventPlayer(ev.playerName, ev.teamName) }
                )
            }
        }

        // Section 6: Match Information
        Spacer(modifier = Modifier.height(2.dp))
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
                text = "Match Information",
                color = NeliTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        InfoKeyValueRow("League", match.leagueLabel.ifBlank { "Live Match" })
        InfoKeyValueRow("Kickoff (EAT)", "${match.date} • ${match.kickoffLabelEat}")
        InfoKeyValueRow(
            "Match Status",
            if (isEnded) "Full Time (Final Score)" else if (isLiveNow) "Live Now" else "Upcoming • Auto-Start Armed"
        )
        if (match.venue.isNotBlank()) {
            InfoKeyValueRow("Stadium", match.venue)
        }
        if (match.channelName.isNotBlank()) {
            InfoKeyValueRow("Broadcast Source", match.channelName)
        }
    }
}

@Composable
private fun MatchEventAnalyticsRow(
    minute: String,
    badge: String,
    playerName: String,
    teamName: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(NeliSurfaceVariant)
            .border(0.8.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .clickable(enabled = playerName.isNotBlank(), onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = minute,
            color = NeliGold,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.width(38.dp)
        )
        Text(
            text = badge,
            fontSize = 13.sp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(playerName, color = NeliTextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            if (teamName.isNotBlank()) {
                Text(teamName, color = NeliTextMuted, fontSize = 10.5.sp)
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open player bio",
            tint = accentColor,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun InfoKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = NeliTextMuted, fontSize = 12.sp)
        Text(
            text = value,
            color = NeliTextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CompactOtherMatchRow(
    item: LiveMatchScheduleItem,
    isLive: Boolean,
    isEnded: Boolean,
    scoreA: Int?,
    scoreB: Int?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(NeliSurface)
            .border(
                width = 1.dp,
                color = if (isLive) NeliPink.copy(alpha = 0.6f) else NeliBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            MatchTeamCrestBadge(name = item.teamA, logoUrl = item.teamALogo, sizeDp = 28)
            Text(
                text = item.teamA,
                color = NeliTextPrimary,
                fontSize = 12.sp,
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
                text = if (scoreA != null && scoreB != null) "$scoreA - $scoreB" else "VS",
                color = NeliTextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Black
            )
            Text(
                text = when {
                    isLive -> "LIVE"
                    isEnded -> "FT"
                    else -> item.time
                },
                color = when {
                    isLive -> NeliLiveRed
                    isEnded -> NeliTextMuted
                    else -> NeliWarmOrange
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = item.teamB,
                color = NeliTextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            MatchTeamCrestBadge(name = item.teamB, logoUrl = item.teamBLogo, sizeDp = 28)
        }
    }
}
