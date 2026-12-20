package com.fitness.app.ui.components

import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.fitness
import com.fitness.core.util.ConfettiPath
import com.fitness.core.util.ConfettiSeed
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * One celebration, as a value.
 *
 * [id] is the identity of a single **event**, not of a state. It has to be
 * minted at the moment of the tap. Deriving it from stored data — "today is a
 * treat day" — would fire confetti on every cold start of that day, which is
 * the mistake this API most invites.
 */
@Immutable
data class CelebrationEvent(
    val id: Long,
    val phrase: String,
    /** Where the tap happened, in **window** coordinates. Unspecified is fine. */
    val origin: Offset = Offset.Unspecified,
)

/**
 * Confetti and a compliment, for the length of the show.
 *
 * A `BoxScope` receiver rather than a wrapper component: every screen here is
 * already inside [AuroraBackground]'s full-screen Box, so this is declared last
 * as a sibling of the Scaffold and is therefore drawn last. A host component
 * would add a nesting level and re-indent a whole screen to buy nothing.
 *
 * **No physics loop.** Every piece's position is a closed-form function of
 * elapsed time, driven by one [Animatable]. Stepping a velocity per frame has
 * to assume a frame rate, so on a 120Hz panel it runs at double speed unless an
 * accumulator is bolted on; sampling an analytic path just takes more samples
 * along the same curve. It also inherits a cancellable clock that already obeys
 * the system animation scale — which matters more here than it would for a
 * two-second flourish, since twenty seconds is long enough to actually notice a
 * mismatched frame rate.
 *
 * Nothing here is hit-testable: [Canvas] is a `Spacer` with a draw modifier and
 * [SolidCard] is a `Box` with a background, so neither is in the pointer tree.
 * Do not add `clickable` — an overlay that eats taps for the better part of
 * twenty seconds would be a serious bug, not a cosmetic one.
 */
@Composable
fun BoxScope.CelebrationOverlay(
    event: CelebrationEvent?,
    onFinished: (Long) -> Unit = {},
) {
    // Which event has already been claimed. Saved, so a rotation mid-show does
    // not restart it from the top when the composition is recreated.
    var played by rememberSaveable { mutableStateOf(0L) }
    var running by remember { mutableStateOf<CelebrationEvent?>(null) }

    LaunchedEffect(event?.id) {
        val fresh = event ?: return@LaunchedEffect
        // Claimed before the first suspension point, so neither a
        // recomposition nor a configuration change can let it in twice.
        if (fresh.id == played) return@LaunchedEffect
        played = fresh.id
        running = fresh
    }

    val show = running ?: return

    val density = LocalDensity.current
    val animate = motionAllowed()
    val finish by rememberUpdatedState(onFinished)
    val clock = remember(show.id) { Animatable(0f) }

    val palette = MaterialTheme.fitness.series.take(SERIES_COLORS)
    // The halo's hue reappears as the card's rule: one colour tying the two
    // together, rather than a third effect doing it.
    val accent = palette.firstOrNull() ?: MaterialTheme.colorScheme.primary

    // Where this overlay sits in the window, so a tap captured in window space
    // can be brought into the canvas's own space. Differencing two window
    // positions is exact whatever the insets and the Scaffold did.
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(Size.Zero) }

    val pieces = remember(show.id, canvasSize, overlayOrigin, palette) {
        if (canvasSize == Size.Zero || palette.isEmpty()) {
            emptyList()
        } else {
            with(density) {
                confetti(
                    rng = Random(show.id),
                    origin = originIn(show, overlayOrigin, canvasSize),
                    size = canvasSize,
                    px = 1.dp.toPx(),
                    palette = palette,
                )
            }
        }
    }

    LaunchedEffect(show.id, animate) {
        if (animate) {
            clock.animateTo(SHOW_SECONDS, tween(SHOW_MILLIS, easing = LinearEasing))
        } else {
            // Reduced motion: the words land already in place and hold for as
            // long as they take to read, then leave — a frozen confetti field
            // would read as a rendering fault, and a single end-frame as a
            // flash. Far short of the full show: there is no motion to watch,
            // so there is nothing twenty seconds would buy.
            clock.snapTo(SETTLED_SECONDS)
            delay(STILL_MILLIS)
        }
        val done = show.id
        running = null
        finish(done)
    }

    val measure = Modifier
        .fillMaxSize()
        .onGloballyPositioned {
            overlayOrigin = it.positionInWindow()
            canvasSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
        }

    if (animate) {
        Canvas(modifier = measure) {
            // The one state read that drives the whole field, taken in the draw
            // phase so nothing recomposes.
            val seconds = clock.value
            halo(seconds, originIn(show, overlayOrigin, size), accent)
            pieces.forEach { drawPiece(it, seconds) }
        }
    } else {
        // Still has to occupy the space, so the card lands identically.
        Box(modifier = measure)
    }

    PhraseCard(
        phrase = show.phrase,
        seconds = { clock.value },
        animate = animate,
        accent = accent,
        modifier = Modifier.align(Alignment.Center),
    )
}

