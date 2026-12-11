package com.example.ui.splash

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Activity
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.AnyThread
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen
import com.example.R

/**
 * Guardian AI — branded launch sequence controller (layer 2).
 *
 * COPY TO: app/src/main/java/com/example/ui/splash/SplashBrandedView.kt
 *
 * Contract (PLAN_SPLASH_SCREEN.md §5):
 *   1. The native splash window paints the ivory canvas + badge on frame 0.
 *   2. Compose sets its content immediately but stays hidden behind [overlay].
 *   3. [overlay] fades in while the app boots, so the user never sees a blank
 *      compass or a black frame.
 *   4. When the first destination is genuinely ready we fade out.
 *
 * The overlay is a plain View hierarchy on purpose: it must not depend on
 * Compose being composed, because Compose is exactly what it is hiding.
 */
object SplashBrandedView {

    /**
     * Floor. Long enough to read the mascot on a warm start, short enough that
     * it never feels like the app is slow on purpose.
     */
    private const val MIN_VISIBLE_MS = 700L

    private const val FADE_IN_MS = 260L
    private const val FADE_OUT_MS = 380L
    private const val BREATHE_MS = 2600L

    @Volatile private var attached: ViewGroup? = null
    @Volatile private var shownAtMillis = 0L
    @Volatile private var dismissed = false

    /**
     * Attach the overlay to the activity's content root.
     *
     * Call from the Compose entry point ONCE, after `setContent`:
     *
     *     SplashBrandedView.attach(this, splash)
     *
     * Passing the [SplashScreen] instance keeps the native splash up until the
     * overlay has actually drawn.
     */
    fun attach(activity: Activity, splashScreen: SplashScreen? = null) {
        if (attached != null) return
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val overlay = activity.layoutInflater
            .inflate(R.layout.guardian_splash_overlay, root, false) as? FrameLayout ?: return

        overlay.alpha = 0f
        root.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        attached = overlay
        shownAtMillis = System.currentTimeMillis()
        dismissed = false

        // Keep the OS splash on screen until our branded layer has drawn once.
        splashScreen?.setKeepOnScreenCondition { overlay.alpha <= 0.01f }

        style(overlay)

        overlay.animate()
            .alpha(1f)
            .setDuration(FADE_IN_MS)
            .setInterpolator(DecelerateInterpolator())
            .start()

        // The badge runs its own entry + idle loops (BadgeAnimView §3).
        overlay.findViewById<BadgeAnimView>(R.id.guardianSplashBadge)?.play()

        spin(overlay.findViewById(R.id.guardianSplashSpinner))
        breathe(overlay.findViewById(R.id.guardianSplashSpinner))
    }

    /**
     * Signal that the first real screen is ready.
     *
     * Safe from any thread, any number of times, and before [attach].
     * Enforces [MIN_VISIBLE_MS] so a warm start never flashes.
     */
    @AnyThread
    fun dismiss() {
        val overlay = attached ?: run {
            dismissed = true
            return
        }
        if (dismissed) return
        dismissed = true

        val elapsed = System.currentTimeMillis() - shownAtMillis
        val wait = (MIN_VISIBLE_MS - elapsed).coerceAtLeast(0L)
        overlay.postDelayed({ fadeOut(overlay) }, wait)
    }

    private fun fadeOut(overlay: ViewGroup) {
        overlay.findViewById<BadgeAnimView?>(R.id.guardianSplashBadge)?.stop()

        overlay.animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .setInterpolator(DecelerateInterpolator())
            .doOnEnd {
                (overlay.parent as? ViewGroup)?.removeView(overlay)
                attached = null
            }
            .start()
    }

    /** Small, calm entrance: wordmark rises 12dp, tagline follows, ring last. */
    private fun style(overlay: FrameLayout) {
        val density = overlay.resources.displayMetrics.density
        val rise = 12f * density

        val wordmark = overlay.findViewById<TextView>(R.id.guardianSplashWordmark)
        val tagline = overlay.findViewById<TextView>(R.id.guardianSplashTagline)
        val spinner = overlay.findViewById<ImageView>(R.id.guardianSplashSpinner)

        listOfNotNull(wordmark, tagline).forEach { view ->
            view.translationY = rise
            view.alpha = 0f
        }
        spinner?.alpha = 0f

        wordmark?.animate()?.translationY(0f)?.setDuration(520L)?.setStartDelay(60L)
            ?.setInterpolator(DecelerateInterpolator())?.start()
        wordmark?.animate()?.alpha(1f)?.setDuration(520L)?.setStartDelay(60L)?.start()

        tagline?.animate()?.translationY(0f)?.setDuration(520L)?.setStartDelay(160L)
            ?.setInterpolator(DecelerateInterpolator())?.start()
        tagline?.animate()?.alpha(1f)?.setDuration(520L)?.setStartDelay(160L)?.start()

        spinner?.animate()?.alpha(1f)?.setDuration(420L)?.setStartDelay(320L)?.start()
    }

    private fun spin(spinner: ImageView?) {
        val view = spinner ?: return
        ObjectAnimator.ofFloat(view, "rotation", 0f, 360f).apply {
            duration = 1150L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
        }.start()
    }

    /** 0.94 <-> 1.04 scale: the ring breathes instead of snapping round. */
    private fun breathe(spinner: ImageView?) {
        val view = spinner ?: return
        ObjectAnimator.ofPropertyValuesHolder(
            view,
            PropertyValuesHolder.ofFloat("scaleX", 0.94f, 1.04f),
            PropertyValuesHolder.ofFloat("scaleY", 0.94f, 1.04f),
        ).apply {
            duration = BREATHE_MS
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            interpolator = DecelerateInterpolator()
        }.start()
    }
}
