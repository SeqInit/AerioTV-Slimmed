package com.aeriotv.android.feature.player

import com.aeriotv.android.ui.theme.decorSecondary
import com.aeriotv.android.ui.theme.forText
import com.aeriotv.android.ui.scale.subtext
import com.aeriotv.android.ui.theme.textAccent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import com.aeriotv.android.ui.scale.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.aeriotv.android.ui.scale.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.FiberSmartRecord
import androidx.compose.material.icons.filled.Stop
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.aeriotv.android.core.data.EPGProgramme
import com.aeriotv.android.core.data.M3UChannel
import com.aeriotv.android.core.data.ProgramInfoTarget
import com.aeriotv.android.core.data.toInfoTarget
import com.aeriotv.android.feature.livetv.RecordProgramSheet
import com.aeriotv.android.ui.LocalIsDispatcharrAdmin
import com.aeriotv.android.ui.theme.LocalAppTheme
import com.aeriotv.android.ui.theme.TextPrimary
import com.aeriotv.android.ui.tv.tvFocusScale
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import com.aeriotv.android.core.ui.SkipIntervals
import com.aeriotv.android.core.ui.rememberSkipBackSeconds
import com.aeriotv.android.core.ui.rememberSkipForwardSeconds

/**
 * Player chrome overlay matching iOS canon (PlaybackChromeOverlay.swift).
 *
 *   X-close              ⋯-more  +-add
 *   ┌──────────────────────────────────────┐
 *   │ # · logo · Channel name                │
 *   │           Programme title              │
 *   │           Time range · duration        │
 *   └──────────────────────────────────────┘
 *                  ━━━━━━━━━━━━━━━━━━
 *           Programme title    N min remaining
 *
 * Fades in/out on screen tap; auto-hides after 4s of no interaction. While a
 * menu or sheet is open, the auto-hide pauses.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerChromeOverlay(
    channel: M3UChannel?,
    nowProgramme: EPGProgramme?,
    chromeVisible: Boolean,
    pillVisible: Boolean = chromeVisible,
    /** Remote hint strip pairs, resolved from the effective remote map and
     *  the player's current mode by the caller (RemoteControlHints
     *  .livePlayerStripHints). Empty = the strip is off or nothing applies;
     *  it renders as the LAST row of the bottom control block and fades with
     *  the chrome. TV only. */
    hintPairs: List<com.aeriotv.android.core.remote.RemoteHint> = emptyList(),
    /** "1080p · 59.94 fps" for the right edge of the band; null hides it. TV
     *  only, resolved by the caller from the player's current video format. */
    formatBadge: String? = null,
    /** "ExoPlayer · TS" for the LEFT edge of the band (Apple "AVPlayer ·
     *  Remux TS" parity); null hides it. Same surfaces as [formatBadge]. */
    pipelineLabel: String? = null,
    onClose: () -> Unit,
    onShowRecord: (ProgramInfoTarget) -> Unit,
    onShowStreamInfo: () -> Unit,
    onShowSwitchStream: () -> Unit,
    /** Show the dedicated Switch Stream control: the channel has a fallback
     *  stream. The Options menu row only needs [canSwitchStream]. */
    showSwitchStreamButton: Boolean = false,
    onShowSubtitles: () -> Unit,
    onShowAudioTracks: () -> Unit,
    onShowPlaybackSpeed: () -> Unit,
    videoScaleLabel: String,
    onCycleVideoScale: () -> Unit,
    /** Radio Mode from the options menu; null hides it (casting, VOD). */
    onRadioMode: (() -> Unit)? = null,
    onSetSleepMinutes: (Int) -> Unit,
    sleepRemainingMillis: Long?,
    onInteractingChange: (Boolean) -> Unit = {},
    /** "The user just did something": restarts the host's auto-hide countdown.
     *  Fired on every focus move and every activation inside the chrome. */
    onInteraction: () -> Unit = {},
    // Connection-issue Retry (2026-07-12): shown in the standard controls ONLY
    // while the stream is unavailable, so the remote has a focusable Retry
    // (the center error-card button can't take focus on TV). onRetry re-tunes.
    connectionIssue: Boolean = false,
    onRetry: () -> Unit = {},
    // Live Rewind (task #143). Null state = feature off or no buffer
    // session; the band falls back to the read-only EPG progress bar.
    timeshiftState: com.aeriotv.android.core.timeshift.TimeshiftController.State? = null,
    timeshiftPositionWallMs: Long = 0L,
    /** Live channel with Live Rewind available but the pref OFF: show a hint that
     *  pause/rewind needs it enabled, instead of just an empty transport area. */
    showLiveRewindHint: Boolean = false,
    isPlayerPaused: Boolean = false,
    onRewindTogglePause: () -> Unit = {},
    onRewindSeekWall: (Long) -> Unit = {},
    onGoLive: () -> Unit = {},
    // Task #148 milestone B (tvOS unified-player parity): catch-up
    // transport. catchupMode renders the SAME transport row with a
    // programme-domain timeline instead of the rewind band; the Skip
    // Intervals pills commit through onCatchupSeekTo.
    catchupMode: Boolean = false,
    catchupTitle: String = "",
    catchupPositionMs: Long = 0L,
    catchupDurationMs: Long = 0L,
    onCatchupSeekTo: (Long) -> Unit = {},
    // Shared D-pad scrub (task #148, tvOS parity). Preview position while
    // a scrub is in flight (host commits the single seek after the
    // presses stop); HUD flag renders the timeline alone while the
    // chrome is hidden.
    scrubPreviewWallMs: Long? = null,
    scrubHudVisible: Boolean = false,
    onScrubStep: (Int, Boolean) -> Unit = { _, _ -> },
    onScrubCommit: () -> Unit = {},
    /** App Behaviors > Player Info Card element toggles (live, no restart). */
    infoCardPrefs: PlayerInfoCardPrefs = PlayerInfoCardPrefs(),
    /** Keep Recent Channels Live: channels kept live, for the Options menu's
     *  Kept Live section (the fullscreen stand-in for the nav-bar card). */
    keptLive: List<com.aeriotv.android.core.timeshift.TimeshiftController.RetainedChannel> = emptyList(),
    onKeptTune: (String) -> Unit = {},
    onKeptStop: (String) -> Unit = {},
    onKeptStopAll: () -> Unit = {},
) {
    var moreOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }


    // Tell the host the chrome is "busy" (Options menu or Sleep sheet open) so
    // its auto-hide timer pauses while the user is interacting. tvOS keeps the
    // panel up as long as it is open.
    LaunchedEffect(moreOpen, sleepOpen) { onInteractingChange(moreOpen || sleepOpen) }

    // Initial focus target when chrome appears -- the leftmost "Options"
    // pill on the bottom row. Without this, focus stays on PlayerScreen's
    // tap-target Box (which has clickable from gesture handling), so D-pad
    // presses don't traverse to the pills. Fired by the LaunchedEffect
    // below whenever chromeVisible flips to true.
    val optionsFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val retryFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val pauseFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(chromeVisible, connectionIssue) {
        if (chromeVisible) {
            kotlinx.coroutines.delay(100)
            // During a connection issue the Retry pill is the primary action,
            // so land focus there; otherwise the center Pause pill (Logan
            // 2026-09-11). The TV row always renders Pause (Rewind / Forward
            // grey out without a rolling buffer, they never vanish), so Pause
            // is the target whether or not Live Rewind is buffering: gating it
            // on the buffer sent every reveal with Live Rewind off to Options.
            runCatching {
                when {
                    connectionIssue -> retryFocus.requestFocus()
                    else-> pauseFocus.requestFocus()
                }
            }
        }
    }

    // Recording is Dispatcharr-only (server-side scheduling), so gate the
    // Record pill + the Options menu's Record row on it. recordCurrent
    // builds a target from live EPG, falling back to a generic 60-minute
    // window when EPG isn't loaded (Dispatcharr playlists often lack it).
    // iOS parity: a live channel can always be recorded; a non-admin
    // Dispatcharr account is coerced to a local device recording inside
    // RecordProgramSheet. Keep the dispatcharrChannelId gate so M3U/Xtream
    // channels (no recordable id) still hide the pill.
    // Profiles: Record needs dvr_access == manage for the active user.
    val canRecord = channel?.dispatcharrChannelId != null &&
        com.aeriotv.android.ui.LocalDvrAccess.current == "manage"
    // Switch Stream routes through Capability.CanSwitchStream
    // (LocalIsDispatcharrAdmin), which resolves to admin TODAY because
    // POST /proxy/ts/change_stream is still IsAdmin server-side. If Dispatcharr
    // ever moves stream switching to a per-user permission, only
    // deriveCapabilities changes and this gate follows. Paired with the
    // per-channel int PK so the option stays hidden for XC / M3U playlists,
    // which have no streams list to switch between.
    val canSwitchStream =
        LocalIsDispatcharrAdmin.current && channel?.dispatcharrChannelId != null
    val recordCurrent: () -> Unit = {
        liveRecordTarget(channel, nowProgramme)?.let(onShowRecord)
    }

    // Phase 170: one outer Box at root so both AnimatedVisibilities live
    // in the same BoxScope (Modifier.align works) AND so neither one
    // intercepts focus / hit-testing from siblings. Each
    // AnimatedVisibility sizes itself to its content (the info-pill
    // AnimatedVisibility uses wrapContentSize so it doesn't overlap the
    // chrome's top button row).
    Box(modifier = Modifier.fillMaxSize()) {
    AnimatedVisibility(
        visible = chromeVisible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top gradient scrim so the channel card stays legible over
            // bright video. The bottom gradient is gone: the whole bottom
            // control block now sits on ONE flat black 55 percent band (below),
            // so there is a single background rather than a gradient with a
            // band inside it (Logan 2026-09-11).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
                        ),
                    ),
            )

        // Android TV (tvOS parity): a centered row of action pills at the
        // bottom -- Record | Rewind | Pause | Forward | Options.
        // With Live Rewind
        // buffering, a read-only timeline rides above the row and the
        // transport joins the SAME focus row as pills (identical focus
        // visuals; Options keeps initial focus, LEFT reaches transport).
        val tvRewind = timeshiftState?.buffering == true && !catchupMode
        // Task #148 milestone B: catch-up shares the rewind transport row.
        val tvTransport = tvRewind || catchupMode
        // Anchor skips on wall-clock "now" when live: the head in the
        // composed state can lag several seconds (or worse if a
        // recomposition was starved), and System.currentTimeMillis()
        // tracks the true live edge by definition while the tee runs.
        val tvCurrentWall = if (timeshiftState?.timeshifting == true) {
            timeshiftPositionWallMs
        } else {
            System.currentTimeMillis()
        }
        // ONE continuous band behind the ENTIRE bottom control block:
        // timeline / scrubber row, the remaining-time and LIVE labels, the
        // control pill row and the hint strip. Flush with the bottom edge,
        // starting 12 dp above the topmost element, fading with the chrome
        // (it is inside this AnimatedVisibility).
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(PLAYER_CHROME_BAND)
                .navigationBarsPadding()
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        if (tvTransport) {
            if (catchupMode) {
                TvCatchupTimeline(
                    positionMs = catchupPositionMs,
                    durationMs = catchupDurationMs,
                    title = catchupTitle.ifBlank { nowProgramme?.title.orEmpty() },
                    previewMs = scrubPreviewWallMs,
                    focusable = true,
                    onScrubStep = onScrubStep,
                    onScrubCommit = onScrubCommit,
                )
            } else {
                timeshiftState?.let { ts ->
                    TvRewindTimeline(
                        state = ts,
                        positionWallMs = timeshiftPositionWallMs,
                        programme = nowProgramme,
                        previewWallMs = scrubPreviewWallMs,
                        focusable = true,
                        onScrubStep = onScrubStep,
                        onScrubCommit = onScrubCommit,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        // tvOS modern player chrome (Logan 2026-09-11): each control is an
        // icon-only frosted circle and only the FOCUSED one names itself,
        // in a fixed-height caption slot under the row so nothing jumps as
        // focus moves. Order is Record, Rewind, Pause, Forward, Options
        // with Pause anchored on the SCREEN center, so the center
        // never shifts when a side control's presence changes (Record is
        // hidden on non-Dispatcharr playlists and during a catch-up
        // replay, Go Live only exists while the buffer is scrubbed back).
        // Slots are placed left to right, so geometric D-pad traversal
        // still walks them in reading order.
        // Rewind / Forward need a rolling buffer (or a catch-up replay).
        // Without one they stay in the row, greyed and inert, and say why
        // when focused, rather than vanishing and reflowing the row.
        val seekEnabled = tvTransport
        val seekDisabledCaption = "Enable Live Rewind in Settings"
        val centerPill: @Composable () -> Unit = {
            PlayerControlCircle(
                icon = if (isPlayerPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                title = if (isPlayerPaused) "Play" else "Pause",
                onClick = onRewindTogglePause,
                modifier = Modifier.focusRequester(pauseFocus),
                onInteraction = onInteraction,
            )
        }
        val leftPills: @Composable () -> Unit = {
            // Connection-issue Retry leads the row and auto-focuses (see
            // the focus LaunchedEffect) so the remote has a reachable
            // re-tune while "Channel Unavailable" is showing.
            if (connectionIssue) {
                PlayerControlCircle(
                    icon = Icons.Filled.Refresh,
                    title = "Retry",
                    onClick = onRetry,
                        modifier = Modifier.focusRequester(retryFocus),
                    onInteraction = onInteraction,
                )
            }
            // Task #148 milestone B: an archive replay can't be recorded
            // (tvOS parity: catch-up gates it).
            if (canRecord && !catchupMode) {
                PlayerControlCircle(
                    icon = Icons.Filled.FiberManualRecord,
                    title = "Record",
                    iconTint = Color(0xFFFF4757),
                    onClick = { recordCurrent() },
                    onInteraction = onInteraction,
                    )
            }
            // Skip Intervals setting (read live so a change re-renders).
            val backSeconds = rememberSkipBackSeconds()
            PlayerControlCircle(
                icon = SkipIntervals.backIcon(backSeconds),
                title = "Rewind",
                contentDescription = SkipIntervals.backLabel(backSeconds),
                enabled = seekEnabled,
                disabledCaption = seekDisabledCaption,
                onClick = {
                    if (catchupMode) onCatchupSeekTo(catchupPositionMs - backSeconds * 1_000L)
                    else onRewindSeekWall(tvCurrentWall - backSeconds * 1_000L)
                },
                onInteraction = onInteraction,
            )
        }
        val rightPills: @Composable () -> Unit = {
            val forwardSeconds = rememberSkipForwardSeconds()
            PlayerControlCircle(
                icon = SkipIntervals.forwardIcon(forwardSeconds),
                title = "Forward",
                contentDescription = SkipIntervals.forwardLabel(forwardSeconds),
                enabled = seekEnabled,
                disabledCaption = seekDisabledCaption,
                onClick = {
                    if (catchupMode) onCatchupSeekTo(catchupPositionMs + forwardSeconds * 1_000L)
                    else onRewindSeekWall(tvCurrentWall + forwardSeconds * 1_000L)
                },
                onInteraction = onInteraction,
            )
            if (tvTransport && !catchupMode && timeshiftState?.timeshifting == true) {
                PlayerControlCircle(
                    icon = Icons.Filled.PlayArrow,
                    title = "Go Live",
                    onClick = onGoLive,
                        onInteraction = onInteraction,
                    )
            }
            // Switch Stream gets its own control beside Options: it used to
            // live only inside the Options menu (OK, over to Options, open,
            // scroll), too deep for something reached for whenever a
            // channel's stream stalls. Only on channels with a fallback
            // stream; the menu row stays for every switchable channel.
            if (canSwitchStream && showSwitchStreamButton) {
                PlayerControlCircle(
                    icon = Icons.Outlined.SwapHoriz,
                    title = "Switch Stream",
                    onClick = onShowSwitchStream,
                    onInteraction = onInteraction,
                )
            }
            Box {
                PlayerControlCircle(
                    icon = Icons.Filled.Tune,
                    title = "Options",
                    onClick = { moreOpen = true },
                        modifier = Modifier.focusRequester(optionsFocus),
                    onInteraction = onInteraction,
                )
                PlayerMoreMenu(
                    expanded = moreOpen,
                    onDismiss = { moreOpen = false },
                    canRecord = canRecord,
                    sleepActive = sleepRemainingMillis != null,
                    scaleLabel = videoScaleLabel,
                    onCycleScale = onCycleVideoScale,
                    onSubtitles = {
                        moreOpen = false
                        onShowSubtitles()
                    },
                    onAudioTracks = {
                        moreOpen = false
                        onShowAudioTracks()
                    },
                    onPlaybackSpeed = {
                        moreOpen = false
                        onShowPlaybackSpeed()
                    },
                    onRecord = {
                        moreOpen = false
                        recordCurrent()
                    },
                    onSleepTimer = {
                        moreOpen = false
                        sleepOpen = true
                    },
                    onStreamInfo = {
                        moreOpen = false
                        onShowStreamInfo()
                    },
                    canSwitchStream = canSwitchStream,
                    onSwitchStream = {
                        moreOpen = false
                        onShowSwitchStream()
                    },
                    onRadioMode = onRadioMode?.let { r -> { moreOpen = false; r() } },
                    keptLive = keptLive,
                    onKeptTune = { id ->
                        moreOpen = false
                        onKeptTune(id)
                    },
                    onKeptStop = { id ->
                        // Close with the last row so the menu never sits
                        // on an empty section.
                        if (keptLive.size <= 1) moreOpen = false
                        onKeptStop(id)
                    },
                    onKeptStopAll = {
                        moreOpen = false
                        onKeptStopAll()
                    },
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            CenterAnchoredPillRow(
                modifier = Modifier.fillMaxWidth().focusGroup(),
                gap = 9.dp,
                left = leftPills,
                center = centerPill,
                right = rightPills,
            )
            // Resolution / frame rate readout at the RIGHT edge of the
            // band, vertically centered on the control row. Plain Text in
            // a frosted capsule: not focusable, and it sits in the row's
            // own empty right margin so nothing moves.
            // Pipeline readout at the LEFT edge, mirroring the badge.
            if (pipelineLabel != null) {
                PlayerFormatBadge(
                    text = pipelineLabel,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = TV_TIMELINE_INSET),
                )
            }
            if (formatBadge != null) {
                PlayerFormatBadge(
                    text = formatBadge,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        // Right edge flush with the timeline track, which
                        // TvRewindTimeline / TvCatchupTimeline inset by
                        // 56 dp (Logan 2026-09-11: a flat 20 dp sat too
                        // far right).
                        .padding(end = TV_TIMELINE_INSET),
                )
            }
        }
        // Room for the per-control captions, which each circle draws
        // BELOW itself without taking layout height (see
        // PlayerControlCircle), so the hint strip never moves.
        Spacer(Modifier.height(16.dp))
        // Remote hint strip: the LAST row of the block, on the same band.
        // Plain Text, so it can never take focus, and it adds height under
        // the controls rather than displacing them.
        if (hintPairs.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            com.aeriotv.android.ui.tv.TvRemoteHintStrip(
                hints = hintPairs,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        } else {
            Spacer(Modifier.height(24.dp))
        }
        }
        }
    }

    // Top-left channel info card. On TV it's the primary "what am I watching"
    // surface, shown whenever chrome OR the launch hint is up. On phone the
    // card lives inline in the top bar above, so this standalone copy only
    // covers the brief launch hint while the full chrome is hidden.
    // Compact phone widths drop the inline top-bar card (see the top bar), so
    // with the controls up the card shows here, under the top bar, instead.
    // Apple parity and the Settings help text: the card always appears with
    // the player controls, whatever Pop Up Info Card on Channel Change says
    // (device pass cc2c37c7: portrait tap showed controls with no card).
    AnimatedVisibility(
        visible = (pillVisible),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier
            .align(Alignment.TopStart)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(
                top = 24.dp,
                start = 28.dp,
            ),
    ) {
        channel?.let {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoCard(
                    channel = it,
                    programme = nowProgramme,
                    sleepRemainingMillis = sleepRemainingMillis,
                    infoCardPrefs = infoCardPrefs,
                )
                // The gesture hints used to be a stack of capsule chips here,
                // under the info card. They are now ONE centered strip at the
                // bottom of the control block (Logan 2026-09-11), so the top
                // left corner carries the channel card alone.
            }
        }
    }

    // Scrub HUD (tvOS DpadScrubHUD parity): the timeline alone over the
    // bottom scrim while a chrome-hidden D-pad scrub is in flight, so
    // the user watches the preview sweep without the pill row sliding
    // in. Mutually exclusive with the full chrome above.
    AnimatedVisibility(
        visible = scrubHudVisible && !chromeVisible && (timeshiftState?.buffering == true || catchupMode),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)),
                    ),
                )
                .padding(top = 28.dp, bottom = 32.dp),
        ) {
            if (catchupMode) {
                TvCatchupTimeline(
                    positionMs = catchupPositionMs,
                    durationMs = catchupDurationMs,
                    title = catchupTitle.ifBlank { nowProgramme?.title.orEmpty() },
                    previewMs = scrubPreviewWallMs,
                )
            } else {
                timeshiftState?.let { ts ->
                    TvRewindTimeline(
                        state = ts,
                        positionWallMs = timeshiftPositionWallMs,
                        programme = nowProgramme,
                        previewWallMs = scrubPreviewWallMs,
                    )
                }
            }
        }
    }

    // Dim the video (and the rest of the chrome) behind the Options menu so the
    // panel reads clearly over bright content. tvOS dims the player while its
    // Options panel is open; the menu popup renders above this scrim.
    if (moreOpen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f)),
        )
    }
    }  // close the outer Box added in Phase 170

    if (sleepOpen) {
        SleepTimerSheet(
            current = sleepRemainingMillis,
            onSelect = { minutes ->
                sleepOpen = false
                onSetSleepMinutes(minutes)
            },
            onDismiss = { sleepOpen = false },
        )
    }
}

