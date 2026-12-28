package com.bentleyplayz.failedcompilations

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.pow
import kotlin.random.Random

/**
 * Small rule-based synthesizer. It creates PCM audio from oscillators and
 * rhythmic patterns; it does not use AI, downloaded samples, or network access.
 */
object ProceduralMusicGenerator {
    private const val SAMPLE_RATE = 22_050
    private const val DURATION_SECONDS = 96
    private const val TWO_PI = 2.0 * PI

    private data class Style(val bpm: Double, val waveform: Int, val scale: IntArray, val progression: IntArray)

    fun generate(output: File, styleName: String) {
        val style = when (styleName) {
            "Cinematic" -> Style(88.0, 1, intArrayOf(0, 2, 3, 5, 7, 8, 10), intArrayOf(0, 5, 3, 6))
            "Chill" -> Style(86.0, 0, intArrayOf(0, 2, 3, 5, 7, 9, 10), intArrayOf(0, 3, 5, 4))
            "Upbeat" -> Style(124.0, 2, intArrayOf(0, 2, 4, 5, 7, 9, 11), intArrayOf(0, 5, 3, 4))
            "Ambient" -> Style(76.0, 0, intArrayOf(0, 2, 4, 7, 9), intArrayOf(0, 3, 4, 0))
            else -> Style(116.0, 2, intArrayOf(0, 2, 3, 5, 7, 9, 10), intArrayOf(0, 5, 3, 6))
        }
        val random = Random(System.nanoTime())
        val totalFrames = SAMPLE_RATE * DURATION_SECONDS
        val beatFrames = SAMPLE_RATE * 60.0 / style.bpm
        val framesPerBar = beatFrames * 4.0
        val roots = intArrayOf(45, 48, 50, 52, 53, 55, 57, 60)
        val rootMidi = 48
        val melody = IntArray(64) { style.scale[random.nextInt(style.scale.size)] }
        val melodyOn = BooleanArray(64) { random.nextInt(100) < if (styleName == "Ambient") 42 else 76 }
        val buffer = ByteArray(8192)
        var buffered = 0

        BufferedOutputStream(FileOutputStream(output)).use { stream ->
            writeWavHeader(stream, totalFrames)
            for (frame in 0 until totalFrames) {
                val time = frame.toDouble() / SAMPLE_RATE
                val beat = (frame / beatFrames).toInt()
                val beatInBar = beat % 4
                val bar = ((frame / framesPerBar).toInt()) % 16
                val beatPosition = (frame % beatFrames).toDouble() / beatFrames
                val step8 = (frame / (beatFrames / 2.0)).toInt() % 8
                val chordRoot = rootMidi + style.progression[bar % style.progression.size]
                val bassMidi = chordRoot - 12 + if (beatInBar == 2) 7 else 0
                val bassFreq = midiFrequency(bassMidi)
                val bassPhase = time * bassFreq * TWO_PI
                var sample = sin(bassPhase) * 0.105

                val chordThird = midiFrequency(chordRoot + 3)
                val chordFifth = midiFrequency(chordRoot + 7)
                val padLevel = if (styleName == "Ambient" || styleName == "Cinematic") 0.055 else 0.027
                sample += (sin(time * midiFrequency(chordRoot) * TWO_PI) +
                    sin(time * chordThird * TWO_PI) * 0.7 +
                    sin(time * chordFifth * TWO_PI) * 0.55) * padLevel

                val melodyIndex = (bar * 4 + beatInBar) % melody.size
                if (melodyOn[melodyIndex]) {
                    val note = chordRoot + 12 + melody[melodyIndex]
                    val freq = midiFrequency(note)
                    val gate = if (beatPosition < 0.72) 1.0 else 0.0
                    val env = exp(-beatPosition * if (styleName == "Ambient") 2.2 else 4.8)
                    val tone = sin(time * freq * TWO_PI)
                    val overtone = sin(time * freq * TWO_PI * 2.01) * 0.22
                    sample += (tone + overtone) * env * gate * 0.075
                }

                val beatStart = beatPosition
                if (beatInBar == 0 || beatInBar == 2) {
                    val kickEnv = exp(-beatStart * 19.0)
                    val kickFreq = 48.0 + 42.0 * exp(-beatStart * 32.0)
                    sample += sin(beatStart * kickFreq * TWO_PI) * kickEnv * 0.30
                }
                if ((beatInBar == 1 || beatInBar == 3) && beatStart < 0.20) {
                    val snareEnv = exp(-beatStart * 24.0)
                    val noise = sin(time * 1781.0 * TWO_PI) * 0.55 + sin(time * 2317.0 * TWO_PI) * 0.45
                    sample += noise * snareEnv * 0.105
                }
                if (step8 % 2 == 0 && beatStart < 0.12) {
                    val hatEnv = exp(-beatStart * 58.0)
                    val hat = sin(time * 6131.0 * TWO_PI) * 0.5 + sin(time * 8273.0 * TWO_PI) * 0.5
                    sample += hat * hatEnv * 0.035
                }

                val softClip = sample / (1.0 + kotlin.math.abs(sample) * 0.45)
                val value = (softClip.coerceIn(-0.92, 0.92) * 32767.0).toInt()
                buffer[buffered++] = (value and 0xff).toByte()
                buffer[buffered++] = ((value shr 8) and 0xff).toByte()
                buffer[buffered++] = (value and 0xff).toByte()
                buffer[buffered++] = ((value shr 8) and 0xff).toByte()
                if (buffered >= buffer.size - 4) {
                    stream.write(buffer, 0, buffered)
                    buffered = 0
                }
            }
            if (buffered > 0) stream.write(buffer, 0, buffered)
        }
    }

    private fun midiFrequency(note: Int): Double = 440.0 * 2.0.pow((note - 69) / 12.0)

    private fun writeWavHeader(stream: java.io.OutputStream, frames: Int) {
        val dataBytes = frames * 4
        fun writeInt(value: Int) {
            stream.write(value and 0xff)
            stream.write((value shr 8) and 0xff)
            stream.write((value shr 16) and 0xff)
            stream.write((value shr 24) and 0xff)
        }
        fun writeShort(value: Int) {
            stream.write(value and 0xff)
            stream.write((value shr 8) and 0xff)
        }
        stream.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeInt(36 + dataBytes)
        stream.write("WAVE".toByteArray(Charsets.US_ASCII))
        stream.write("fmt ".toByteArray(Charsets.US_ASCII))
        writeInt(16)
        writeShort(1)
        writeShort(2)
        writeInt(SAMPLE_RATE)
        writeInt(SAMPLE_RATE * 4)
        writeShort(4)
        writeShort(16)
        stream.write("data".toByteArray(Charsets.US_ASCII))
        writeInt(dataBytes)
    }

    private fun Double.pow(power: Double): Double = kotlin.math.pow(this, power)
}
