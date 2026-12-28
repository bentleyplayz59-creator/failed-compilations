package com.bentleyplayz.failedcompilations

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.setPadding
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val clips = mutableListOf<Uri>()
    private lateinit var status: TextView
    private lateinit var clipList: TextView
    private lateinit var compileButton: Button
    private var transformer: Transformer? = null
    private val progressHolder = ProgressHolder()
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressTask = object : Runnable {
        override fun run() {
            val activeTransformer = transformer ?: return
            if (activeTransformer.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                status.text = "Exporting compilation… ${progressHolder.progress}% complete. Keep the app open."
            } else {
                status.text = "Exporting compilation… preparing video data. Keep the app open."
            }
            progressHandler.postDelayed(this, 500)
        }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                if (!clips.contains(uri)) clips.add(uri)
            }
            refreshList()
            status.text = "${clips.size} videos selected."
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
            text = "Failed Compilations"
            textSize = 27f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 8, 0, 6)
        }
        val subtitle = TextView(this).apply {
            text = "Select videos, arrange the order, and export one MP4. Processing runs natively on your Android device."
            textSize = 14f
            setTextColor(0xFFCCC5D8.toInt())
            setPadding(0, 0, 0, 18)
        }
        val selectButton = Button(this).apply {
            text = "Add videos"
            setOnClickListener { picker.launch(arrayOf("video/*")) }
        }
        clipList = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 14, 0, 14)
        }
        val upButton = Button(this).apply {
            text = "Move last-added clip up"
            setOnClickListener { moveLastClip(-1) }
        }
        val downButton = Button(this).apply {
            text = "Move last-added clip down"
            setOnClickListener { moveLastClip(1) }
        }
        val removeButton = Button(this).apply {
            text = "Remove last-added clip"
            setOnClickListener {
                if (clips.isNotEmpty()) clips.removeAt(clips.lastIndex)
                refreshList()
            }
        }
        compileButton = Button(this).apply {
            text = "Create compilation"
            setOnClickListener { startCompilation() }
        }
        status = TextView(this).apply {
            text = "No videos selected."
            textSize = 14f
            setTextColor(0xFFE5DDF2.toInt())
            setPadding(0, 16, 0, 8)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
            addView(selectButton)
            addView(clipList)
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

    private fun refreshList() {
        clipList.text = if (clips.isEmpty()) "Your selected videos will appear here." else
            clips.mapIndexed { index, uri -> "${index + 1}. ${uri.lastPathSegment?.substringAfterLast('/') ?: "Video ${index + 1}"}" }.joinToString("\n")
    }

    private fun moveLastClip(direction: Int) {
        if (clips.size < 2) return
        val from = clips.lastIndex
        val to = (from + direction).coerceIn(0, clips.lastIndex)
        if (from != to) {
            val item = clips.removeAt(from)
            clips.add(to, item)
            refreshList()
        }
    }

    private fun startCompilation() {
        if (clips.size < 2) {
            Toast.makeText(this, "Select at least two videos.", Toast.LENGTH_SHORT).show()
            return
        }
        compileButton.isEnabled = false
        status.text = "Preparing ${clips.size} videos…"
        val output = File(cacheDir, "compilation.mp4")
        if (output.exists()) output.delete()
        val items = clips.map { uri -> EditedMediaItem.Builder(MediaItem.fromUri(uri)).build() }
        val sequence = EditedMediaItemSequence.Builder(items).build()
        val composition = Composition.Builder(sequence).build()
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progressHandler.removeCallbacks(progressTask)
                try {
                    val name = saveToMovies(output)
                    status.text = "Finished. Saved to Movies/Failed Compilations/$name"
                    Toast.makeText(this@MainActivity, "Compilation saved.", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    status.text = "Export finished, but saving failed: ${e.message}"
                } finally {
                    compileButton.isEnabled = true
                    transformer = null
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                progressHandler.removeCallbacks(progressTask)
                status.text = "Export failed: ${exportException.message ?: "Unsupported video format"}"
                compileButton.isEnabled = true
                transformer = null
            }
        }
        transformer = Transformer.Builder(this).addListener(listener).build()
        transformer?.start(composition, output.absolutePath)
        progressHandler.post(progressTask)
    }

    private fun saveToMovies(file: File): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "Compilation_${stamp}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Failed Compilations")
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
