// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.MainActivity
import io.github.vondor.simplerssfeed.PhoneLanguage
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.data.WidgetStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import java.util.Calendar

/** The whole app with invented widgets instead of the phone's, and no network. */
internal class OpenedApp(
    private val rule: ComposeTestRule,
) : AutoCloseable {
    val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.noBackupFilesDir, "test-app").apply { deleteRecursively() }
    var store = WidgetStore(folder)
        private set
    val widgets = InventedWidgets()
    val refreshes = NotedRefreshes()
    private var scenario: ActivityScenario<MainActivity>? = null

    init {
        PhoneLanguage.reset()
        AppParts.create = { AppParts(store, widgets, refreshes) }
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        // Emulators have a hardware keyboard, and then Android shows none on the screen.
        shell("settings put secure show_ime_with_hard_keyboard 1")
        shell("mkdir -p $PICTURES")
    }

    fun open(intent: Intent = Intent(context, MainActivity::class.java)) {
        closeWindow()
        scenario = ActivityScenario.launch(intent)
        rule.waitForIdle()
    }

    fun closeWindow() {
        scenario?.close()
        scenario = null
    }

    fun onActivity(work: (MainActivity) -> Unit) = checkNotNull(scenario).onActivity(work)

    /** What Android does when it needs memory: the window goes, its saved state comes back. */
    fun recreate() = checkNotNull(scenario).recreate()

    fun leaveToHomeScreen() = checkNotNull(scenario).moveToState(androidx.lifecycle.Lifecycle.State.CREATED)

    fun comeBack() = checkNotNull(scenario).moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)

    /** Reads the files as after a start of the app. */
    fun restartStorage() =
        stored {
            store.close()
            store = WidgetStore(folder)
        }

    /** Puts a widget on the invented home screen, refreshed at [at]. */
    fun addWidget(
        id: Int,
        title: String,
        feeds: Map<String, FeedResult<LoadFailure>>,
        at: Long = System.currentTimeMillis(),
        hidden: List<String> = emptyList(),
    ) = stored {
        store.updateSettings(id) { WidgetSettings(title, 15, feeds.keys.toList(), hidden) }
        store.storeRefresh(id, feeds.keys.toList(), feeds, at)
        widgets.ids += id
    }

    fun settings(id: Int): WidgetSettings = stored { store.settings(id) }

    /**
     * Uses the storage while the screens go on. Blocking the test's thread instead can last
     * forever: a screen that reads holds the storage until that thread lets it continue.
     */
    private fun <T> stored(work: suspend () -> T): T {
        val result = CoroutineScope(Dispatchers.IO).async { work() }
        waitUntil { result.isCompleted }
        return runBlocking { result.await() }
    }

    fun text(
        id: Int,
        vararg values: Any,
    ): String = context.getString(id, *values)

    /** Also waits while Android builds the window anew after a change of its looks. */
    fun waitFor(matcher: SemanticsMatcher) =
        rule.waitUntil("a node that ${matcher.description}", WAIT_MS) {
            try {
                rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
            } catch (_: IllegalStateException) {
                false
            }
        }

    fun waitForText(
        id: Int,
        vararg values: Any,
    ) = waitFor(hasText(text(id, *values)))

    /**
     * Waits until the list on the screen has the text, then goes back to its top.
     * A list builds only what fits on the screen, so [waitFor] misses what is further down.
     */
    fun waitInList(matcher: SemanticsMatcher) {
        val list = rule.onNode(hasScrollToNodeAction())
        rule.waitUntil("a list with a node that ${matcher.description}", WAIT_MS) {
            try {
                list.performScrollToNode(matcher)
                true
            } catch (_: AssertionError) {
                false
            } catch (_: IllegalStateException) {
                false
            }
        }
        list.performScrollToIndex(0)
    }

    /** Waits for something that is not on the screen, such as a file. */
    fun waitUntil(ready: () -> Boolean) = rule.waitUntil(WAIT_MS, ready)

    fun button(id: Int) = hasClickAction() and (hasText(text(id)) or hasContentDescription(text(id)))

    /** Every control has a name for a screen reader and at least 48 x 48 dp to touch. */
    fun checkControls() {
        val controls = rule.onAllNodes(hasClickAction() or hasSetTextAction()).fetchSemanticsNodes()
        assertEquals(
            "controls without a name",
            emptyList<String>(),
            controls.filter { name(it).isBlank() }.map { "$it" },
        )
        val screen =
            rule
                .onAllNodes(
                    androidx.compose.ui.test
                        .isRoot(),
                ).fetchSemanticsNodes()
                .last()
                .boundsInRoot
        // Not the rule's: it is from before a test changed the phone.
        val least = with(controls.first().layoutInfo.density) { TOUCH.toPx() } - 1
        val small =
            controls
                // A row cut off by the edge of the screen has its full size once it is scrolled there.
                .filter {
                    it.boundsInRoot.run {
                        top > screen.top && bottom < screen.bottom &&
                            it.size.height <= height + 1
                    }
                }.filter { it.touchBoundsInRoot.run { width < least || height < least } }
        assertEquals("controls that are too small", emptyList<String>(), small.map { name(it) + it.touchBoundsInRoot })
    }

    /** Fails when a text on the page ends too early. What is typed can be scrolled inside its field. */
    fun checkNothingIsCutOff() {
        val texts =
            rule
                .onAllNodes(
                    SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and !hasSetTextAction(),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes()
        assertTrue("no text on the page", texts.isNotEmpty())
        val cut =
            rule.runOnIdle {
                texts.filter { node ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
                    layouts.any(::isCutOff)
                }
            }
        assertEquals("cut off", emptyList<String>(), cut.map { name(it) })
    }

    /**
     * Not hasVisualOverflow: it compares the text's place with the width that the
     * text might have used, and so holds for every text that is shorter than its line.
     */
    private fun isCutOff(text: TextLayoutResult): Boolean =
        text.didOverflowHeight ||
            (0 until text.lineCount).any {
                text.isLineEllipsized(it) || text.getLineRight(it) - text.getLineLeft(it) > text.size.width + 1
            }

    private fun name(node: SemanticsNode): String {
        val config = node.config
        val texts = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        return (texts + config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).joinToString(" ")
    }

    /** Taken with the emulator's own command, so the status bar and the keyboard are on it. */
    fun picture(name: String) {
        rule.waitForIdle()
        // The last frame and a moving keyboard may still be on their way to the screen.
        SystemClock.sleep(SETTLE_MS)
        shell("screencap -p $PICTURES/$name.png")
    }

    override fun close() {
        scenario?.close()
        AppParts.create = AppParts::ofPhone
        stored { store.close() }
        folder.deleteRecursively()
    }

    companion object {
        val targetContext: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

        /** Runs with the rights of adb. Android splits the command at spaces and knows no quotes. */
        fun shell(command: String): String =
            ParcelFileDescriptor
                .AutoCloseInputStream(
                    InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
                ).bufferedReader()
                .use { it.readText() }

        /** emulator-test.sh fetches this folder. */
        private const val PICTURES = "/data/local/tmp/widget-test"
        private const val WAIT_MS = 20_000L
        private const val SETTLE_MS = 700L

        val anyList = hasScrollAction()

        /** The articles of the approved pictures. */
        fun morningNews(): Map<String, FeedResult<LoadFailure>> =
            mapOf(
                "https://kde.org/announcements/index.xml" to
                    loaded(
                        "KDE Announcements",
                        "Plasma 6.6 released with many small fixes" to "29.12.2026 04:10",
                        "KDE Gear bug fix update available" to "28.12.2026 18:00",
                    ),
                "https://daily.example.org/rss" to
                    loaded(
                        "Example Daily",
                        "City library opens on Sundays from January" to "29.12.2026 03:55",
                        "New night train between two capitals announced" to "28.12.2026 21:12",
                        "Volunteers map every bench in the old town" to "28.12.2026 15:45",
                    ),
                "https://garden.example.org/atom.xml" to
                    loaded(
                        "Garden Notes",
                        "How to grow tomatoes on a north-facing balcony" to "29.12.2026 02:30",
                        "Winter care for lemon trees" to "28.12.2026 12:05",
                    ),
                "https://example.org/feed" to
                    loaded(
                        "Kitchen Letter",
                        "Ten quick soups for cold evenings" to "28.12.2026 17:20",
                        "Bread without kneading: what really matters" to "28.12.2026 09:40",
                    ),
            )

        fun loaded(
            source: String,
            vararg articles: Pair<String, String>,
        ) = FeedResult.Loaded(
            articles.mapIndexed { index, (title, date) ->
                val address = source.lowercase().replace(' ', '-')
                Article(title, source, time(date), "", "https://$address.example.org/article-$index")
            },
        )

        /** @param text day.month.year hour:minute on this phone's clock */
        fun time(text: String): Long {
            val (day, month, year, hour, minute) = text.split('.', ' ', ':').map { it.toInt() }
            // Without clear() it would keep the milliseconds of now.
            return Calendar.getInstance().run {
                clear()
                set(year, month - 1, day, hour, minute, 0)
                timeInMillis
            }
        }
    }
}

internal class InventedWidgets : HomeWidgets {
    @Volatile
    var ids = emptyList<Int>()

    @Volatile
    override var canAdd = true
    var asked = 0

    override fun ids(): List<Int> = ids

    override fun add(): Boolean {
        asked++
        return true
    }
}

internal class NotedRefreshes : Refreshes {
    val asked = mutableListOf<Int>()
    val changed = mutableListOf<Int>()

    override fun refreshNow(widgetId: Int) {
        asked += widgetId
    }

    override fun settingsChanged(widgetId: Int) {
        changed += widgetId
    }
}
