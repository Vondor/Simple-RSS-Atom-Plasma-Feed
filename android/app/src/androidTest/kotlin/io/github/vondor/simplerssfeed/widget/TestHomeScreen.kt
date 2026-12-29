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
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.MainActivity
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
        report("$MARK $started")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("mkdir -p $PICTURES")
        shell("appwidget grantbind --package ${context.packageName} --user 0")
        activity =
            instrumentation.startActivitySync(
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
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
     */
    fun addWidget(
        settings: WidgetSettings? = WidgetSettings(feeds = emptyList()),
        widthDp: Int = 360,
        heightDp: Int = 520,
        gravity: Int = Gravity.CENTER,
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
        val density = context.resources.displayMetrics.density
        return onMain {
            val view = host.createView(activity, id, info) as HostView
            val size = FrameLayout.LayoutParams((widthDp * density).toInt(), (heightDp * density).toInt(), gravity)
            screen.addView(view, size)
            view.updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
            view
        }.also {
            // Without its list connected, Android's part here would crash when the widget is removed soon after.
            waitFor("the widget's first content", it) { it.updates > 0 && ArticleListService.loadsOf(id) > 0 }
        }
    }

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
        timeoutMs: Long = 30_000,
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
                "error view ${failure != null}, visible: $titles, views: ${names(this)}"
        }

        private fun names(view: View): String =
            view.javaClass.simpleName +
                if (view is ViewGroup) List(view.childCount) { names(view.getChildAt(it)) }.toString() else ""
    }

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
        private const val POLL_MS = 20L
        private const val OPEN_MS = 30_000L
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
