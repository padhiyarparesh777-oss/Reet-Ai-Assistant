package com.reet.reetu2.ui.image

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.reet.reetu2.core.AspectRatio
import com.reet.reetu2.core.ImageQuality
import com.reet.reetu2.core.ImageStyle
import com.reet.reetu2.ui.chat.modelFor
import com.reet.reetu2.ui.components.BannerBar
import com.reet.reetu2.ui.components.EmptyState
import com.reet.reetu2.ui.components.SectionHeader
import com.reet.reetu2.ui.components.SimpleTopBar
import com.reet.reetu2.vm.ImageViewModel
import java.io.File

@Composable
fun ImageGenScreen(
    viewModel: ImageViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshConfig() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SimpleTopBar(
            title = "Create image",
            onBack = onBack,
            actions = {
                IconButton(onClick = onOpenLibrary) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = "Open library")
                }
            },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            if (!state.configured) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Image generation is not configured",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            "Connect an image-capable API (OpenAI Images or your own endpoint) in Settings. " +
                                "Nothing is generated or simulated until then.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        TextButton(onClick = onOpenSettings) { Text("Open image settings") }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            OutlinedTextField(
                value = state.prompt,
                onValueChange = viewModel::setPrompt,
                label = { Text("Describe the image") },
                placeholder = { Text("A cozy reading nook by a rainy window, warm lamp light…") },
                minLines = 3,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            SectionHeader("Style")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                ImageStyle.entries.forEach { style ->
                    FilterChip(
                        selected = state.style == style,
                        onClick = { viewModel.setStyle(style) },
                        label = { Text(style.label) },
                    )
                }
            }

            SectionHeader("Aspect ratio")
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                AspectRatio.entries.forEach { ratio ->
                    FilterChip(
                        selected = state.aspect == ratio,
                        onClick = { viewModel.setAspect(ratio) },
                        label = { Text(ratio.label) },
                    )
                }
            }

            SectionHeader("Quality")
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ImageQuality.entries.forEach { quality ->
                    FilterChip(
                        selected = state.quality == quality,
                        onClick = { viewModel.setQuality(quality) },
                        label = { Text(quality.label) },
                    )
                }
            }

            state.error?.let { error ->
                BannerBar(
                    message = error,
                    onDismiss = viewModel::dismissError,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            state.message?.let { message ->
                BannerBar(
                    message = message,
                    onDismiss = viewModel::dismissMessage,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = viewModel::generate,
                    enabled = !state.generating && state.prompt.isNotBlank() && state.configured,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (state.generating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Generating…")
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.resultFile == null) "Generate" else "Regenerate")
                    }
                }
                if (state.providerLabel.isNotBlank() && state.providerLabel != "Not configured") {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        state.providerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val resultFile = state.resultFile
            if (resultFile != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        AsyncImage(
                            model = modelFor(resultFile),
                            contentDescription = state.resultPrompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(
                                    when (state.aspect) {
                                        AspectRatio.SQUARE -> 1f
                                        AspectRatio.LANDSCAPE -> 1.5f
                                        AspectRatio.PORTRAIT -> 2f / 3f
                                    },
                                )
                                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = viewModel::download) {
                                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Download")
                            }
                            TextButton(onClick = viewModel::share) {
                                Icon(Icons.Outlined.Share, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Share")
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = viewModel::saveToLibrary,
                                enabled = !state.savedToLibrary,
                            ) {
                                Text(if (state.savedToLibrary) "Saved" else "Save")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            } else if (!state.generating) {
                EmptyState(
                    title = "Your image will appear here",
                    message = "Prompts, style and size are sent to the image provider you configured. " +
                        "Usage is billed by that provider.",
                    modifier = Modifier.padding(vertical = 18.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
