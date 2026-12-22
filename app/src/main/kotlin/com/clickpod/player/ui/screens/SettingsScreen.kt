package com.clickpod.player.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.model.AudioFormatHelper
import com.clickpod.player.model.Song
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Classic iPod "About" screen showing device library stats, supported audio formats,
 * total storage size, and Android version.
 */
@Composable
fun AboutScreen(
    songs: List<Song>,
    albumCount: Int,
    artistCount: Int,
    folderCount: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val totalBytes = songs.sumOf { it.sizeBytes }
    val formats = songs.map { it.formatLabel }.distinct().sorted().joinToString(", ")
        .ifBlank { "MP3, FLAC, OGG, OPUS, WAV, AAC, ALAC, WMA" }

    val rows = listOf(
        "Name" to "ClickPod",
        "Songs" to songs.size.toString(),
        "Albums" to albumCount.toString(),
        "Artists" to artistCount.toString(),
        "Added Folders" to folderCount.toString(),
        "Library Size" to AudioFormatHelper.formatBytes(totalBytes),
        "Formats" to formats,
        "Engine" to "Media3 + FFmpeg",
        "Android" to "API ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})",
        "Version" to "1.0.1"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        rows.forEach { (label, value) ->
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(23.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        color = palette.secondaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = value,
                        color = palette.primaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(palette.dividerColor)
                )
            }
        }
    }
}