/** The tap point in canvas space, or a sensible middle when there is none. */
private fun originIn(show: CelebrationEvent, overlayOrigin: Offset, size: Size): Offset =
    if (show.origin == Offset.Unspecified) {
        Offset(size.width / 2f, size.height * FALLBACK_HEIGHT)
    } else {
        show.origin - overlayOrigin
    }

/**
 * The words, on the app's one opaque card.
 *
 * Two lines rather than one, so the card reads on its own without the
 * confetti's help: a big bold line carries the compliment, and a small line
 * under it names the fact — that a treat day was actually marked. The
 * compliment alone does not say what just happened; the caption does, in
 * three words, without stealing the headline.
 *
 * [SolidCard] rather than glass: glass over a moving confetti field is mush,
 * and this card is legible on all twelve palette-and-mode combinations by
 * construction.
 *
 * The clock arrives as a lambda and is read inside [graphicsLayer]'s block.
 * Reads there only update RenderNode properties — no display list is
 * re-recorded and nothing recomposes. Passing `clock.value` as a parameter
 * would move that read up into composition and recompose the card every frame.
 */
@Composable
private fun PhraseCard(
    phrase: String,
    seconds: () -> Float,
    animate: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val enterFrom = with(LocalDensity.current) { ENTER_RISE.toPx() }

    SolidCard(
        modifier = modifier
            .padding(horizontal = Space.x8)
            .then(
                if (!animate) Modifier else Modifier.graphicsLayer {
                    val t = seconds()
                    val enter = smooth(span(t, ENTER_FROM, ENTER_TO))
                    val exit = smooth(span(t, EXIT_FROM, EXIT_TO))

                    alpha = enter * (1f - exit)
                    translationY = enterFrom * (1f - enter) - enterFrom * 0.3f * exit
                    // A bounded bump that is exactly zero at both ends, so the
                    // card settles on 1 rather than easing past it and back.
                    val bump = OVERSHOOT * sin(PI_F * enter)
                    scaleX = 0.92f + 0.08f * enter + bump
                    scaleY = scaleX
                },
            )
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                // States the fact, not only the compliment: the confetti is
                // otherwise the only thing saying the day was marked.
                contentDescription = "יום פינוק סומן. $phrase"
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.x6, vertical = Space.x5),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = phrase,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.fitness.onHero,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Space.x1))
            Text(
                text = "יום פינוק סומן",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.fitness.onHero.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---- the path ----

/**
 * One piece of paper: where it goes, plus how it is painted.
 *
 * The trajectory lives in [ConfettiSeed] / [ConfettiPath] over in `:core`,
 * beside ChartAxis, where it can be tested without a device. What stays here is
 * everything that needs a canvas — the colour, the shape, the size.
 */
private class Piece(
    val seed: ConfettiSeed,
    val halfWidth: Float,
    val color: Color,
    val round: Boolean,
)

private fun DrawScope.drawPiece(piece: Piece, seconds: Float) {
    val at = ConfettiPath.sample(piece.seed, seconds) ?: return
    if (at.alpha < 0.02f) return

    val shaded = piece.color.copy(alpha = at.alpha)
    val centre = Offset(at.x, at.y)

    if (piece.round) {
        drawCircle(shaded, radius = piece.halfWidth * 0.5f * at.turn, center = centre)
    } else {
        // Rotated so the paper's long edge follows its own tumble; `turn` is
        // what collapses the width as it goes edge-on.
        rotate(degrees = ConfettiPath.rotation(piece.seed, seconds) * DEGREES, pivot = centre) {
            val w = piece.halfWidth * at.turn
            val h = piece.halfWidth * ASPECT
            drawRect(shaded, topLeft = Offset(at.x - w, at.y - h), size = Size(w * 2f, h * 2f))
        }
    }
}

private fun DrawScope.halo(seconds: Float, centre: Offset, hue: Color) {
    // Only the opening tap gets this — a single flash, not something repeated
    // for every later wave, so it reads as the moment the day was marked
    // rather than as a recurring effect.
    val p = (seconds / HALO_SECONDS).coerceIn(0f, 1f)
    if (p >= 1f) return

    // Radius eases out while alpha falls linearly, so the ring appears to leave
    // rather than to shrink. A full-screen flash would be a cruder effect.
    val eased = 1f - (1f - p) * (1f - p)
    drawCircle(
        color = hue.copy(alpha = HALO_ALPHA * (1f - p)),
        radius = size.minDimension * HALO_EXTENT * eased,
        center = centre,
    )
}

/**
 * Every piece for the whole show, drawn once.
 *
 * Seeded from the event id and generated exactly once: randomness that
 * reshuffles between frames reads as a rendering bug, the same reason the glass
 * grain is seeded. It also means one celebration reproduces exactly, which is
 * what makes it possible to look at twice.
 *
 * The show is twenty seconds, not two and a half, so one opening burst is not
 * the whole story — it would leave the back half of the show behind a still
 * card and an empty screen. What actually happens:
 *
 *  - **The opening, at the tap.** Three overlapping cones straight up — narrow
 *    and fast leading, wide and slow filling in behind — then two cannons from
 *    the bottom corners a beat later. This is the single biggest moment.
 *  - **A continuous rain, underneath everything else.** Hundreds of pieces
 *    with birth times drawn at random across nearly the whole show, falling in
 *    from random points along the top edge. This is what actually carries
 *    twenty seconds — a schedule of a few discrete bursts a couple of seconds
 *    apart tries to sound "sustained" but in practice spends most of its time
 *    with nothing on screen, because each burst's pieces are gone long before
 *    the next one starts. A few hundred independently-timed pieces have no
 *    such gaps: at any given second, however many happen to have been born
 *    recently are still falling.
 *  - **Accent cannons, every few seconds.** Bigger than any one piece of rain,
 *    alternating corners, so the field is not perfectly uniform for twenty
 *    seconds — there is still a rhythm of small moments on top of the base
 *    rain, not just noise.
 *
 * All of it is precomputed here, at every piece's own birth time, rather than
 * spawned by a running loop — the same reason the trajectory itself is
 * analytic: a fixed list of "born at t, dies at t+lifetime" pieces is exactly
 * as easy to sample at second two as at second eighteen.
 */
private fun confetti(
    rng: Random,
    origin: Offset,
    size: Size,
    px: Float,
    palette: List<Color>,
): List<Piece> {
    val pieces = ArrayList<Piece>(ESTIMATED_PIECE_COUNT)

    // Throttle a tap that happens near the top of the screen, so most of its
    // paper does not leave the frame before anyone sees it. Applies to the
    // OPENING burst only — the corner cannons start at the floor with a whole
    // screen above them, and damping those was cutting their reach by half.
    val headroom = (origin.y / size.height).coerceIn(0.3f, 1f)

    fun burst(
        count: Int,
        at: Offset,
        bornAt: Float,
        aimDeg: Float,
        spreadDeg: Float,
        speed: Float,
        scale: Float,
        reach: Float = 1f,
    ) {
        repeat(count) {
            val angle = (aimDeg + (rng.nextFloat() - 0.5f) * spreadDeg) * RADIANS
            val v = speed * (0.55f + rng.nextFloat() * 0.65f) * px * reach
            pieces += Piece(
                seed = ConfettiSeed(
                    bornAt = bornAt,
                    lifetime = LIFETIME_MIN + rng.nextFloat() * LIFETIME_SPAN,
                    x0 = at.x,
                    y0 = at.y,
                    vx = cos(angle) * v,
                    vy = sin(angle) * v,
                    drift = (rng.nextFloat() - 0.5f) * DRIFT * px,
                    fall = (FALL_MIN + rng.nextFloat() * FALL_SPAN) * px,
                    phase = rng.nextFloat() * TWO_PI,
                    spin = (SPIN_MIN + rng.nextFloat() * SPIN_SPAN) *
                        if (rng.nextBoolean()) 1f else -1f,
                ),
                halfWidth = HALF_WIDTH_DP * scale * px,
                color = palette[rng.nextInt(palette.size)],
                round = rng.nextFloat() < ROUND_SHARE,
            )
        }
    }

    /**
     * One rain piece: born at [bornAt], falling in from [x0] along the top
     * edge. Unlike [burst], which fans many pieces out from one point, each
     * call here is a single independent piece — that independence is what lets
     * their birth times be scattered randomly across the show instead of
     * locked to a handful of shared moments.
     */
    fun raindrop(bornAt: Float, x0: Float, scale: Float) {
        val angle = (80f + rng.nextFloat() * 20f) * RADIANS
        val v = (RAIN_LAUNCH_MIN + rng.nextFloat() * RAIN_LAUNCH_SPAN) * px
        pieces += Piece(
            seed = ConfettiSeed(
                bornAt = bornAt,
                lifetime = LIFETIME_MIN + rng.nextFloat() * LIFETIME_SPAN,
                x0 = x0,
                y0 = -HALF_WIDTH_DP * 3f * px,
                vx = cos(angle) * v,
                vy = sin(angle) * v,
                drift = (rng.nextFloat() - 0.5f) * DRIFT * px,
                fall = (FALL_MIN + rng.nextFloat() * FALL_SPAN) * px,
                phase = rng.nextFloat() * TWO_PI,
                spin = (SPIN_MIN + rng.nextFloat() * SPIN_SPAN) *
                    if (rng.nextBoolean()) 1f else -1f,
            ),
            halfWidth = HALF_WIDTH_DP * scale * px,
            color = palette[rng.nextInt(palette.size)],
            round = rng.nextFloat() < ROUND_SHARE,
        )
    }

    // -90° is straight up: canvas y grows downward. Speeds are dp per SECOND;
    // the web presets these came from are quoted per 60Hz tick, a factor of
    // sixty away from anything that moves on screen.
    burst(TAP_NARROW, origin, 0f, -90f, 36f, 1500f, 0.85f, headroom)
    burst(TAP_WIDE, origin, 0f, -90f, 120f, 1150f, 1f, headroom)
    burst(TAP_SLOW, origin, 0f, -90f, 140f, 720f, 1.3f, headroom)

    val floor = size.height * SIDE_HEIGHT
    burst(SIDE_EACH, Offset(size.width * 0.02f, floor), SIDES_AT, -64f, 42f, 1750f, 0.9f)
    burst(SIDE_EACH, Offset(size.width * 0.98f, floor), SIDES_AT, -116f, 42f, 1750f, 0.9f)

    // The continuous rain: each of these picks its own birth time uniformly at
    // random across the span, rather than at a handful of shared moments — a
    // few hundred independently-timed pieces have no synchronised gaps between
    // them, which a schedule of discrete bursts cannot say no matter how often
    // they repeat.
    repeat(RAIN_COUNT) {
        val bornAt = RAIN_START + rng.nextFloat() * (RAIN_END - RAIN_START)
        raindrop(bornAt, rng.nextFloat() * size.width, 0.8f + rng.nextFloat() * 0.5f)
    }

    // Accent cannons on top of the rain: alternating corners, roughly every
    // few seconds, stopping once there is no longer enough of the show left
    // for a new one's pieces to finish inside it.
    var accentAt = ACCENT_START
    var accentIndex = 0
    while (accentAt < SHOW_SECONDS - TAIL_BUFFER) {
        val fromLeft = accentIndex % 2 == 0
        val corner = if (fromLeft) Offset(size.width * 0.02f, floor) else Offset(size.width * 0.98f, floor)
        val aim = if (fromLeft) -64f else -116f
        burst(ACCENT_EACH, corner, accentAt, aim, 42f, 1550f, 0.9f)
        accentIndex++
        accentAt += ACCENT_INTERVAL
    }

    return pieces
}

/**
 * Whether to animate at all.
 *
 * Android has no `prefers-reduced-motion`; the developer-options animator scale
 * pinned to zero is the signal the platform's own animators obey. Touch
 * exploration is checked separately — under a screen reader the announcement is
 * the event, and a long stretch of silent paper is noise on top of it. Not
 * every accessibility service is a screen reader, which is why this asks about
 * touch exploration specifically. Read once: both only change from Settings.
 */
@Composable
private fun motionAllowed(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        val reader = (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
            ?.isTouchExplorationEnabled == true
        scale != 0f && !reader
    }
}

/** 0..1 across [from]..[to], flat outside it. */
private fun span(t: Float, from: Float, to: Float): Float =
    ((t - from) / (to - from)).coerceIn(0f, 1f)

/** Smoothstep. Zero slope at both ends, so nothing starts or stops abruptly. */
private fun smooth(x: Float): Float = x * x * (3f - 2f * x)

// ---- the numbers ----

/** The whole show, tap to fade. Long enough to actually read, not a flash. */
private const val SHOW_MILLIS = 20_000
private const val SHOW_SECONDS = 20f

/** Where the clock is parked when motion is off: card fully in, nothing moving. */
private const val SETTLED_SECONDS = 1.0f
private const val STILL_MILLIS = 4000L

/** The opening burst — the biggest single moment in the show. */
private const val TAP_NARROW = 32
private const val TAP_WIDE = 56
private const val TAP_SLOW = 22
private const val SIDE_EACH = 28
private const val SIDES_AT = 0.24f
private const val SIDE_HEIGHT = 0.92f

/**
 * The continuous rain underneath everything else — hundreds of independently
 * timed pieces, which is what actually sustains twenty seconds. [RAIN_END] is
 * short of [SHOW_SECONDS] by more than the longest possible lifetime, so even
 * the last-born piece fades out before the show itself ends.
 */
private const val RAIN_COUNT = 380
private const val RAIN_START = 1.0f
private const val RAIN_END = 17.3f
private const val RAIN_LAUNCH_MIN = 120f
private const val RAIN_LAUNCH_SPAN = 160f

/** Accent cannons, alternating corners, on top of the rain. */
private const val ACCENT_EACH = 34
private const val ACCENT_START = 2.0f
private const val ACCENT_INTERVAL = 3.6f

/** No accent starts this close to the end — its pieces must finish inside the show. */
private const val TAIL_BUFFER = 2.6f

private const val LIFETIME_MIN = 1.9f
private const val LIFETIME_SPAN = 0.6f

/** Terminal fall, dp per second. A range, so the field gains depth. */
private const val FALL_MIN = 120f
private const val FALL_SPAN = 140f

/** Sideways wander, dp per second, centred on zero. */
private const val DRIFT = 70f

/** Radians per second of tumble: roughly one to two flips per lifetime. */
private const val SPIN_MIN = 2.2f
private const val SPIN_SPAN = 3.4f

private const val HALF_WIDTH_DP = 7.5f

/** Paper is longer than it is wide, and the rotation is what shows that. */
private const val ASPECT = 0.62f

/** A few circles among the paper — variety that costs no new geometry. */
private const val ROUND_SHARE = 0.22f

private const val HALO_SECONDS = 0.32f
private const val HALO_EXTENT = 0.42f
private const val HALO_ALPHA = 0.30f

/** The card arrives quickly, holds for nearly the whole show, then fades late. */
private const val ENTER_FROM = 0.10f
private const val ENTER_TO = 0.7f
private const val EXIT_FROM = 17f
private const val EXIT_TO = 20f
private const val OVERSHOOT = 0.04f
private val ENTER_RISE = 14.dp

/** Middle-ish, where a card sits when there is no tap point to launch from. */
private const val FALLBACK_HEIGHT = 0.62f

/** The sixth series colour is pulled too far toward neutral to read on either page. */
private const val SERIES_COLORS = 5

/** A capacity hint for the piece list — it grows past this without cost either way. */
private const val ESTIMATED_PIECE_COUNT = 400

private const val TWO_PI = 6.2831855f
private const val PI_F = 3.1415927f
private const val RADIANS = 0.017453292f
private const val DEGREES = 57.29578f
