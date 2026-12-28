package com.example.ui.screens

import android.content.Intent
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.model.OsmBusiness
import com.example.data.model.UiState
import com.example.data.model.WebsiteRequirements
import com.example.data.model.WebsiteThemeStyle
import com.example.data.util.BusinessUtils
import com.example.ui.components.ContextualTopBar
import com.example.ui.components.MonoCountBadge
import com.example.ui.theme.MonoBadgeTextStyle
import java.nio.charset.StandardCharsets

@Composable
fun BuildWebsiteScreen(
    business: OsmBusiness,
    requirements: WebsiteRequirements,
    generationState: UiState<String>,
    streamedCharCount: Int,
    onTaglineChange: (String) -> Unit,
    onServicesChange: (String) -> Unit,
    onExtraNotesChange: (String) -> Unit,
    onThemeChange: (WebsiteThemeStyle) -> Unit,
    onGenerateHtml: () -> Unit,
    onNotify: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showSourceCode by remember { mutableStateOf(false) }

    val generatedHtml = (generationState as? UiState.Success)?.data
    val isGenerating = generationState is UiState.Loading

    // Zero-permission Storage Access Framework file download
    val saveHtmlLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null && !generatedHtml.isNullOrBlank()) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(generatedHtml.toByteArray(StandardCharsets.UTF_8))
                }
                onNotify("Saved ${BusinessUtils.safeFileSlug(business.name)}")
            } catch (e: Exception) {
                onNotify("Could not save file: ${e.localizedMessage ?: "unknown error"}")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        ContextualTopBar(
            title = "Build Website",
            subtitle = business.name,
            onBack = onBack,
            trailing = {
                MonoCountBadge(
                    text = when {
                        isGenerating -> "${streamedCharCount}c"
                        !generatedHtml.isNullOrBlank() -> "HTML Ready"
                        else -> "Single File"
                    }
                )
            }
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Requirements form card
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Client Requirements",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Verified info from OpenStreetMap (${business.category.label}, ${business.city}${if (business.phone.isNotBlank()) ", ${business.phone}" else ""}) is included automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = requirements.tagline,
                            onValueChange = onTaglineChange,
                            label = { Text("Tagline or Short Description") },
                            placeholder = { Text("e.g. Freshly baked sourdough every morning") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("website_tagline_input")
                        )

                        OutlinedTextField(
                            value = requirements.servicesOrMenu,
                            onValueChange = onServicesChange,
                            label = { Text("Services, Products, or Menu Items") },
                            placeholder = { Text("List real offerings requested by the client...") },
                            minLines = 3,
                            maxLines = 6,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("website_services_input")
                        )

                        OutlinedTextField(
                            value = requirements.extraNotes,
                            onValueChange = onExtraNotesChange,
                            label = { Text("Extra Notes (optional)") },
                            placeholder = { Text("Booking rules, delivery areas, languages, etc.") },
                            minLines = 2,
                            maxLines = 4,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("website_notes_input")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Color Style",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                WebsiteThemeStyle.entries.forEach { style ->
                                    FilterChip(
                                        selected = requirements.themeStyle == style,
                                        onClick = { onThemeChange(style) },
                                        label = { Text(style.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier.testTag("theme_chip_${style.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = onGenerateHtml,
                            enabled = !isGenerating,
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("generate_html_button")
                        ) {
                            if (isGenerating) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Generating HTML ($streamedCharCount chars)...")
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (generatedHtml.isNullOrBlank()) {
                                        stringResource(R.string.action_generate_html)
                                    } else {
                                        "Regenerate Website HTML"
                                    }
                                )
                            }
                        }
                    }
                }

                if (generationState is UiState.Error) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = generationState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                if (!generatedHtml.isNullOrBlank()) {
                    // Preview / Source Card
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Generated Website",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = !showSourceCode,
                                        onClick = { showSourceCode = false },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text("Preview") },
                                        modifier = Modifier.testTag("preview_tab_button")
                                    )
                                    FilterChip(
                                        selected = showSourceCode,
                                        onClick = { showSourceCode = true },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text("HTML") },
                                        modifier = Modifier.testTag("source_tab_button")
                                    )
                                }
                            }

                            if (!showSourceCode) {
                                val sanitizedPreview = remember(generatedHtml) {
                                    BusinessUtils.sanitizeHtmlForPreview(generatedHtml)
                                }
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            settings.javaScriptEnabled = false
                                            settings.allowFileAccess = false
                                            settings.allowContentAccess = false
                                            settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                            settings.loadWithOverviewMode = true
                                            settings.useWideViewPort = true
                                            webViewClient = object : android.webkit.WebViewClient() {
                                                override fun shouldOverrideUrlLoading(
                                                    view: WebView?,
                                                    request: android.webkit.WebResourceRequest?
                                                ): Boolean = true
                                            }
                                        }
                                    },
                                    update = { webView ->
                                        webView.loadDataWithBaseURL(
                                            null,
                                            sanitizedPreview,
                                            "text/html",
                                            "UTF-8",
                                            null
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(380.dp)
                                        .clip(MaterialTheme.shapes.medium)
                                )
                            } else {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(300.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            text = generatedHtml,
                                            style = MonoBadgeTextStyle,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(generatedHtml))
                                        onNotify("HTML copied to clipboard")
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("copy_html_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_copy_html))
                                }
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "${business.name} Website HTML")
                                                putExtra(Intent.EXTRA_TEXT, generatedHtml)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share website HTML"))
                                        } catch (_: Exception) {
                                            onNotify("No app available to share HTML.")
                                        }
                                    },
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("share_html_button")
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_share_html))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!generatedHtml.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .align(Alignment.CenterHorizontally)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            saveHtmlLauncher.launch(BusinessUtils.safeFileSlug(business.name))
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("download_html_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_download_html),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}
