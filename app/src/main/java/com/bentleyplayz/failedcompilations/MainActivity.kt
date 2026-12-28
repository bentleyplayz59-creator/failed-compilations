package com.bentleyplayz.failedcompilations

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Button
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
class MainActivity : AppCompatActivity() {
    private data class SelectedMedia(val uri: Uri, val isImage: Boolean)
    private val media = mutableListOf<SelectedMedia>()
    private lateinit var status: TextView
    private lateinit var mediaList: TextView
    private lateinit var compileButton: Button
    private lateinit var muteButton: Button
    private lateinit var musicButton: Button
    private lateinit var musicStatus: TextView
    private lateinit var musicStyleSpinner: Spinner
    private var generatedMusicFile: File? = null
    private var transformer: Transformer? = null
    private val progressHolder = ProgressHolder()
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressTask = object : Runnable {
        override fun run() {
            val activeTransformer = transformer ?: return
            status.text = if (activeTransformer.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                "Creating video… ${progressHolder.progress}% complete. Keep the app open."
            } else {
                "Creating video… preparing media. Keep the app open."
            }
            progressHandler.postDelayed(this, 500)
        }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                if (media.none { it.uri == uri }) {
                    val mime = contentResolver.getType(uri).orEmpty()
                    if (mime.startsWith("image/") || mime.startsWith("video/")) {
                        media.add(SelectedMedia(uri, mime.startsWith("image/")))
                    }
                }
            }
            refreshList()
            status.text = "${media.size} media items selected. Images are shown for 3 seconds each."
        }
    }

    private val mutePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            startMuteExport(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22)
            setBackgroundColor(0xFF17151C.toInt())
        }
        val title = TextView(this).apply {
            text = "Compilations"
            textSize = 29f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 8, 0, 6)
        }
        val subtitle = TextView(this).apply {
            text = "Create a video from one clip or combine multiple photos and videos. Generate original music offline and export one MP4."
            textSize = 14f
            setTextColor(0xFFCCC5D8.toInt())
            setPadding(0, 0, 0, 18)
        }
        val selectButton = Button(this).apply {
            text = "Add photos and videos"
            setOnClickListener { picker.launch(arrayOf("video/*", "image/*")) }
        }
        muteButton = Button(this).apply {
            text = "Mute audio in a video"
            setOnClickListener { mutePicker.launch(arrayOf("video/*")) }
        }
        musicStyleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("Electronic", "Cinematic", "Chill", "Upbeat", "Ambient")
            ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }
        musicButton = Button(this).apply {
            text = "Generate original music"
            setOnClickListener { generateOriginalMusic() }
        }
        musicStatus = TextView(this).apply {
            text = "No generated soundtrack yet. Choose a style and generate one."
            textSize = 13f
            setTextColor(0xFFCCC5D8.toInt())
            setPadding(0, 4, 0, 8)
        }
        val removeMusicButton = Button(this).apply {
            text = "Remove generated music"
            setOnClickListener {
                generatedMusicFile?.delete()
                generatedMusicFile = null
                musicStatus.text = "No generated soundtrack. Compilations will use video audio only."
                musicButton.text = "Generate original music"
            }
        }
        mediaList = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 14, 0, 14)
        }
        val upButton = Button(this).apply {
            text = "Move last-added item up"
            setOnClickListener { moveLastItem(-1) }
        }
        val downButton = Button(this).apply {
            text = "Move last-added item down"
            setOnClickListener { moveLastItem(1) }
        }
        val removeButton = Button(this).apply {
            text = "Remove last-added item"
            setOnClickListener {
                if (media.isNotEmpty()) media.removeAt(media.lastIndex)
                refreshList()
            }
        }
        compileButton = Button(this).apply {
            text = "Create video / compilation"
            setOnClickListener { startCompilation() }
        }
        status = TextView(this).apply {
            text = "No photos or videos selected."
            textSize = 14f
            setTextColor(0xFFE5DDF2.toInt())
            setPadding(0, 16, 0, 8)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val header = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                val logo = ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_app_logo)
                    contentDescription = "Compilations logo"
                }
                addView(logo, LinearLayout.LayoutParams(64, 64))
                addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(header)
            addView(subtitle)
            addView(selectButton)
            addView(muteButton)
            addView(musicStyleSpinner)
            addView(musicButton)
            addView(musicStatus)
            addView(removeMusicButton)
            addView(mediaList)
            addView(upButton)
            addView(downButton)
            addView(removeButton)
            addView(compileButton)
            addView(status)
        }
        val scroll = ScrollView(this).apply { addView(content) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        refreshList()
    }

    private fun generateOriginalMusic() {
        val style = musicStyleSpinner.selectedItem?.toString() ?: "Electronic"
        musicButton.isEnabled = false
        musicStyleSpinner.isEnabled = false
        status.text = "Composing an original $style soundtrack on this phone…"
        musicStatus.text = "Generating music locally. No AI or internet is used."
        Thread {
            try {
                val output = File(cacheDir, "generated_soundtrack.wav")
                if (output.exists()) output.delete()
                ProceduralMusicGenerator.generate(output, style)
                progressHandler.post {
                    generatedMusicFile = output
                    musicStatus.text = "Original $style soundtrack ready. It will loop to cover the compilation."
                    musicButton.text = "Regenerate soundtrack"
                    musicButton.isEnabled = true
                    musicStyleSpinner.isEnabled = true
                    status.text = "Original music generated on this device. Select one or more items, then create your video."
                }
            } catch (e: Exception) {
                progressHandler.post {
                    musicStatus.text = "Music generation failed: ${e.message ?: e.javaClass.simpleName}"
                    musicButton.isEnabled = true
                    musicStyleSpinner.isEnabled = true
                    status.text = "Could not generate soundtrack."
                }
            }
        }.start()
    }

    private fun refreshList() {
        mediaList.text = if (media.isEmpty()) "Your selected photos and videos will appear here." else
            media.mapIndexed { index, item ->
                val name = item.uri.lastPathSegment?.substringAfterLast('/') ?: "Media ${index + 1}"
                "${index + 1}. ${if (item.isImage) "PHOTO" else "VIDEO"} — $name"
            }.joinToString("\n")
    }

    private fun moveLastItem(direction: Int) {
        if (media.size < 2) return
        val from = media.lastIndex
        val to = (from + direction).coerceIn(0, media.lastIndex)
        if (from != to) {
            val item = media.removeAt(from)
            media.add(to, item)
            refreshList()
        }
    }

    private fun startCompilation() {
        if (media.isEmpty()) {
            Toast.makeText(this, "Select at least one photo or video.", Toast.LENGTH_SHORT).show()
            return
        }
        compileButton.isEnabled = false
        muteButton.isEnabled = false
        status.text = "Preparing photos and videos…"
        val selectedMedia = media.toList()
        val soundtrack = generatedMusicFile?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
        val output = File(cacheDir, "compilation.mp4")
        if (output.exists()) output.delete()

        // Decode and normalize photos away from the UI thread. This also avoids
        // format-specific image asset-loader failures for HEIF/AVIF and provider URIs.
        Thread {
            try {
                val items = selectedMedia.mapIndexed { index, selected ->
                    val mediaItem = if (selected.isImage) {
                        val normalizedImage = prepareImageForExport(selected.uri, index)
                        MediaItem.Builder()
                            .setUri(Uri.fromFile(normalizedImage))
                            .setImageDurationMs(3_000L)
                            .build()
                    } else {
                        MediaItem.fromUri(selected.uri)
                    }
                    // A 30 fps ceiling reduces unnecessary frame encoding on high-FPS clips.
                    EditedMediaItem.Builder(mediaItem)
                        .setFrameRate(30)
                        .build()
                }
                progressHandler.post { startTransformer(items, output, "Compilation_", soundtrack) }
            } catch (e: Exception) {
                progressHandler.post {
                    status.text = "Could not prepare media: ${e.message ?: e.javaClass.simpleName}"
                    compileButton.isEnabled = true
                    muteButton.isEnabled = true
                }
            }
        }.start()
    }

    private fun startMuteExport(uri: Uri) {
        compileButton.isEnabled = false
        muteButton.isEnabled = false
        status.text = "Preparing muted video…"
        val output = File(cacheDir, "muted_video.mp4")
        if (output.exists()) output.delete()
        try {
            val mutedItem = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setRemoveAudio(true)
                .setFrameRate(30)
                .build()
            startTransformer(listOf(mutedItem), output, "Muted_")
        } catch (e: Exception) {
            status.text = "Could not prepare video: ${e.message ?: e.javaClass.simpleName}"
            compileButton.isEnabled = true
            muteButton.isEnabled = true
        }
    }

    private fun prepareImageForExport(uri: Uri, index: Int): File {
        val bitmap = if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxDimension = 1920
                val scale = minOf(
                    1f,
                    maxDimension.toFloat() / info.size.width,
                    maxDimension.toFloat() / info.size.height
                )
                decoder.setTargetSize(
                    (info.size.width * scale).toInt().coerceAtLeast(1),
                    (info.size.height * scale).toInt().coerceAtLeast(1)
                )
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("The selected photo could not be decoded.")
            }
            var sampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 1920) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: throw IllegalArgumentException("The selected photo could not be opened.")
        } ?: throw IllegalArgumentException("The selected photo could not be decoded.")

        val output = File(cacheDir, "compilation_photo_${index}.jpg")
        FileOutputStream(output).use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, stream)) {
                bitmap.recycle()
                throw IllegalStateException("Could not convert a selected photo.")
            }
        }
        bitmap.recycle()
        return output
    }

    private fun startTransformer(
        items: List<EditedMediaItem>,
        output: File,
        outputPrefix: String,
        soundtrackUri: Uri? = null
    ) {
        // Explicit track types keep the audio stream available when a photo
        // appears before a video, while allowing the soundtrack to mix separately.
        // The track-type Builder API requires Media3 1.9.0 or newer.
        val videoSequence = EditedMediaItemSequence.Builder(
            setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
        )
            .addItems(items)
            .build()
        val composition = if (soundtrackUri != null) {
            // Mix a looping audio-only sequence over the complete visual timeline.
            val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(soundtrackUri))
                .setRemoveVideo(true)
                .build()
            val musicSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
                .addItems(listOf(musicItem))
                .setIsLooping(true)
                .build()
            Composition.Builder(listOf(videoSequence, musicSequence)).build()
        } else {
            Composition.Builder(listOf(videoSequence)).build()
        }
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progressHandler.removeCallbacks(progressTask)
                try {
                    val name = saveToMovies(output, outputPrefix)
                    status.text = "Finished. Saved to Movies/Compilations/$name"
                    Toast.makeText(this@MainActivity, "Video saved.", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    status.text = "Export finished, but saving failed: ${e.message}"
                } finally {
                    compileButton.isEnabled = true
                    muteButton.isEnabled = true
                    transformer = null
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                progressHandler.removeCallbacks(progressTask)
                val details = generateSequence<Throwable>(exportException) { it.cause }
                    .mapNotNull { it.message }
                    .distinct()
                    .joinToString(" → ")
                    .ifBlank { exportException.javaClass.simpleName }
                status.text = "Export failed: $details"
                Toast.makeText(this@MainActivity, "Export failed. Check the message on screen.", Toast.LENGTH_LONG).show()
                compileButton.isEnabled = true
                muteButton.isEnabled = true
                transformer = null
            }
        }
        try {
            transformer = Transformer.Builder(this).addListener(listener).build()
            transformer?.start(composition, output.absolutePath)
            progressHandler.post(progressTask)
        } catch (e: Exception) {
            status.text = "Could not start export: ${e.message ?: e.javaClass.simpleName}"
            compileButton.isEnabled = true
            muteButton.isEnabled = true
            transformer = null
        }
    }

    private fun saveToMovies(file: File, prefix: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "${prefix}${stamp}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Compilations")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Could not create output file")
        contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { input -> input.copyTo(out) } }
            ?: throw IllegalStateException("Could not open output file")
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        contentResolver.update(uri, values, null, null)
        return name
    }

    override fun onDestroy() {
        progressHandler.removeCallbacks(progressTask)
        transformer?.cancel()
        super.onDestroy()
    }
}
