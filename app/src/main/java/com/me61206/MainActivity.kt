package com.me61206

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

private val Black = Color(0xFF000000)
private val White = Color(0xFFFFFFFF)

data class MediaFile(
    val uri: Uri,
    val name: String,
    val mime: String,
    val size: Long,
    val dateAdded: Long,
    val durationMs: Long,
    val isVideo: Boolean,
    val tags: Set<String>
)

class MainActivity : ComponentActivity() {
    private var permissionRefresh by mutableIntStateOf(0)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionRefresh++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        window.decorView.systemUiVisibility = 0
        requestMediaAccess()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = Black) {
                    MediaHome(
                        refreshKey = permissionRefresh,
                        filesProvider = { queryMedia() },
                        openMedia = { file ->
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(file.uri, file.mime)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                })
                            } catch (_: Exception) {
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, file.uri).apply {
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    })
                                } catch (_: Exception) { }
                            }
                        }
                    )
                }
            }
        }
    }

    private fun requestMediaAccess() {
        val permissions = buildList {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= 34) add("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        }.toTypedArray()
        if (permissions.any {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }) permissionLauncher.launch(permissions)
    }

    private fun queryMedia(): List<MediaFile> {
        val result = mutableListOf<MediaFile>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.RELATIVE_PATH,
            MediaStore.Video.VideoColumns.DURATION
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        try {
            contentResolver.query(collection, projection, selection, selectionArgs, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.RELATIVE_PATH)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val mediaType = cursor.getInt(typeCol)
                    val name = cursor.getString(nameCol) ?: ""
                    val mime = cursor.getString(mimeCol) ?: if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video/*" else "image/*"
                    // ColorOS may place screen recordings inside a Screenshots album.
                    // Inspect both RELATIVE_PATH and DISPLAY_NAME, and let recording
                    // detection take precedence over screenshot-folder detection.
                    val path = (cursor.getString(pathCol) ?: "").lowercase(Locale.ROOT)
                    val normalizedName = name.lowercase(Locale.ROOT)
                    val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val recordingHints = listOf(
                        "screenrecord", "screen record", "screen_record", "screen-record",
                        "screenrecording", "screen recording", "screen_recording",
                        "screen-recorder", "screenrecorder", "录屏", "屏幕录制"
                    )
                    val screenshotHints = listOf(
                        "screenshots", "screenshot", "screen_shot", "screen-shot",
                        "截屏", "截图"
                    )
                    val isRecording = recordingHints.any {
                        path.contains(it) || normalizedName.contains(it)
                    } || (isVideo && screenshotHints.any { path.contains(it) })
                    val isScreenshot = !isRecording && !isVideo && screenshotHints.any {
                        path.contains(it) || normalizedName.contains(it)
                    }
                    val tags = buildSet {
                        if (isVideo) add("视频") else add("图片")
                        if (isRecording) add("录屏")
                        if (isScreenshot) add("截屏")
                        if (path.contains("bluetooth") || normalizedName.contains("bluetooth")) add("蓝牙")
                        if (path.contains("download") || path.contains("下载") ||
                            normalizedName.contains("download")) add("下载")
                    }
                    val base = if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    result += MediaFile(
                        ContentUris.withAppendedId(base, id), name, mime,
                        cursor.getLong(sizeCol), cursor.getLong(dateCol),
                        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO && durationCol >= 0) cursor.getLong(durationCol) else 0L,
                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO, tags
                    )
                }
            }
        } catch (_: SecurityException) { }
        return result
    }
}

@Composable
private fun MediaHome(
    refreshKey: Int,
    filesProvider: () -> List<MediaFile>,
    openMedia: (MediaFile) -> Unit
) {
    var columns by remember { mutableStateOf(5) }
    var sortBySize by remember { mutableStateOf(false) }
    var useAnd by remember { mutableStateOf(false) }
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var allFiles by remember { mutableStateOf(emptyList<MediaFile>()) }
    val context = LocalContext.current
    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
    }

    LaunchedEffect(refreshKey) {
        allFiles = filesProvider()
    }

    val filtered = remember(allFiles, selectedTags, useAnd, sortBySize) {
        allFiles.filter { file ->
            when {
                selectedTags.isEmpty() -> true
                useAnd -> file.tags.containsAll(selectedTags)
                else -> file.tags.any { it in selectedTags }
            }
        }.let { list ->
            if (sortBySize) list.sortedByDescending { it.size }
            else list.sortedByDescending { it.dateAdded }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Black)
            .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ModeWord(if (columns == 5) "FIVE" else "TEN", Modifier.weight(1f)) {
                columns = if (columns == 5) 10 else 5
            }
            ModeWord(if (sortBySize) "SIZE" else "DATE", Modifier.weight(1f)) {
                sortBySize = !sortBySize
            }
            ModeWord(if (useAnd) "AND" else "OR", Modifier.weight(1f)) {
                useAnd = !useAnd
            }
        }

        Row(Modifier.fillMaxWidth()) {
            listOf("视频", "图片", "录屏", "截屏", "蓝牙", "下载").forEach { tag ->
                val selected = tag in selectedTags
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (selected) White else Black)
                        .clickable {
                            selectedTags = if (selected) selectedTags - tag else selectedTags + tag
                        }
                        .padding(vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tag.toList().joinToString("\n"),
                        color = if (selected) Black else White,
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(filtered, key = { it.uri.toString() }) { file ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(9f / 16f)
                        .background(Black)
                        .clickable { openMedia(file) }
                ) {
                    AsyncImage(
                        model = file.uri,
                        imageLoader = imageLoader,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    if (file.isVideo) {
                        Text(
                            text = "▶",
                            color = White,
                            fontSize = 16.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        Text(
                            text = formatDuration(file.durationMs),
                            color = White,
                            fontSize = 9.sp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .background(Black.copy(alpha = 0.72f))
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeWord(word: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(word, color = White, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