/**
 * tvOS-style action pill: a rounded capsule with a leading icon + label and
 * a clear D-pad focus treatment (brighter fill + white border + grow).
 * Mirrors PlaybackBottomChrome_tvOS's Options / Record pills.
 */
/**
 * Three-slot control row: [center] is placed at the SCREEN center, [left] ends
 * [gap] before it and [right] starts [gap] after it. Unlike a single Row with
 * an even arrangement, the center pill does not move when a side pill changes
 * width or disappears (Logan 2026-09-11). Slots are placed in reading order,
 * so geometric D-pad traversal still walks left to right.
 */
@Composable
private fun CenterAnchoredPillRow(
    gap: androidx.compose.ui.unit.Dp,
    left: @Composable () -> Unit,
    center: @Composable () -> Unit,
    right: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.ui.layout.Layout(
        modifier = modifier,
        content = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
                content = { left() },
            )
            Row(verticalAlignment = Alignment.CenterVertically, content = { center() })
            Row(
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
                content = { right() },
            )
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val leftP = measurables[0].measure(loose)
        val centerP = measurables[1].measure(loose)
        val rightP = measurables[2].measure(loose)
        val width = constraints.maxWidth
        val height = maxOf(leftP.height, centerP.height, rightP.height)
        val gapPx = gap.roundToPx()
        val centerX = (width - centerP.width) / 2
        layout(width, height) {
            leftP.placeRelative(centerX - gapPx - leftP.width, (height - leftP.height) / 2)
            centerP.placeRelative(centerX, (height - centerP.height) / 2)
            rightP.placeRelative(centerX + centerP.width + gapPx, (height - rightP.height) / 2)
        }
    }
}

