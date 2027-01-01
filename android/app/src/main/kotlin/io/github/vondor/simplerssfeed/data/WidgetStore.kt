// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import io.github.vondor.simplerssfeed.core.list.ArticleList
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.core.refresh.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import java.io.File
import java.io.IOException

/**
 * Settings and last good articles of every home screen widget, in one folder
 * per widget named after its number. The folder lives as long as the widget.
 *
 * There may be only one store per folder in the app: use [of]. Every function
 * may be called from any thread. An [IOException], for example on a full
 * phone, goes to the caller; no file is left half written then.
 */
class WidgetStore internal constructor(
    private val folder: File,
    /** Whether Android has this widget. Nothing is ever stored for one that was removed. */
    private val known: (Int) -> Boolean = { true },
) {
    // One for all widgets: only files are read and written under it, never the network.
    private val lock = Mutex()
    private val open = HashMap<Int, WidgetFiles>()

    private val changeCount = MutableStateFlow(0)

    /** Another number after every change of any widget, also after a refresh without news: time to read again. */
    val changes: StateFlow<Int> = changeCount.asStateFlow()

    /** Whether Android has this widget. */
    internal fun isWidget(widgetId: Int): Boolean = known(widgetId)

    /** Whether there is anything about this widget yet; a new one has nothing. */
    internal fun isStored(widgetId: Int): Boolean = folderOf(widgetId).isDirectory

    /**
     * The widget's settings; a new widget gets the defaults and its folder. A
     * widget that was removed has no feeds, so nothing is loaded for it.
     */
    suspend fun settings(widgetId: Int): WidgetSettings = locked { files(widgetId)?.settings() ?: REMOVED }

    /**
     * Changes the settings and returns them. The articles of a feed that is gone
     * are deleted. For a widget that was removed nothing is stored.
     */
    suspend fun updateSettings(
        widgetId: Int,
        change: (WidgetSettings) -> WidgetSettings,
    ): WidgetSettings =
        locked {
            val files = files(widgetId) ?: return@locked change(REMOVED)
            files.settings()
            val settings = files.settings.updateData { StoredSettings(change(it.orDefaults())) }.orDefaults()
            files.updateState { it.only(settings.feedsToLoad) }
            files.forgetBroken()
            changeCount.update { it + 1 }
            settings
        }

    /** What the widget shows now. */
    suspend fun content(widgetId: Int): WidgetContent =
        locked {
            files(widgetId)?.content() ?: WidgetContent.of(REMOVED, WidgetState())
        }

    /**
     * Stores the [results] of loading [urls] and returns what the widget shows
     * then. They are dropped when the widget's feeds have changed in the
     * meantime, as the change starts a refresh of its own. Null when the widget
     * is gone; its folder is not made again.
     */
    suspend fun storeRefresh(
        widgetId: Int,
        urls: List<String>,
        results: Map<String, FeedResult<LoadFailure>>,
        now: Long,
    ): WidgetContent? =
        locked {
            if (!folderOf(widgetId).isDirectory) return@locked null
            val files = files(widgetId) ?: return@locked null
            val settings = files.settings()
            if (settings.feedsToLoad == urls) {
                val short = results.mapValues { (_, result) -> result.shortened(settings.hiddenPatterns) }
                files.updateState { it.after(urls, short, now) }
            }
            changeCount.update { it + 1 }
            files.content()
        }

    /** Deletes everything about a widget that was removed. */
    suspend fun remove(widgetId: Int) = locked { delete(widgetId) }

    /**
     * Deletes the folders of widgets that do not exist any more, for when
     * Android did not tell the app about a removal.
     *
     * @param widgetIds every widget there is, of every kind the app has
     */
    suspend fun removeAllExcept(widgetIds: Set<Int>) =
        locked {
            folder
                .list()
                .orEmpty()
                .mapNotNull { name -> name.toIntOrNull()?.takeIf { it.toString() == name } }
                .filter { it !in widgetIds }
                .forEach { delete(it) }
        }

    /** Lets go of all files, so that another store can open them. */
    internal suspend fun close() =
        locked {
            open.values.forEach { it.close() }
            open.clear()
        }

    /** Runs to its end even if the caller is cancelled, so a widget is never half deleted. */
    private suspend fun <T> locked(block: suspend () -> T): T {
        // Queued in the order of the calls, before the thread changes: who reads after a write gets what was written.
        lock.lock()
        return withContext(NonCancellable + Dispatchers.IO) {
            // Let go of here and not by the caller, whose thread may itself be waiting for the lock.
            try {
                block()
            } finally {
                lock.unlock()
            }
        }
    }

    private fun folderOf(widgetId: Int) = File(folder, widgetId.toString())

    /** Null when the widget was removed. */
    private fun files(widgetId: Int): WidgetFiles? {
        val widgetFolder = folderOf(widgetId)
        if (!widgetFolder.isDirectory) {
            if (!known(widgetId)) return null
            if (!widgetFolder.mkdirs()) throw IOException("cannot make the widget's folder")
        }
        return open.getOrPut(widgetId) { WidgetFiles(widgetFolder) }
    }

    private suspend fun delete(widgetId: Int) {
        open.remove(widgetId)?.close()
        val widgetFolder = folderOf(widgetId)
        if (!widgetFolder.deleteRecursively()) throw IOException("cannot delete the widget's folder")
    }

    companion object {
        private val REMOVED = WidgetSettings(feeds = emptyList())

        @Volatile
        private var instance: WidgetStore? = null

        /** The app's store. Its folder is one that Android never backs up or copies to a new phone. */
        fun of(context: Context): WidgetStore =
            instance ?: synchronized(this) {
                instance ?: open(context.applicationContext).also { instance = it }
            }

        private fun open(context: Context): WidgetStore {
            val manager = AppWidgetManager.getInstance(context)
            // Android forgets a widget before it tells the app, and never gives its number to another one.
            return WidgetStore(File(context.noBackupFilesDir, "widgets")) { manager.getAppWidgetInfo(it) != null }
        }
    }
}

