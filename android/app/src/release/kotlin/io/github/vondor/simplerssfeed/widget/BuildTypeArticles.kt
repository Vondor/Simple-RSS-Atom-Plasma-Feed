// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

/** A release never shows test articles. */
internal val buildTypeArticles = ArticleSource { _, _ -> WidgetContent(title = "", articles = emptyList()) }