/** Horizontal inset of the TV timeline track; the format badge lines its right
 *  edge up with it. */
private val TV_TIMELINE_INSET = 56.dp

/** Frosted capsule carrying the video format readout ("1080p · 59.94 fps").
 *  [fontSize] defaults to the TV size; the touch chrome passes its own
 *  (tablet larger than phone landscape, as Apple scales iPad and iPhone). */
@Composable
private fun PlayerFormatBadge(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 9.sp,
) {
    Text(
        text = text,
        fontSize = fontSize.subtext(),
        lineHeight = (fontSize * 11f / 9f).subtext(),
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun PlayerControlCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = Color.White,
    /** Spoken label when the title does not say what the control does. */
    contentDescription: String? = null,
    /** False = greyed and inert, but still focusable so the caption can say
     *  why (Logan 2026-09-11: Rewind / Forward with Live Rewind off). */
    enabled: Boolean = true,
    /** Caption shown instead of [title] while disabled. */
    disabledCaption: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    // tvOS modern chrome: a frosted white 14 percent circle that fills white
    // with a dark glyph when focused. 30 dp with a 14 dp icon, the same metrics
    // as the media page hero buttons.
    val contentColor = when {
        focused -> Color.Black
        enabled -> Color.White
        else -> Color.White.copy(alpha = 0.4f)
    }
    // The cell IS the 30 dp circle. Its caption is drawn below it as an
    // OVERLAY (Logan 2026-09-11): centered on this circle, measured with an
    // unbounded width so a long caption ("Enable Live Rewind in Settings")
    // stays one line and simply extends over its neighbors' empty caption
    // space, and never affecting this cell's width or the row's layout. Only
    // the focused control draws one, and tvFocusScale's zIndex bump means the
    // focused cell (and its caption) paints above its siblings.
    Box(modifier = modifier.size(30.dp)) {
        Box(
            modifier = Modifier
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) com.aeriotv.android.ui.tv.TvFocusTrace.focus("player:$title")
                    else com.aeriotv.android.ui.tv.TvFocusTrace.blurred("player:$title")
                }
                .tvFocusScale(focused, focusedScale = 1.04f)
                .fillMaxSize()
                .clip(CircleShape)
                .background(if (focused) Color.White else Color.White.copy(alpha = 0.14f))
                .clickable(interactionSource = interaction, indication = null) {
                    if (enabled) onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription ?: title,
                tint = when {
                    focused -> Color.Black
                    iconTint != Color.White -> if (enabled) iconTint else iconTint.copy(alpha = 0.4f)
                    else -> contentColor
                },
                modifier = Modifier.size(14.dp),
            )
        }
        if (focused) {
            Text(
                text = if (enabled) title else (disabledCaption ?: title),
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 34.dp)
                    .wrapContentWidth(Alignment.CenterHorizontally, unbounded = true),
            )
        }
    }
}

