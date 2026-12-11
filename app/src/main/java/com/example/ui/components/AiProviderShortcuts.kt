package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

data class AiProviderKeyLink(
    val providerName: String,
    val shortLabel: String,
    val keyPageUrl: String,
    val freeTier: Boolean,
    val tagKey: String
)

object AiProviderKeyDirectory {
    val allLinks: List<AiProviderKeyLink> = listOf(
        AiProviderKeyLink(
            providerName = "Gemini",
            shortLabel = "Gemini",
            keyPageUrl = "https://aistudio.google.com/apikey",
            freeTier = true,
            tagKey = "gemini"
        ),
        AiProviderKeyLink(
            providerName = "OpenAI",
            shortLabel = "OpenAI",
            keyPageUrl = "https://platform.openai.com/api-keys",
            freeTier = false,
            tagKey = "openai"
        ),
        AiProviderKeyLink(
            providerName = "OpenRouter",
            shortLabel = "OpenRouter",
            keyPageUrl = "https://openrouter.ai/keys",
            freeTier = true,
            tagKey = "openrouter"
        ),
        AiProviderKeyLink(
            providerName = "Hugging Face",
            shortLabel = "Hugging Face",
            keyPageUrl = "https://huggingface.co/settings/tokens",
            freeTier = true,
            tagKey = "huggingface"
        ),
        AiProviderKeyLink(
            providerName = "Grok AI (xAI)",
            shortLabel = "Grok xAI",
            keyPageUrl = "https://console.x.ai",
            freeTier = false,
            tagKey = "grok"
        ),
        AiProviderKeyLink(
            providerName = "Mistral API",
            shortLabel = "Mistral",
            keyPageUrl = "https://console.mistral.ai/api-keys",
            freeTier = true,
            tagKey = "mistral"
        ),
        AiProviderKeyLink(
            providerName = "Qwen AI",
            shortLabel = "Qwen",
            keyPageUrl = "https://dashscope.console.aliyun.com/apiKey",
            freeTier = true,
            tagKey = "qwen"
        ),
        AiProviderKeyLink(
            providerName = "Venice AI",
            shortLabel = "Venice",
            keyPageUrl = "https://venice.ai/settings/api",
            freeTier = false,
            tagKey = "venice"
        ),
        AiProviderKeyLink(
            providerName = "Ollama Cloud",
            shortLabel = "Ollama",
            keyPageUrl = "https://ollama.com/download",
            freeTier = true,
            tagKey = "ollama"
        )
    )

    fun findByProvider(providerName: String): AiProviderKeyLink? =
        allLinks.firstOrNull { it.providerName.equals(providerName, ignoreCase = true) }

    fun openKeyPage(context: Context, link: AiProviderKeyLink) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link.keyPageUrl))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Unable to open browser for ${link.shortLabel}: ${link.keyPageUrl}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

/**
 * Compact horizontally scrollable row of tiny one-tap API Key generation shortcuts
 * for all supported AI providers.
 */
@Composable
fun AiProviderKeyShortcutsStrip(
    isHighContrast: Boolean,
    modifier: Modifier = Modifier,
    highlightedProvider: String? = null
) {
    val context = LocalContext.current
    val labelColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(bottom = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Key,
                contentDescription = stringResource(R.string.api_key_shortcuts_header),
                tint = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.api_key_shortcuts_header),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = labelColor
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiProviderKeyDirectory.allLinks.forEach { link ->
                val isHighlighted = highlightedProvider != null &&
                    link.providerName.equals(highlightedProvider, ignoreCase = true)

                val containerColor = when {
                    isHighContrast && isHighlighted -> Color.Yellow
                    isHighContrast -> Color.Black
                    isHighlighted -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                }
                val contentColor = when {
                    isHighContrast && isHighlighted -> Color.Black
                    isHighContrast -> Color.White
                    isHighlighted -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                }
                val borderColor = when {
                    isHighContrast -> Color.White
                    isHighlighted -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = containerColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { AiProviderKeyDirectory.openKeyPage(context, link) }
                        .testTag("shortcut_api_key_${link.tagKey}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = link.shortLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                        if (link.freeTier) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (isHighContrast) Color.Yellow.copy(alpha = 0.25f)
                                        else Color(0xFF2E7D32).copy(alpha = 0.2f)
                                    )
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "FREE",
                                    fontSize = 7.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isHighContrast) Color.Yellow else Color(0xFF4CAF50)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Generate ${link.shortLabel} API key",
                            tint = contentColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tiny inline shortcut chip for the currently selected provider inside the API configuration modal.
 */
@Composable
fun ProviderKeyShortcutChip(
    providerName: String,
    isHighContrast: Boolean,
    modifier: Modifier = Modifier
) {
    val link = AiProviderKeyDirectory.findByProvider(providerName) ?: return
    val context = LocalContext.current

    val containerColor = if (isHighContrast) Color.Black else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    val contentColor = if (isHighContrast) Color.Yellow else MaterialTheme.colorScheme.onPrimaryContainer
    val borderColor = if (isHighContrast) Color.White else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable { AiProviderKeyDirectory.openKeyPage(context, link) }
            .testTag("modal_shortcut_key_${link.tagKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = if (link.providerName == "Ollama Cloud") {
                            "Get Ollama (Local / Cloud Setup)"
                        } else {
                            "Generate ${link.shortLabel} API Key"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    Text(
                        text = link.keyPageUrl.removePrefix("https://"),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = contentColor.copy(alpha = 0.78f)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Open ${link.shortLabel} API key page",
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
