package com.aure.clustertune.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aure.clustertune.R

/**
 * Credits and licences. The FusionHUD credit is required by its GPL-3.0 section 7(b)
 * term (licenses/FusionHUD-ATTRIBUTION.md): do not remove or reword it.
 */
object Credits {
    const val FUSIONHUD_URL = "https://github.com/The412Banner/FusionHUD"
    const val FUSIONHUD_AUTHOR_URL = "https://github.com/The412Banner"
    const val FUSIONHUD_CREDIT =
        "FusionHUD © The412Banner — https://github.com/The412Banner/FusionHUD\n" +
            "Licensed under GPL-3.0 with an additional §7(b) attribution requirement."

    /** Bundled texts: asset file name (under `licenses/`) to display title. */
    val documents: List<Pair<String, String>> = listOf(
        "FusionHUD-ATTRIBUTION.md" to "FusionHUD attribution terms",
        "GPL-3.0.txt" to "GNU General Public License, version 3",
        "LICENSE" to "ClusterTune MIT License",
        "Apache-2.0.txt" to "Apache License, version 2.0",
        "THIRD_PARTY_NOTICES" to "Third-party notices",
    )

    fun readDocument(context: Context, fileName: String): String =
        runCatching {
            context.assets.open("licenses/$fileName").bufferedReader().use { it.readText() }
        }.getOrDefault("")
}

@Composable
fun CreditsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var expanded by remember { mutableStateOf<String?>(null) }

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.credits_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            TextButton(onClick = onBack) { Text(stringResource(R.string.settings_done)) }
        }

        Text(
            text = Credits.FUSIONHUD_CREDIT,
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { open(Credits.FUSIONHUD_URL) }) {
                Text(stringResource(R.string.credits_fusionhud_project))
            }
            TextButton(onClick = { open(Credits.FUSIONHUD_AUTHOR_URL) }) {
                Text(stringResource(R.string.credits_fusionhud_author))
            }
        }
        Text(
            text = stringResource(R.string.credits_license_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Credits.documents.forEach { (fileName, title) ->
            val isOpen = expanded == fileName
            TextButton(onClick = { expanded = if (isOpen) null else fileName }) {
                Text(
                    text = (if (isOpen) "▾ " else "▸ ") + title,
                    modifier = Modifier.fillMaxWidth(),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (isOpen) {
                val text = remember(fileName) { Credits.readDocument(context, fileName) }
                Text(
                    text = text.ifEmpty { stringResource(R.string.credits_document_missing) },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
