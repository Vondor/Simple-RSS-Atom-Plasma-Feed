// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.language.AppLanguage
import io.github.vondor.simplerssfeed.language.Languages

/** @param onChoose gets null for the same as the phone */
@Composable
internal fun LanguageScreen(
    onBack: () -> Unit,
    onChoose: (AppLanguage?) -> Unit,
) {
    val context = LocalContext.current
    // Read again when the app comes back: the phone's settings can change it, too.
    var chosen by remember(resumeCount()) { mutableStateOf(Languages.chosen(context)) }
    PageFrame(stringResource(R.string.app_language), onBack) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = SIDE).selectableGroup()) {
            (listOf(null) + AppLanguage.entries).forEach { language ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .wider()
                            .selectable(selected = language == chosen, role = Role.RadioButton) {
                                if (language != chosen) {
                                    chosen = language
                                    onChoose(language)
                                }
                            }.heightIn(min = 56.dp)
                            .padding(horizontal = BEYOND + 2.dp, vertical = 10.dp),
                ) {
                    Text(languageName(language), style = Styles.normal, modifier = Modifier.weight(1f))
                    RadioButton(
                        selected = language == chosen,
                        onClick = null,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Line()
            }
        }
    }
}

/** @param language null for the same as the phone */
@Composable
internal fun languageName(language: AppLanguage?): String =
    language?.ownName ?: stringResource(R.string.app_language_phone)