private fun <E> FeedResult<E>.shortened(hiddenPatterns: List<String>): FeedResult<E> =
    when (this) {
        is FeedResult.Loaded -> FeedResult.Loaded(ArticleList.shortened(articles, hiddenPatterns))
        is FeedResult.Failed -> this
    }

private fun StoredSettings?.orDefaults() = this?.toSettings() ?: WidgetSettings()

/** The two files of one widget. */
private class WidgetFiles(
    folder: File,
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val brokenSettings = File(folder, "settings.json.bad")

    val settings =
        store(
            File(folder, "settings.json"),
            StoredSettings.serializer(),
            StoredSettings(WidgetSettings()),
            // Kept for whoever wants to save something from it, until the user has set the widget up again.
            keepBroken = { it.copyTo(brokenSettings, overwrite = true) },
        )
    private val articles =
        store(
            File(folder, "articles.json"),
            StoredArticles.serializer(),
            StoredArticles(WidgetState()),
            // They are loaded again, and a copy would outlive the feeds they came from.
            keepBroken = {},
        )

    /** Written down on first use, so a widget keeps its feeds if a later version has other defaults. */
    suspend fun settings(): WidgetSettings =
        (settings.data.first() ?: settings.updateData { it ?: StoredSettings(WidgetSettings()) }).orDefaults()

    suspend fun updateState(change: (WidgetState) -> WidgetState) {
        articles.updateData { before ->
            val state = before?.toState() ?: WidgetState()
            val changed = change(state)
            if (changed == state) before else StoredArticles(changed)
        }
    }

    suspend fun content(): WidgetContent =
        WidgetContent.of(settings(), articles.data.first()?.toState() ?: WidgetState())

    /** Deletes the copies of damaged files: also that of the articles, which earlier versions made. */
    fun forgetBroken() {
        brokenSettings.delete()
        File(brokenSettings.parentFile, "articles.json.bad").delete()
    }

    /** Ends when nothing is written any more. */
    suspend fun close() = scope.coroutineContext.job.cancelAndJoin()

    private fun <T : Stored> store(
        file: File,
        serializer: KSerializer<T>,
        defaults: T,
        keepBroken: (File) -> Unit,
    ): DataStore<T?> =
        DataStoreFactory.create(
            serializer = StoredSerializer(serializer),
            corruptionHandler =
                ReplaceFileCorruptionHandler {
                    keepBroken(file)
                    defaults
                },
            scope = scope,
            produceFile = { file },
        )
}
