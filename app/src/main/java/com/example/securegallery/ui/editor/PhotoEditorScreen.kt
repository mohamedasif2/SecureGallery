package com.example.securegallery.ui.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateLeft
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class EditorFilter(val label: String) {
    ORIGINAL("Original"),
    BW("B&W"),
    WARM("Warm"),
    COOL("Cool"),
    VIVID("Vivid"),
    SEPIA("Sepia")
}

private enum class CropMode(val label: String, val ratio: Float?) {
    ORIGINAL("Full", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorScreen(
    mediaUriString: String,
    displayName: String,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var brightness by remember { mutableFloatStateOf(0f) } // -100..100
    var contrast by remember { mutableFloatStateOf(1f) }   // 0.5..2.0
    var selectedFilter by remember { mutableStateOf(EditorFilter.ORIGINAL) }
    var cropMode by remember { mutableStateOf(CropMode.ORIGINAL) }
    var saturation by remember { mutableFloatStateOf(1f) }
    var activeTab by remember { mutableIntStateOf(0) } // 0: Crop, 1: Adjust, 2: Filters
    var showOriginalCompare by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(mediaUriString) {
        originalBitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(mediaUriString))?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
    }

    val previewBitmap = remember(originalBitmap, rotationDegrees, flipH, flipV, brightness, contrast, saturation, selectedFilter, cropMode) {
        originalBitmap?.let { src ->
            applyEdits(
                src = src,
                rotationDegrees = rotationDegrees,
                flipH = flipH,
                flipV = flipV,
                brightness = brightness,
                contrast = contrast,
                saturation = saturation,
                filter = selectedFilter,
                cropRatio = cropMode.ratio
            )
        }
    }

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = { Text("Edit") },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("Cancel", color = Color.White)
                    }
                },
                actions = {
                    if (isSaving) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.padding(end = 16.dp)
                        )
                    } else {
                        Button(
                            enabled = previewBitmap != null,
                            onClick = {
                                val bmp = previewBitmap ?: return@Button
                                isSaving = true
                                scope.launch {
                                    val saved = saveEditedCopy(context, bmp, displayName)
                                    isSaving = false
                                    if (saved) onSaved()
                                    else snackbarHostState.showSnackbar("Failed to save edited copy.")
                                }
                            },
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text("Save copy")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(innerPadding)
        ) {
            // Hold photo to compare with untouched original
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                showOriginalCompare = true
                                tryAwaitRelease()
                                showOriginalCompare = false
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = if (showOriginalCompare) originalBitmap else previewBitmap
                if (bmp == null) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Edited preview (hold to compare)",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            IconButton(onClick = { rotationDegrees = (rotationDegrees - 90 + 360) % 360 }) {
                                Icon(Icons.AutoMirrored.Rounded.RotateLeft, contentDescription = "Rotate left")
                            }
                            IconButton(onClick = { rotationDegrees = (rotationDegrees + 90) % 360 }) {
                                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate right")
                            }
                            IconButton(onClick = { flipH = !flipH }) {
                                Icon(Icons.Rounded.Flip, contentDescription = "Flip horizontal")
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CropMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = cropMode == mode,
                                    onClick = { cropMode = mode },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                    }
                    1 -> {
                        Text("Brightness", style = MaterialTheme.typography.labelSmall)
                        Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -100f..100f)
                        Text("Contrast", style = MaterialTheme.typography.labelSmall)
                        Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..2.0f)
                        Text("Saturation", style = MaterialTheme.typography.labelSmall)
                        Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2.0f)
                    }
                    else -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EditorFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { selectedFilter = filter },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                }

                // Spec §9 bottom tabs: Crop, Adjust, Filters
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Crop", "Adjust", "Filters").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = activeTab == idx,
                            onClick = { activeTab = idx },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    }
}

private fun applyEdits(
    src: Bitmap,
    rotationDegrees: Int,
    flipH: Boolean,
    flipV: Boolean,
    brightness: Float,
    contrast: Float,
    saturation: Float,
    filter: EditorFilter,
    cropRatio: Float?
): Bitmap {
    val matrix = Matrix().apply {
        postRotate(rotationDegrees.toFloat())
        postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
    }
    val transformed = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)

    val cropped = if (cropRatio != null) {
        val currentRatio = transformed.width.toFloat() / transformed.height.toFloat()
        if (currentRatio > cropRatio) {
            val targetW = (transformed.height * cropRatio).toInt().coerceAtLeast(1)
            val x = ((transformed.width - targetW) / 2).coerceAtLeast(0)
            Bitmap.createBitmap(transformed, x, 0, targetW, transformed.height)
        } else {
            val targetH = (transformed.width / cropRatio).toInt().coerceAtLeast(1)
            val y = ((transformed.height - targetH) / 2).coerceAtLeast(0)
            Bitmap.createBitmap(transformed, 0, y, transformed.width, targetH)
        }
    } else {
        transformed
    }

    val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val cm = ColorMatrix()
    cm.setSaturation(saturation)

    when (filter) {
        EditorFilter.ORIGINAL -> Unit
        EditorFilter.BW -> cm.setSaturation(0f)
        EditorFilter.WARM -> cm.postConcat(ColorMatrix(floatArrayOf(
            1.1f, 0f, 0f, 0f, 12f,
            0f, 1.0f, 0f, 0f, 4f,
            0f, 0f, 0.9f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        )))
        EditorFilter.COOL -> cm.postConcat(ColorMatrix(floatArrayOf(
            0.9f, 0f, 0f, 0f, -8f,
            0f, 1.0f, 0f, 0f, 4f,
            0f, 0f, 1.15f, 0f, 14f,
            0f, 0f, 0f, 1f, 0f
        )))
        EditorFilter.VIVID -> cm.setSaturation(1.45f)
        EditorFilter.SEPIA -> cm.postConcat(ColorMatrix(floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )))
    }

    val translate = (1f - contrast) * 128f + brightness
    cm.postConcat(
        ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )

    val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
    canvas.drawBitmap(cropped, 0f, 0f, paint)
    return output
}

private suspend fun saveEditedCopy(
    context: Context,
    bitmap: Bitmap,
    originalName: String
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val base = originalName.substringBeforeLast(".").ifBlank { "photo" }
        val fileName = "${base}_edited_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Edited/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false

        context.contentResolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        } ?: return@runCatching false

        val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        context.contentResolver.update(uri, done, null, null)
        true
    }.getOrDefault(false)
}
