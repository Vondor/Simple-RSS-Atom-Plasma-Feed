// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.refresh

import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateTest {
    private val a = "https://a.example/feed"
    private val b = "https://b.example/feed"
    private val settings = WidgetSettings(title = " News ", feeds = listOf(a, b))

    private fun article(
        title: String,
        time: Long,
    ) = Article(title, "Source", time, "", "https://example.org/$title")

    private fun loaded(vararg articles: Article) = FeedResult.Loaded(articles.toList())

    private val both =
        WidgetState().after(
            listOf(a, b),
            mapOf(a to loaded(article("A", 1)), b to loaded(article("B", 2))),
            1_000,
        )

    @Test
    fun startsWithTheWidgetsDefaults() {
        assertEquals(
            WidgetSettings("", 15, listOf("https://kde.org/announcements/index.xml"), emptyList()),
            WidgetSettings(),
        )
        assertEquals(listOf(a, b), WidgetSettings(feeds = listOf(a, "", b, " ", a)).feedsToLoad)
        val content = WidgetContent.of(WidgetSettings(), WidgetState())
        assertEquals(WidgetContent("", emptyList(), null, emptyList(), 1), content)
        assertFalse(content.allFeedsFailed)
    }

    @Test
    fun showsAllFeedsNewestFirst() {
        val content = WidgetContent.of(settings, both)
        assertEquals("News", content.title)
        assertEquals(listOf("B", "A"), content.articles.map { it.title })
        assertEquals(1_000L, content.lastUpdated)
        assertEquals(2, content.feedCount)
    }

    @Test
    fun aFeedThatFailsKeepsItsArticlesAndTheirTime() {
        val failure = FeedResult.Failed(LoadFailure.HttpStatus(500))
        val next = both.after(listOf(a, b), mapOf(a to loaded(article("New", 3)), b to failure), 2_000)
        assertEquals(KeptFeed(listOf(article("New", 3)), 2_000), next.kept[a])
        assertEquals(KeptFeed(listOf(article("B", 2)), 1_000), next.kept[b])
        val content = WidgetContent.of(settings, next)
        assertEquals(listOf("New", "B"), content.articles.map { it.title })
        assertEquals(2_000L, content.lastUpdated)
        assertEquals(listOf(FailedFeed(b, LoadFailure.HttpStatus(500))), content.failed)
        assertFalse(content.allFeedsFailed)
    }

    @Test
    fun whenAllFailTheOldTimeStays() {
        val failure = FeedResult.Failed(LoadFailure.NoConnection)
        val next = both.after(listOf(a, b), mapOf(a to failure, b to failure), 2_000)
        val content = WidgetContent.of(settings, next)
        assertTrue(content.allFeedsFailed)
        assertEquals(1_000L, content.lastUpdated)
        assertEquals(listOf("B", "A"), content.articles.map { it.title })
    }

    @Test
    fun aFeedThatAnswersWithoutArticlesHasNone() {
        val next = both.after(listOf(a, b), mapOf(a to loaded(), b to loaded()), 2_000)
        assertEquals(emptyList<Article>(), WidgetContent.of(settings, next).articles)
    }

    @Test
    fun changedSettingsActWithoutARefresh() {
        assertEquals(
            listOf("A"),
            WidgetContent.of(settings.copy(hiddenPatterns = listOf("^b$")), both).articles.map { it.title },
        )
        val without = WidgetContent.of(settings.copy(feeds = listOf(b)), both)
        assertEquals(listOf("B"), without.articles.map { it.title })
        assertEquals(1, without.feedCount)
        assertNull(WidgetContent.of(settings.copy(feeds = emptyList()), both).lastUpdated)
    }

    @Test
    fun aRemovedFeedIsForgotten() {
        assertEquals(setOf(b), both.only(listOf(b)).kept.keys)
        val failure = FeedResult.Failed(LoadFailure.NoAnswer)
        val failed = both.after(listOf(a, b), mapOf(a to failure, b to failure), 2_000)
        assertEquals(listOf(b), failed.only(listOf(b)).failed.map { it.url })
        assertEquals(setOf(b), both.after(listOf(b), mapOf(b to loaded()), 2_000).kept.keys)
        assertEquals(WidgetState(), both.after(emptyList(), emptyMap(), 2_000))
    }
}
