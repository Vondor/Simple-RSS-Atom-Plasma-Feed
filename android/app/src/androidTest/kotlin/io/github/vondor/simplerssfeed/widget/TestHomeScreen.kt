// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.Activity
import android.app.Instrumentation
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.vondor.simplerssfeed.PhoneLanguage
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.data.WidgetStore
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale

/**
 * A small home screen for tests: it shows real widgets through Android's own
 * widget service, in a window of this app. Every wait ends with a message that
 * says what was on the screen.
 */
internal class TestHomeScreen : AutoCloseable {
    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext.applicationContext
    private val manager = AppWidgetManager.getInstance(context)

    /** In the form logcat reads: seconds since 1970. It also marks the start in the log. */
    private val started = String.format(Locale.US, "%.3f", System.currentTimeMillis() / 1000.0)
    private val host = Host(context)
    private val ids = mutableListOf<Int>()
    private val activity: Activity
    private val screen: FrameLayout

    init {
        PhoneLanguage.reset()
        report("$MARK $started")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("mkdir -p $PICTURES")
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        SteadyWidgets.keep(context)
        activity =
            instrumentation.startActivitySync(
                // Declared in the manifest of the debug build, which says why.
                Intent(context, Activity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        screen = FrameLayout(context)
        onMain {
            activity.setContentView(screen)
            host.startListening()
        }
    }

    /**
     * Adds a widget like a home screen does and returns it once Android has
     * delivered its first content.
     *
     * @param settings stored before Android tells the app about the widget. The
     * widget then counts as known and loads nothing by itself. With null it is
     * new, as for a user, and loads the default feed.
     * @param lying the size when the phone lies on its side, as a home screen reports it
     */
    fun addWidget(
        settings: WidgetSettings? = WidgetSettings(feeds = emptyList()),
        widthDp: Int = 360,
        heightDp: Int = 520,
        gravity: Int = Gravity.CENTER,
        lying: Pair<Int, Int> = widthDp to heightDp,
    ): HostView {
        val id = host.allocateAppWidgetId()
        ids += id
        if (settings != null) {
            // A store of its own: the app's would refuse a widget that Android does not have yet.
            val store = WidgetStore(File(context.noBackupFilesDir, "widgets"))
            runBlocking {
                store.updateSettings(id) { settings }
                store.close()
            }
        }
        check(manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, RssWidget::class.java))) {
            "Android did not let the test add the widget: the 'appwidget grantbind' command had no effect"
        }
        val info = checkNotNull(manager.getAppWidgetInfo(id)) { "Android does not know the widget $id" }
        return onMain {
            val view = host.createView(activity, id, info) as HostView
            screen.addView(view, FrameLayout.LayoutParams(0, 0, gravity))
            setSize(view, widthDp, heightDp, lying)
            view
        }.also {
            // Without its list connected, Android's part here would crash when the widget is removed soon after.
            waitFor("the widget's first content", it) {
                it.updates > 0 &&
                    (
                        WidgetPages.sendsAllRowsAtOnce || ArticleListService.loadsOf(id) > 0 ||
                            it.findViewById<View>(R.id.widget_small) != null
                    )
            }
        }
    }

    /** Pulls the widget to another size, as a user does; the sizes are those the app gets for its own content. */
    fun resize(
        widget: HostView,
        widthDp: Int,
        heightDp: Int,
        lying: Pair<Int, Int> = widthDp to heightDp,
    ) = onMain { setSize(widget, widthDp, heightDp, lying) }

