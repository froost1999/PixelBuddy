package com.king.buddy.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.king.buddy.ui.draw.BuddyAnim
import com.king.buddy.ui.draw.BuddyLook
import com.king.buddy.ui.draw.drawBuddy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Where the bunny is in its room this frame: px from the middle, how far through a hop, which way. */
data class Placement(val x: Float = 0f, val hop: Float = 0f, val dir: Float = 0f)

/**
 * Animates the buddy (blinks, double-blinks, ear twitches, an ear swivelling toward a
 * sound, the squash-and-stretch hop when petted, heart bursts) and hands each frame to
 * [drawBuddy], which does all the drawing. [place] is read while drawing, so hopping
 * around the room only redraws, it doesn't recompose.
 */
@Composable
fun Buddy(look: BuddyLook, modifier: Modifier = Modifier, place: (() -> Placement)? = null) {
    val body by animateColorAsState(look.body, tween(600), label = "body")
    val loop = rememberInfiniteTransition(label = "loop")
    val phase by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "phase")
    val beat by animateFloatAsState(look.beat, tween(90), label = "beat")

    val blink = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            blink.animateTo(1f, tween(70))
            blink.animateTo(0f, tween(120))
            if (Random.nextFloat() < 0.25f) { // a cute double blink now and then
                delay(90)
                blink.animateTo(1f, tween(60))
                blink.animateTo(0f, tween(110))
            }
        }
    }
    val twitch = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(4000, 9000))
            val side = if (Random.nextBoolean()) 1f else -1f
            repeat(2) {
                twitch.animateTo(side, tween(70))
                twitch.animateTo(0f, tween(110))
            }
        }
    }
    // rabbits turn one ear toward sounds, like a little radar
    val listen = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(6000, 15000))
            listen.animateTo(if (Random.nextBoolean()) 1f else -1f, tween(260, easing = FastOutSlowInEasing))
            delay(Random.nextLong(700, 1600))
            listen.animateTo(0f, tween(420))
        }
    }
    val jump = remember { Animatable(0f) }
    val squash = remember { Animatable(0f) }
    val hearts = remember { Animatable(1f) }
    LaunchedEffect(look.petTick) {
        if (look.petTick > 0) {
            launch {
                hearts.snapTo(0f)
                hearts.animateTo(1f, tween(1300, easing = LinearEasing))
            }
            launch { // stretch on the way up, squish on landing, wobble back
                squash.snapTo(0f)
                squash.animateTo(-0.7f, tween(140))
                squash.animateTo(0f, tween(230))
                squash.animateTo(1f, tween(70))
                squash.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 600f))
            }
            jump.snapTo(0f)
            jump.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
            jump.animateTo(0f, tween(210, easing = FastOutLinearInEasing))
        }
    }

    Canvas(modifier) {
        @Suppress("UNUSED_VARIABLE") val tick = phase // read so the canvas redraws every frame
        val now = System.currentTimeMillis()
        val p = place?.invoke() ?: Placement()
        drawBuddy(
            look.copy(body = body),
            BuddyAnim(
                t = (now % 1_000_000L) / 1000f,
                open = 1f - blink.value,
                jump = jump.value,
                squash = squash.value,
                hearts = hearts.value,
                beat = beat,
                earTwitch = twitch.value,
                nowMs = now,
                x = p.x,
                hop = p.hop,
                dir = p.dir,
                listen = listen.value,
            ),
        )
    }
}