@Composable
private fun PlayerMoreMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    canRecord: Boolean,
    sleepActive: Boolean,
    scaleLabel: String,
    onCycleScale: () -> Unit,
    onSubtitles: () -> Unit,
    onAudioTracks: () -> Unit,
    onPlaybackSpeed: () -> Unit,
    onRecord: () -> Unit,
    onSleepTimer: () -> Unit,
    onStreamInfo: () -> Unit,
    canSwitchStream: Boolean,
    onSwitchStream: () -> Unit,
    /** Radio Mode (null = hidden, e.g. while casting). */
    onRadioMode: (() -> Unit)? = null,
    keptLive: List<com.aeriotv.android.core.timeshift.TimeshiftController.RetainedChannel> = emptyList(),
    onKeptTune: (String) -> Unit = {},
    onKeptStop: (String) -> Unit = {},
    onKeptStopAll: () -> Unit = {},
) {
    // Each row uses a leading icon for scannability, mirroring iOS's
    // SwiftUI `Label(text, systemImage:)` pattern in PlayerView.swift
    // line 2098+. Material 3 DropdownMenuItem natively supports the
    // leadingIcon slot, so the visual treatment lines up without a
    // custom row wrapper.
    // Player chrome floats over video: force the Options menu to the active
    // theme's DARK rendition so it stays dark in Light / System-light mode too.
    // Byte-identical in dark mode (surface/onSurface/surfaceVariant/primary
    // already equal the dark scheme there); in light mode this prevents a white
    // menu with dark-on-dark text.
    val moreMenuTheme = LocalAppTheme.current
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = moreMenuTheme.accentPrimary,
            surface = com.aeriotv.android.ui.theme.darkCardBackground(
                moreMenuTheme, com.aeriotv.android.ui.theme.LocalTrueBlack.current,
            ),
            onSurface = TextPrimary,
            surfaceVariant = com.aeriotv.android.ui.theme.darkCardBackground(
                moreMenuTheme, com.aeriotv.android.ui.theme.LocalTrueBlack.current,
            ),
        ),
    ) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // #10 tvOS hint C: the Options panel advertises how to dismiss it.
        // Non-interactive header (D-pad focus skips it and lands on the first
        // row); Back closes the dropdown, which the "‹" chevron represents.
        Text(
            text = "Press ‹ to close",
            fontSize = 12.sp.subtext(),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f).forText(),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.ClosedCaption,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = { Text("Subtitles") },
            onClick = onSubtitles,
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = { Text("Audio Track") },
            onClick = onAudioTracks,
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = { Text("Playback Speed") },
            onClick = onPlaybackSpeed,
        )
        // Video Scale: cycle Fit <-> Fill. Stays open so repeated presses
        // cycle; the label reflects the current mode.
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.AspectRatio,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = { Text("Video Scale: $scaleLabel") },
            onClick = onCycleScale,
        )
        if (canRecord) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.FiberManualRecord,
                        contentDescription = null,
                        tint = Color(0xFFFF4757),
                    )
                },
                text = { Text("Record Current Program") },
                onClick = onRecord,
            )
        }
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = if (sleepActive)
                        Icons.Filled.Bedtime
                    else
                        Icons.Outlined.Bedtime,
                    contentDescription = null,
                    tint = if (sleepActive)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(if (sleepActive) "Sleep Timer (active)" else "Sleep Timer")
            },
            onClick = onSleepTimer,
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = { Text("Stream Info") },
            onClick = onStreamInfo,
        )
        if (canSwitchStream) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                },
                text = { Text("Switch Stream") },
                onClick = onSwitchStream,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        if (onRadioMode != null) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Radio,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                },
                text = { Text("Radio Mode") },
                onClick = onRadioMode,
            )
        }
        // Keep Recent Channels Live: the same rows as the nav-bar card, which
        // is not shown over the fullscreen player. Name tunes (adopting the
        // kept stream), Stop releases it.
        if (keptLive.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Text(
                text = "Kept Live",
                fontSize = 12.sp.subtext(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f).forText(),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            )
            keptLive.asReversed().forEach { ch ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DropdownMenuItem(
                        leadingIcon = {
                            if (!ch.logoUrl.isNullOrBlank()) {
                                coil3.compose.AsyncImage(
                                    model = ch.logoUrl,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.FiberSmartRecord,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        },
                        text = {
                            Text(
                                "Keeping ${ch.channelName} live",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        onClick = { onKeptTune(ch.channelId) },
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 280.dp),
                    )
                    DropdownMenuItem(
                        text = { Text("Stop", color = MaterialTheme.colorScheme.primary) },
                        onClick = { onKeptStop(ch.channelId) },
                        modifier = Modifier.width(88.dp),
                    )
                }
            }
            if (keptLive.size > 1) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    text = { Text("Stop All", color = MaterialTheme.colorScheme.primary) },
                    onClick = onKeptStopAll,
                )
            }
        }
    }
    }
}