    private fun setSize(
        view: HostView,
        widthDp: Int,
        heightDp: Int,
        lying: Pair<Int, Int>,
    ) {
        val density = context.resources.displayMetrics.density
        view.layoutParams =
            view.layoutParams.apply {
                width = (widthDp * density).toInt() + view.paddingLeft + view.paddingRight
                height = (heightDp * density).toInt() + view.paddingTop + view.paddingBottom
            }
        // Android's own function for this takes off its margin, which not every version puts around a widget.
        val sizes =
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, lying.second)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, lying.first)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            }
        manager.updateAppWidgetOptions(view.appWidgetId, sizes)
    }

    /** Something like a wallpaper, for the pictures. */
    fun showWallpaper() =
        onMain {
            screen.background =
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFF35506B.toInt(), 0xFF6B8A8F.toInt(), 0xFFC9B79A.toInt()),
                )
        }

    /** Shows any view in the middle of the screen, without a widget around it. */
    fun showAlone(
        view: View,
        widthDp: Int,
        heightDp: Int,
    ) = onMain {
        val density = context.resources.displayMetrics.density
        val size =
            FrameLayout.LayoutParams((widthDp * density).toInt(), (heightDp * density).toInt(), Gravity.CENTER)
        screen.removeAllViews()
        screen.addView(view, size)
    }

    /** Taps [target] and returns the window that opens; the caller closes it. */
    fun <T : Activity> open(
        window: Class<T>,
        target: View,
    ): T {
        tap(target)
        return waitForWindow(window)
    }

    /** Waits until a window of this kind, other than this home screen, is in front. */
    fun <T : Activity> waitForWindow(window: Class<T>): T {
        val end = SystemClock.uptimeMillis() + OPEN_MS
        while (true) {
            val resumed =
                onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).toList() }
            resumed.firstOrNull { it !== activity && window.isInstance(it) }?.let { return window.cast(it)!! }
            check(SystemClock.uptimeMillis() < end) { "no ${window.simpleName} opened within $OPEN_MS ms" }
            SystemClock.sleep(POLL_MS)
        }
    }

    /** Waits for a text in the window that is in front, and finds it as a screen reader does. */
    fun waitForText(text: String): AccessibilityNodeInfo {
        val end = SystemClock.uptimeMillis() + OPEN_MS
        while (true) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            root?.all()?.firstOrNull { it.text?.toString() == text }?.let { return it }
            check(SystemClock.uptimeMillis() < end) {
                "\"$text\" is not on the screen, but ${root?.all()?.mapNotNull { it.text }?.toList()}"
            }
            SystemClock.sleep(POLL_MS)
        }
    }

    /** Presses the button with this text in the window that is in front. */
    fun click(text: String) {
        val button = generateSequence(waitForText(text)) { it.parent }.first { it.isClickable }
        check(button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "\"$text\" could not be pressed" }
    }

    // Compose does not answer Android's own search by text.
    private fun AccessibilityNodeInfo.all(): Sequence<AccessibilityNodeInfo> =
        sequence {
            yield(this@all)
            for (index in 0 until childCount) getChild(index)?.let { yieldAll(it.all()) }
        }

    /** Fails when a control has no name for a screen reader or less than 48 x 48 dp to touch. */
    fun checkControls(widget: HostView) =
        onMain {
            val least = (48 * context.resources.displayMetrics.density).toInt() - 1
            val controls = widget.all().filter { it.isShown && it.isClickable && it !== widget }
            // A row at the end of the list may be cut off until it is scrolled.
            val small = controls.filter { it.width < least || it.height < least }
            val nameless =
                controls.filter { control ->
                    control.contentDescription.isNullOrBlank() &&
                        control.all().none { (it as? TextView)?.text?.isNotBlank() == true }
                }
            val names = { views: List<View> -> views.map { "${name(it)} ${it.width} x ${it.height}" } }
            check(small.isEmpty() && nameless.isEmpty()) {
                "too small: ${names(small)}, without a name: ${names(nameless)}"
            }
            check(controls.isNotEmpty()) { "the widget has no controls" }
        }

    /**
     * Fails when a text still ends in "…" after [OPEN_MS]; rows below the edge of the list can be
     * scrolled. A new widget first comes without its size, and then its title has two lines only.
     */
    fun checkNothingIsCutOff(widget: HostView) {
        val end = SystemClock.uptimeMillis() + OPEN_MS
        while (true) {
            val cut = onMain { widget.cutOff().map { "${name(it)} \"${it.text}\"" } }
            if (cut.isEmpty()) return
            check(SystemClock.uptimeMillis() < end) { "cut off: $cut" }
            SystemClock.sleep(POLL_MS)
        }
    }

    private fun HostView.cutOff(): List<TextView> =
        all()
            .filterIsInstance<TextView>()
            .filter { text ->
                val lines = text.layout
                text.isShown && lines != null && lines.getEllipsisCount(lines.lineCount - 1) > 0
            }

    private fun name(view: View) =
        if (view.id == View.NO_ID) view.javaClass.simpleName else view.resources.getResourceEntryName(view.id)

    fun removeWidget(widget: HostView) =
        onMain {
            screen.removeView(widget)
            host.deleteAppWidgetId(widget.appWidgetId)
        }

    fun <T> onMain(work: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(work) }
        return result!!.getOrThrow()
    }

    /** Waits until [ready] holds on the main thread; otherwise fails with a picture and the state of [view]. */
    fun waitFor(
        what: String,
        view: HostView,
        timeoutMs: Long = WAIT_MS,
        ready: () -> Boolean,
    ) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (!onMain(ready)) {
            onMain { view.failure }?.let { fail("Android shows its error view instead of $what", view, it) }
            if (SystemClock.uptimeMillis() > end) fail("no $what after $timeoutMs ms", view)
            SystemClock.sleep(POLL_MS)
        }
    }

    fun fail(
        message: String,
        view: HostView,
        cause: Throwable? = null,
    ): Nothing {
        val picture = screenshot("failed-widget-${view.appWidgetId}")
        val problems = transactionProblems().ifEmpty { listOf("none") }.joinToString("\n  ")
        throw AssertionError(
            "$message.\nWidget: ${onMain {
                view.describe()
            }}\nPicture: $picture\nTransfer errors in the log:\n  $problems",
            cause,
        )
    }

    /** What Android logs when something was too large to send, since this home screen was started. */
    fun transactionProblems(): List<String> =
        log().filter { line -> TRANSFER_ERRORS.any { line.contains(it, ignoreCase = true) } }

    /** Everything Android and all apps have logged since this home screen was started. */
    fun log(): List<String> {
        val log = shell("logcat -d -v brief -T $started")
        // Without this, a log that could not be read would look like one without errors.
        check("$MARK $started" in log) { "the test could not read Android's log: ${log.take(LOG_START)}" }
        return log.lines()
    }

    /** Touches the middle of [target] like a finger. */
    fun tap(target: View) {
        // Android refuses touches while a window of another app, such as a starting one, is in front.
        val end = SystemClock.uptimeMillis() + OPEN_MS
        while (!onMain { activity.hasWindowFocus() }) {
            check(SystemClock.uptimeMillis() < end) {
                val front = shell("dumpsys window").lines().filter { "mCurrentFocus" in it || "mFocusedApp" in it }
                "the home screen did not come to the front within $OPEN_MS ms, but ${front.map(String::trim)}"
            }
            SystemClock.sleep(POLL_MS)
        }
        val (x, y) =
            onMain {
                val at = IntArray(2).also(target::getLocationOnScreen)
                at[0] + target.width / 2f to at[1] + target.height / 2f
            }
        val down = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + TAP_MS).forEach { (action, time) ->
            val event = MotionEvent.obtain(down, time, action, x, y, 0)
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
    }

    /** Saved outside the app, because Android deletes the app's files with it after the tests. */
    fun screenshot(name: String): String {
        instrumentation.waitForIdleSync()
        // The last picture of the app may still be on its way to the screen.
        SystemClock.sleep(SETTLE_MS)
        val file = "$PICTURES/$name.png"
        shell("screencap -p $file")
        return file
    }

    override fun close() {
        onMain {
            host.stopListening()
            ids.forEach(host::deleteAppWidgetId)
            activity.finish()
        }
        host.deleteHost()
    }

    /** Runs with the rights of adb. Android splits the command at spaces and knows no quotes. */
    private fun shell(command: String): String {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
    }

    /** Android's widget view, which also remembers what the test wants to know. */
    class HostView(
        context: Context,
    ) : AppWidgetHostView(context) {
        var updates = 0
            private set
        var failure: Throwable? = null
            private set

        val list: ListView? get() = findViewById(R.id.widget_list)
        val rows: Int get() = list?.takeIf { it.visibility == VISIBLE }?.adapter?.count ?: 0

        override fun updateAppWidget(remoteViews: RemoteViews?) {
            super.updateAppWidget(remoteViews)
            if (remoteViews != null) updates++
        }

        // Android asks for it only when it could not show the widget.
        override fun getErrorView(): View {
            failure = IllegalStateException("Android could not show the widget; the log says why")
            return super.getErrorView()
        }

        fun text(id: Int): String? = findViewById<TextView>(id)?.takeIf { it.isShown }?.text?.toString()

        /** The visible rows whose text has arrived, from top to bottom. */
        fun shownRows(): List<View> =
            list
                ?.let { list -> List(list.childCount, list::getChildAt) }
                .orEmpty()
                .filter { !it.findViewById<TextView>(R.id.article_title)?.text.isNullOrEmpty() }

        fun describe(): String {
            val titles = shownRows().map { it.findViewById<TextView>(R.id.article_title).text.take(TITLE_START) }
            return "id $appWidgetId, $updates updates, $rows rows, range ${text(R.id.widget_range)}, " +
                "error view ${failure != null}, shown $isShown, visible: $titles, views: ${names(this)}"
        }

        private fun names(view: View): String =
            view.javaClass.simpleName +
                (if (view.visibility == VISIBLE) "" else " (hidden)") +
                if (view is ViewGroup) List(view.childCount) { names(view.getChildAt(it)) }.toString() else ""
    }

    private fun View.all(): List<View> =
        listOf(this) + if (this is ViewGroup) List(childCount) { getChildAt(it).all() }.flatten() else emptyList()

    private class Host(
        context: Context,
    ) : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(
            context: Context,
            appWidgetId: Int,
            appWidget: AppWidgetProviderInfo?,
        ): AppWidgetHostView = HostView(context)
    }

    companion object {
        /** emulator-test.sh prints the lines with this tag and fetches the folder. */
        private const val TAG = "WidgetTrial"
        private const val PICTURES = "/data/local/tmp/widget-test"
        private const val HOST_ID = 4711
        private const val OPEN_MS = 60_000L

        // An emulator without help from the processor needs more than 30 seconds for a broadcast.
        private const val WAIT_MS = 120_000L
        private const val POLL_MS = 20L
        private const val TAP_MS = 60L
        private const val SETTLE_MS = 500L
        private const val TITLE_START = 30
        private const val LOG_START = 200
        private const val MARK = "home screen started"
        private val TRANSFER_ERRORS = listOf("TransactionTooLarge", "failed binder transaction")

        fun report(line: String) {
            Log.i(TAG, line)
        }
    }
}