/**
 * App Behaviors > Player Info Card: which elements the in-player program info
 * card draws. Applies to THIS card only (not the guide, channel list, mini
 * player, notifications or cast UI). Defaults are all-on, so any caller that
 * does not pass prefs keeps the original card.
 */
data class PlayerInfoCardPrefs(
    val showChannelLogo: Boolean = true,
    val showChannelName: Boolean = true,
    val showProgramName: Boolean = true,
    val showProgramTime: Boolean = true,
    val showProgramSubtitle: Boolean = true,
    val showProgramDescription: Boolean = true,
)

@Composable
private fun InfoCard(
    channel: M3UChannel,
    programme: EPGProgramme?,
    sleepRemainingMillis: Long?,
    infoCardPrefs: PlayerInfoCardPrefs = PlayerInfoCardPrefs(),
) {
    // Nothing enabled that has data to show: draw no card at all rather than
    // an empty pill (the sleep badge alone still earns the card).
    val subtitleText = programme?.subTitle?.takeIf { it.isNotBlank() }
    val descriptionText = programme?.description?.takeIf { it.isNotBlank() }
    val anyText = (infoCardPrefs.showChannelName) ||
        (infoCardPrefs.showProgramName && programme != null) ||
        (infoCardPrefs.showProgramTime && programme != null) ||
        (infoCardPrefs.showProgramSubtitle && subtitleText != null) ||
        (infoCardPrefs.showProgramDescription && descriptionText != null)
    if (!anyText && !infoCardPrefs.showChannelLogo && sleepRemainingMillis == null) return
    // tvOS-parity info pill (Archie 2026-05-28 reference shot).
    // Layout:
    //   [ LOGO ]  <number> <name>                       [SLEEP]
    //             <programme title>
    //             <time range>  ·  <duration>
    //
    // The logo sits on the left; channel number is inline with the channel
    // name on the first line (not a separate column). All three text rows
    // are white -- programme name doesn't use the accent tint that the
    // earlier Android pass added.
    Surface(
        color = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(INFO_CARD_CORNER),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (infoCardPrefs.showChannelLogo) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    // Reads the info card's OWN radius, never a copy of it.
                    .clip(com.aeriotv.android.core.ui.artworkTileShape(INFO_CARD_CORNER, model = channel.tvgLogo))
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                if (channel.tvgLogo.isNotBlank()) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    // Phase 174: force Coil to decode at the source's
                    // original resolution + let GPU filtering scale it
                    // down to the 40dp display target. Coil's default
                    // Precision.AUTOMATIC samples to the View's pixel
                    // bounds (44dp box = ~88px on the Streamer at
                    // density 2.0), which makes a 256x256 logo bitmap
                    // collapse to ~80x80 with noticeable softness. With
                    // Size.ORIGINAL the bitmap arrives in memory at
                    // native resolution and the GPU does the bilinear
                    // downscale -- visibly sharper at the cost of a
                    // few KB extra RAM per cached logo (fine for a
                    // single chrome pill at a time).
                    AsyncImage(
                        model = ImageRequest.Builder(ctx)
                            .data(channel.tvgLogo)
                            .size(Size.ORIGINAL)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                } else {
                    Text(
                        text = channel.name.take(2).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.textAccent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (anyText) Spacer(Modifier.width(12.dp))
            }
            if (anyText) {
            Column(
                // Cap the column at a sane width so the pill stays compact
                // (tvOS reference proportions). Without this cap, weight(1f)
                // -> Column would stretch the entire pill to fit any width
                // Compose hands it from the parent.
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                if (infoCardPrefs.showChannelName) {
                    val nameLine = channel.channelNumber?.let { "$it  ${channel.name}" }
                        ?: channel.name
                    Text(
                        text = nameLine,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                if (programme != null) {
                    if (infoCardPrefs.showProgramName) {
                        Text(
                            text = programme.title,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                    if (infoCardPrefs.showProgramSubtitle && subtitleText != null) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                        )
                    }
                    if (infoCardPrefs.showProgramTime) {
                        val timeRange = formatTimeRange(programme)
                        val duration = formatDuration(programme.endMillis - programme.startMillis)
                        Text(
                            text = "$timeRange  ·  $duration",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    if (infoCardPrefs.showProgramDescription && descriptionText != null) {
                        Text(
                            text = descriptionText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            }
            sleepRemainingMillis?.let { remaining ->
                val mins = (remaining / 60_000L).coerceAtLeast(0L)
                Spacer(Modifier.width(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        text = "💤 ${mins}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * Android TV Live Rewind timeline. Read-only display by default; when
 * `focusable` (chrome visible) it is a D-pad focus target: UP from the
 * pill row lands here, LEFT/RIGHT step the shared scrub preview
 * (`onScrubStep`; a held edge accelerates via native key repeats), OK
 * commits the pending scrub immediately, DOWN falls back to the pill
 * row through normal traversal, UP is swallowed (channel-zap declines
 * while the bottom chrome is up anyway). While a preview is in flight
 * `previewWallMs` replaces the playhead so the user watches the thumb
 * sweep BEFORE the single seek commits - every seek is a whole buffer
 * re-open, so previewing per press and committing once is the only
 * smooth model (tvOS `.timeline` focus-target parity).
 */
/** Task #148 milestone B: the catch-up twin of [TvRewindTimeline]. Same
 *  focus/key/scrub behavior, but the domain is PROGRAMME-relative
 *  [0, durationMs] (tvOS CatchupTimelineBand parity): title on the left,
 *  position / duration clock on the right. */
@Composable
private fun TvCatchupTimeline(
    positionMs: Long,
    durationMs: Long,
    title: String,
    previewMs: Long? = null,
    focusable: Boolean = false,
    onScrubStep: (Int, Boolean) -> Unit = { _, _ -> },
    onScrubCommit: () -> Unit = {},
) {
    val dur = durationMs.coerceAtLeast(1L)
    val current = (previewMs ?: positionMs).coerceIn(0L, dur)
    val fraction = (current.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    var focused by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableStateOf(0f) }
    val focusModifier = if (focusable) {
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!focused) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                    -> {
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) {
                            val dir = if (native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) -1 else +1
                            onScrubStep(dir, native.repeatCount > 0)
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER,
                    -> {
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) onScrubCommit()
                        true
                    }
                    // Dead-end above the timeline (tvOS: UP is swallowed).
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> true
                    // DOWN falls through -> focus traversal to the pills.
                    else -> false
                }
            }
            .focusable()
    } else {
        Modifier
    }
    fun clock(ms: Long): String {
        val totalSecs = (ms / 1000).coerceAtLeast(0)
        val h = totalSecs / 3600
        val m = (totalSecs % 3600) / 60
        val s = totalSecs % 60
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s)
        else String.format("%d:%02d", m, s)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TV_TIMELINE_INSET)
            .then(focusModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { trackWidthPx = it.width.toFloat() },
            contentAlignment = Alignment.CenterStart,
        ) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (focused) 7.dp else 5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = if (focused) 0.3f else 0.18f),
                drawStopIndicator = {},
            )
            if (focused) {
                val thumbX = with(LocalDensity.current) {
                    (trackWidthPx * fraction).toDp() - 8.dp
                }
                Box(
                    modifier = Modifier
                        .padding(start = thumbX.coerceAtLeast(0.dp))
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "${clock(current)} / ${clock(dur)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun TvRewindTimeline(
    state: com.aeriotv.android.core.timeshift.TimeshiftController.State,
    positionWallMs: Long,
    programme: EPGProgramme?,
    previewWallMs: Long? = null,
    focusable: Boolean = false,
    onScrubStep: (Int, Boolean) -> Unit = { _, _ -> },
    onScrubCommit: () -> Unit = {},
) {
    val head = maxOf(state.headWallMs, state.tailWallMs + 1)
    val tail = state.tailWallMs
    val span = (head - tail).coerceAtLeast(1)
    val current = (previewWallMs ?: if (state.timeshifting) positionWallMs else head)
        .coerceIn(tail, head)
    val fraction = ((current - tail).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    val behindMs = head - current
    // The behind-live label must track the PREVIEW during a scrub, even
    // before the first commit flips `timeshifting`.
    val showBehind = (previewWallMs != null || state.timeshifting) && behindMs > 5_000
    var focused by remember { mutableStateOf(false) }
    var trackWidthPx by remember { mutableStateOf(0f) }
    val focusModifier = if (focusable) {
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!focused) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                    -> {
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) {
                            val dir = if (native.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) -1 else +1
                            onScrubStep(dir, native.repeatCount > 0)
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER,
                    -> {
                        if (native.action == android.view.KeyEvent.ACTION_DOWN) onScrubCommit()
                        true
                    }
                    // Dead-end above the timeline; also keeps the press
                    // from leaking anywhere surprising.
                    android.view.KeyEvent.KEYCODE_DPAD_UP -> true
                    // DOWN falls through -> focus traversal to the pills.
                    else -> false
                }
            }
            .focusable()
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TV_TIMELINE_INSET)
            .then(focusModifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { trackWidthPx = it.width.toFloat() },
            contentAlignment = Alignment.CenterStart,
        ) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (focused) 7.dp else 5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = if (focused) 0.3f else 0.18f),
                drawStopIndicator = {},
            )
            if (focused) {
                val thumbX = with(LocalDensity.current) {
                    (trackWidthPx * fraction).toDp() - 8.dp
                }
                Box(
                    modifier = Modifier
                        .padding(start = thumbX.coerceAtLeast(0.dp))
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            programme?.let { prog ->
                val remMin = ((prog.endMillis - current).coerceAtLeast(0) / 60_000).toInt()
                Text(
                    text = if (remMin >= 60) {
                        "${remMin / 60} h ${remMin % 60} min remaining"
                    } else {
                        "$remMin min remaining"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = if (showBehind) {
                    val totalSec = behindMs / 1000
                    String.format("-%d:%02d", totalSec / 60, totalSec % 60)
                } else {
                    "LIVE"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (showBehind) {
                    Color.White.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.textAccent
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerSheet(
    current: Long?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    com.aeriotv.android.ui.FormFactorModal(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text(
                text = "Sleep Timer",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            SLEEP_OPTIONS.forEach { mins ->
                val label = if (mins == 0) "Off" else "$mins minutes"
                val isActive = (mins == 0 && current == null) ||
                        (mins != 0 && current != null && ((current / 60_000L).toInt() in (mins - 1)..mins))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = isActive,
                        onClick = { onSelect(mins) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Stream Info ModalBottomSheet, displayed as a stand-alone modal so the user can
 * read the technical details and dismiss. Reads MPV properties at open time;
 * not live-updating per second since codec/format don't change during playback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamInfoSheet(
    snapshot: StreamInfoSnapshot,
    onDismiss: () -> Unit,
) {
    com.aeriotv.android.ui.FormFactorModal(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text(
                text = "Stream Info",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            StreamInfoSection("VIDEO", snapshot.videoLines)
            Spacer(Modifier.height(10.dp))
            StreamInfoSection("AUDIO", snapshot.audioLines)
            Spacer(Modifier.height(10.dp))
            StreamInfoSection("CACHE", snapshot.cacheLines)
            Spacer(Modifier.height(10.dp))
            StreamInfoSection(" SYNC", snapshot.syncLines)
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun StreamInfoSection(label: String, lines: List<String>) {
    Row {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.textAccent,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(64.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

/**
 * Subtitle tracks ModalBottomSheet. Off + one row per MPV `sid` track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitlesSheet(
    tracks: List<SubtitleTrack>,
    currentTrackId: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    com.aeriotv.android.ui.FormFactorModal(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text(
                text = "Subtitles",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            SubtitleRow(label = "Off", selected = currentTrackId == null, onClick = { onSelect(null) })
            if (tracks.isEmpty()) {
                Text(
                    text = "No subtitle tracks reported by the stream.",
                    style = MaterialTheme.typography.bodySmall.subtext(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                tracks.forEach { track ->
                    val label = buildString {
                        append(track.title.ifBlank { "Track ${track.id}" })
                        if (track.lang.isNotBlank()) append("  ·  ${track.lang}")
                    }
                    SubtitleRow(
                        label = label,
                        selected = currentTrackId == track.id,
                        onClick = { onSelect(track.id) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Sister sheet to [SubtitlesSheet] for picking the active audio track. Same
 * RadioButton-row layout so it reads identically; difference is no "Off" row
 * (every live stream needs an audio track to play sound; mute lives in the
 * Audio Only / system volume affordance, not here).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTracksSheet(
    tracks: List<AudioTrack>,
    currentTrackId: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    com.aeriotv.android.ui.FormFactorModal(onDismiss = onDismiss) {
        // verticalScroll: FormFactorModal caps the TV dialog at 480dp, and a
        // recording with several audio tracks pushes the Audio Sync slider and
        // buttons past that cap. Unscrolled, Column squeezed them to zero
        // height at the bottom edge, so D-pad DOWN from the last track found
        // nothing and only RIGHT happened to reach them. Scrolling keeps them
        // full-size and focus brings each one into view on the way down.
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "Audio Track",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            if (tracks.isEmpty()) {
                Text(
                    text = "No audio tracks reported by the stream.",
                    style = MaterialTheme.typography.bodySmall.subtext(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                tracks.forEach { track ->
                    val label = buildString {
                        append(track.title.ifBlank { "Track ${track.id}" })
                        val meta = buildList {
                            if (track.lang.isNotBlank()) add(track.lang)
                            if (track.codec.isNotBlank()) add(track.codec)
                            if (track.channels.isNotBlank()) add(track.channels)
                        }
                        if (meta.isNotEmpty()) append("  ·  ${meta.joinToString("  ·  ")}")
                    }
                    SubtitleRow(
                        label = label,
                        selected = currentTrackId == track.id,
                        onClick = { onSelect(track.id) },
                    )
                }
            }
            // Task #184: Audio Sync (session-wide, positive = audio later).
            // Reads/writes the AudioSyncOffset singleton directly - it is a
            // global playback knob shared by every player instance, so
            // threading it through each caller would add plumbing for no
            // isolation gain. Mirrored on iOS/tvOS via mpv audio-delay.
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.decorSecondary.copy(alpha = 0.2f))
            Spacer(Modifier.height(10.dp))
            var syncMs by remember {
                mutableStateOf(com.aeriotv.android.core.playback.AudioSyncOffset.offsetMs)
            }
            fun applySync(newMs: Long) {
                val clamped = newMs.coerceIn(
                    com.aeriotv.android.core.playback.AudioSyncOffset.MIN_MS,
                    com.aeriotv.android.core.playback.AudioSyncOffset.MAX_MS,
                )
                syncMs = clamped
                com.aeriotv.android.core.playback.AudioSyncOffset.offsetMs = clamped
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Audio Sync",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (syncMs == 0L) "0 ms" else "%+d ms".format(syncMs),
                    style = MaterialTheme.typography.bodyMedium.subtext(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Slider(
                value = syncMs.toFloat(),
                onValueChange = { applySync((it / 50f).roundToInt() * 50L) },
                valueRange = com.aeriotv.android.core.playback.AudioSyncOffset.MIN_MS.toFloat()..
                    com.aeriotv.android.core.playback.AudioSyncOffset.MAX_MS.toFloat(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { applySync(syncMs - 100L) }) { Text("-100 ms") }
                TextButton(onClick = { applySync(syncMs + 100L) }) { Text("+100 ms") }
                Spacer(Modifier.weight(1f))
                if (syncMs != 0L) {
                    TextButton(onClick = { applySync(0L) }) { Text("Reset") }
                }
            }
            Text(
                text = "Positive plays audio later; negative plays it earlier.",
                style = MaterialTheme.typography.bodySmall.subtext(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Player "Switch Stream" picker (Dispatcharr Direct Connect). Lists the
 * channel's member streams with their probed quality (resolution / fps /
 * bitrate / codec); selecting one POSTs change_stream + re-primes playback.
 * Clones [AudioTracksSheet]'s RadioButton-row layout. Streams Dispatcharr has
 * not probed yet show name-only (stats are null until a source has been played).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwitchStreamSheet(
    streams: List<StreamOption>,
    currentStreamId: Int?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    /** Dispatcharr admin only: show the reorder affordances. */
    canReorder: Boolean = false,
    /** A reorder PATCH is in flight. */
    saving: Boolean = false,
    /** The full new stream id order to persist. */
    onReorder: (List<Int>) -> Unit = {},
    /** Replaces the footer's first sentence (Radio Mode: "Audio keeps
     *  playing while the stream switches."). */
    footerText: String? = null,
) {
    // Reorder mode: the sheet never drags or swipes away. A handle drag owns
    // the finger, and a quick drag on a row body (Onn 2026-10-04 23:20:45,
    // a 340 px fling 0.35 s long) used to hand its leftover to the sheet and
    // dismiss it. Only a tap outside (scrim), Back, or Finish ends it.
    var rowDragging by remember { mutableStateOf(false) }
    val canReorderList = canReorder && streams.size > 1
    // Touch Reorder mode (Apple parity: "Reorder", reading "Finish" while on).
    var reordering by remember { mutableStateOf(false) }
    var pendingOrder by remember { mutableStateOf<List<Int>?>(null) }
    // Leaving Reorder mode saves the order ONCE, only when it changed.
    val finishReorder: (String) -> Unit = { reason ->
        val ids = pendingOrder
        val changed = ids != null && ids != streams.map { it.id }
        android.util.Log.i("PlayerScreen", "[SwitchStream] reorder mode off reason=$reason save=$changed")
        if (changed) onReorder(ids!!)
        pendingOrder = null
        reordering = false
    }
    val dismissFrom: (String) -> Unit = { reason ->
        android.util.Log.i("PlayerScreen", "[SwitchStream] sheet dismiss reason=$reason rowDragging=$rowDragging")
        if (reordering) finishReorder("dismiss")
        onDismiss()
    }
    com.aeriotv.android.ui.FormFactorModal(
        onDismiss = { if (!rowDragging) dismissFrom("outside-or-back") },
        sheetGesturesEnabled = !rowDragging,
    ) {
        // verticalScroll so channels with many streams (users keep 2-20) are all
        // reachable; FormFactorModal caps the modal height, which otherwise just
        // clipped the rows past the fold (only ~7 were selectable). Works for
        // touch and for TV D-pad (focusing an off-screen row scrolls it in).
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Switch Stream",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            if (streams.isEmpty()) {
                Text(
                    text = "No alternate streams available for this channel.",
                    style = MaterialTheme.typography.bodySmall.subtext(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else if (canReorder && streams.size > 1) {
                ReorderableStreamList(
                    streams = streams,
                    currentStreamId = currentStreamId,
                    saving = saving,
                    onSelect = onSelect,
                    onReorder = onReorder,
                    onDragActiveChange = {
                        rowDragging = it
                        android.util.Log.i("PlayerScreen", "[SwitchStream] row drag active=$it")
                    },
                    touchReordering = false,
                    onPendingOrder = { pendingOrder = it },
                )
            } else {
                streams.forEach { stream ->
                    SubtitleRow(
                        label = stream.label,
                        selected = currentStreamId == stream.id,
                        onClick = { onSelect(stream.id) },
                    )
                }
            }
            // Apple SwitchStreamView footer, phones and tablets only.
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Bottom-sheet picker for the mpv `speed` property. Discrete options
 * matching the iOS player (0.5x .. 2.0x). For live streams: faster speeds
 * eventually drain the demuxer buffer and the stream falls behind / catches
 * up to the live edge, which mpv handles automatically. The 1.0 default
 * stays the dominant choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    com.aeriotv.android.ui.FormFactorModal(onDismiss = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text(
                text = "Playback Speed",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            PLAYBACK_SPEEDS.forEach { (value, label) ->
                SubtitleRow(
                    label = label,
                    selected = kotlin.math.abs(currentSpeed - value) < 0.01f,
                    onClick = { onSelect(value) },
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private val PLAYBACK_SPEEDS = listOf(
    0.5f to "0.5x",
    0.75f to "0.75x",
    1.0f to "Normal (1.0x)",
    1.25f to "1.25x",
    1.5f to "1.5x",
    2.0f to "2.0x",
)

@Composable
private fun SubtitleRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** Record target for the channel playing now: the airing program, else a
 *  generic 60-minute window when EPG is not loaded. Shared by the standard
 *  chrome and the Sidebar-style chrome. */
internal fun liveRecordTarget(channel: M3UChannel?, nowProgramme: EPGProgramme?): ProgramInfoTarget? =
    nowProgramme?.toInfoTarget(channel?.name.orEmpty(), channel?.dispatcharrChannelId)
        ?: channel?.let {
            val now = System.currentTimeMillis()
            ProgramInfoTarget(
                channelName = it.name,
                title = "${it.name} live recording",
                startMillis = now,
                endMillis = now + 3_600_000L,
                description = "",
                category = "",
                channelDispatcharrId = it.dispatcharrChannelId,
            )
        }

private fun formatRemaining(programme: EPGProgramme): String {
    val remainingMs = (programme.endMillis - System.currentTimeMillis()).coerceAtLeast(0L)
    val minutes = remainingMs / 60_000L
    if (minutes <= 0L) return "ending"
    if (minutes < 60L) return "$minutes min remaining"
    val hours = minutes / 60L
    val leftover = minutes % 60L
    return if (leftover == 0L) "$hours h remaining" else "$hours h $leftover min remaining"
}

private fun formatTimeRange(programme: EPGProgramme): String {
    val tf = com.aeriotv.android.core.ui.ClockFormat.short()
    return "${tf.format(Date(programme.startMillis))} – ${tf.format(Date(programme.endMillis))}"
}

private fun formatDuration(millis: Long): String {
    if (millis <= 0L) return ""
    val totalMinutes = ((millis + 30_000L) / 60_000L).toInt()
    if (totalMinutes < 60) return "${totalMinutes}m"
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
}

private val SLEEP_OPTIONS = listOf(0, 30, 60, 90, 120)

// ──────────────────────────────────────────────────────────────────────────
// Models exported for PlayerScreen to populate from MPVPlayerView properties.
// ──────────────────────────────────────────────────────────────────────────

data class SubtitleTrack(
    val id: Int,
    val title: String,
    val lang: String,
)

/** A selectable audio track surfaced from mpv `track-list` (type=audio). The
 *  optional [codec] / [channels] labels surface helpful disambiguation when a
 *  stream carries multiple audio renditions (e.g. AC3 5.1 vs AAC stereo). */
data class AudioTrack(
    val id: Int,
    val title: String,
    val lang: String,
    val codec: String,
    val channels: String,
)

/** A selectable Dispatcharr member stream for the player's Switch Stream sheet.
 *  Quality fields are null until Dispatcharr has probed that source, so [label]
 *  degrades to the stream name / "Stream {id}". */
data class StreamOption(
    val id: Int,
    val name: String,
    val resolution: String?,
    val fps: Double?,
    val bitrateKbps: Double?,
    val videoCodec: String?,
    val audioCodec: String?,
    /** Name of the source M3U in Dispatcharr (resolved from the stream's
     *  m3u_account), so the user can tell which provider each alternate is from. */
    val sourceName: String? = null,
) {
    /** Human row, e.g. "FOX 28  ·  Provider A  ·  1080p  ·  60fps  ·  8.2 Mbps  ·  H.264".
     *  The M3U source leads the meta so it is easy to scan which provider a
     *  stream comes from; quality params follow. */
    val label: String
        get() = buildString {
            append(name.ifBlank { "Stream $id" })
            val meta = buildList {
                sourceName?.takeIf { it.isNotBlank() }?.let { add(it) }
                resolution?.let { add(prettyResolution(it)) }
                fps?.let { add("${it.toInt()}fps") }
                bitrateKbps?.let { add(prettyBitrate(it)) }
                videoCodec?.let { add(prettyCodec(it)) }
                audioCodec?.let { add(it.uppercase()) }
            }
            if (meta.isNotEmpty()) append("  ·  ${meta.joinToString("  ·  ")}")
        }
}

private fun prettyResolution(raw: String): String {
    // Dispatcharr stores "1920x1080" lowercase; show the friendly tier when the
    // height is a known one, else the raw value.
    val h = raw.lowercase().substringAfter('x', "").toIntOrNull()
    return when (h) {
        2160 -> "4K"
        1080 -> "1080p"
        720 -> "720p"
        576 -> "576p"
        480 -> "480p"
        null -> raw
        else -> "${h}p"
    }
}

private fun prettyBitrate(kbps: Double): String =
    if (kbps >= 1000.0) String.format(java.util.Locale.US, "%.1f Mbps", kbps / 1000.0)
    else "${kbps.toInt()} kbps"

private fun prettyCodec(raw: String): String = when (raw.lowercase()) {
    "h264", "avc", "avc1" -> "H.264"
    "hevc", "h265" -> "HEVC"
    "mpeg2video", "mpeg2" -> "MPEG-2"
    else -> raw.uppercase()
}

data class StreamInfoSnapshot(
    val videoLines: List<String>,
    val audioLines: List<String>,
    val cacheLines: List<String>,
    val syncLines: List<String>,
)

/** The in-player info card's own corner radius. The card and the channel logo
 *  inside it both read this, so the two shapes cannot drift. */
private val INFO_CARD_CORNER = 12.dp
