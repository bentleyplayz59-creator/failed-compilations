#!/usr/bin/env python3
"""Create a 196-second cinematic trailer track with processed, layered vocals."""
from __future__ import annotations

import asyncio
import glob
import math
import os
import shutil
import subprocess
from pathlib import Path

import numpy as np
from midiutil import MIDIFile
from pydub import AudioSegment, effects
from pydub.generators import Sine

OUT = Path("dist")
WORK = Path("audio_work")
DURATION_MS = 196_000
SAMPLE_RATE = 44_100
OUT.mkdir(exist_ok=True)
WORK.mkdir(exist_ok=True)

ACTS = [
    (8_000, "In a gym full of NPCs... One climber refuses to take an L. They looked at the overhanging V3 and said it had too much negative aura. They said the holds were too greasy. They said the beta was impossible. They didn't know about Bentley Playz."),
    (42_000, "Step onto the pads. Lock in the mewing streak. Silence falls across the bouldering zone. He dips his hands into the chalk bag with pure, unfiltered sigma energy. No rental shoes. No hesitation. No spotter needed. While the betas are sitting on the benches scrolling their phones and losing rizz, Bentley's staring down the plastic holds, calculating every micro-beta with unmatched skibidi precision."),
    (82_000, "Three... two... one... liftoff. First move locked. Left foot smears the volume. Right hand crimps the edge. The tension in the room hits maximum levels. The haters in the back are praying on his downfall, waiting for him to barn-door off the wall. Watch the footwork. Heel hook engaged. Core tighter than a lock-in streak. He pulls through the low crux like it's a V-zero warm-up."),
    (122_000, "Now comes the upper headwall. The angle gets steeper. The holds get smaller. Bentley chalks up one hand mid-hang—absolute menace behavior. He spots the distant jug. Knees bend. Hips drive into the wall. He launches a massive deadpoint reach—what the sigma?! Gravity tries to claim a fanum tax, pulling at his heels, begging him to let go. He refuses to pay. Fingers latch onto the lip. Feet cut loose, swing out, and snap right back onto the jib."),
    (164_000, "One move left. The entire gym has stopped climbing to watch cinema unfold in real time. Two hands on the finish hold. Match it. Control it for three full seconds. Zero shaking. Total dominance. He's not just flashing the V3... he's mogging the entire building. Peak aura. Zero L's. Bentley Playz... has topped out."),
]

def note(name: str) -> int:
    return {"C":0,"C#":1,"Db":1,"D":2,"D#":3,"Eb":3,"E":4,"F":5,"F#":6,"Gb":6,"G":7,"G#":8,"Ab":8,"A":9,"A#":10,"Bb":10,"B":11}[name[:-1]] + (int(name[-1]) + 1) * 12

def make_score(path: Path) -> None:
    midi = MIDIFile(4, adjust_origin=False)
    tempo = 60
    for track in range(4):
        midi.addTempo(track, 0, tempo)
    # Track 1: low sustained pedal, two dark layers.
    midi.addProgramChange(0, 0, 0, 43)
    midi.addProgramChange(0, 1, 0, 39)
    pedals = [("D", 1), ("Bb", 0), ("G", 0), ("A", 0)]
    for i, (pitch, octave) in enumerate(pedals):
        start = i * 49
        midi.addNote(0, 0, note(f"{pitch}{octave}"), start, 49, 84)
        midi.addNote(0, 1, note(f"{pitch}{octave+1}"), start, 49, 52)
    # Track 2: string ensemble and choir swells over cinematic chord changes.
    midi.addProgramChange(1, 0, 0, 48)
    midi.addProgramChange(1, 1, 0, 52)
    chords = [
        (0, 30, ["D3","F3","A3"]), (30, 40, ["Bb2","D3","F3"]),
        (70, 40, ["G2","Bb2","D3"]), (110, 40, ["A2","C3","E3"]),
        (150, 46, ["D3","F3","A3"]), (184, 12, ["D3","A3","D4"]),
    ]
    for start, length, chord in chords:
        ramp = [54, 64, 74, 86, 100] if length >= 40 else [70, 92, 112]
        for j, pitch in enumerate(chord):
            midi.addNote(1, 0, note(pitch), start, length, ramp[min(j, len(ramp)-1)])
            midi.addNote(1, 1, note(pitch) + 12, start, length, min(112, ramp[min(j, len(ramp)-1)] - 12))
    # Track 3: low brass trailer impacts.
    midi.addProgramChange(2, 0, 0, 61)
    for start, pitch in [(2,"D2"), (80,"G2"), (138,"A2"), (182,"D2")]:
        midi.addNote(2, 0, note(pitch), start, 5, 118)
        midi.addNote(2, 0, note(pitch)+7, start, 4, 92)
    # Track 4: percussion on GM drum channel 10 (MIDI channel index 9).
    for beat, velocity in [(0,120),(2,105),(30,90),(70,100),(110,105),(150,110),(184,127)]:
        midi.addNote(3, 9, 36, beat, 0.5, velocity)
        midi.addNote(3, 9, 49, beat, 1.0, min(127, velocity))
    for beat in range(82, 164, 2):
        strength = min(122, 68 + (beat-82))
        midi.addNote(3, 9, 35 if beat % 4 == 0 else 38, beat, 0.35, strength)
        if beat % 4 == 0:
            midi.addNote(3, 9, 51, beat, 0.5, min(120, strength))
    for beat in range(184, 196, 2):
        midi.addNote(3, 9, 36, beat, 0.6, 120)
        midi.addNote(3, 9, 49, beat, 1.0, 127)
    with path.open("wb") as f:
        midi.writeFile(f)

async def make_edge_voice(text: str, target: Path) -> bool:
    try:
        import edge_tts
        communicate = edge_tts.Communicate(text, "en-US-ChristopherNeural", rate="-8%", pitch="-12Hz")
        await communicate.save(str(target))
        return target.exists() and target.stat().st_size > 1000
    except Exception as exc:
        print(f"Edge TTS unavailable for segment; trying offline voice: {exc}")
        return False

def make_offline_voice(text: str, target: Path) -> None:
    espeak = shutil.which("espeak-ng") or shutil.which("espeak")
    if espeak:
        subprocess.run([espeak, "-v", "en-us+m3", "-s", "145", "-p", "28", "-a", "175", "-w", str(target), text], check=True)
        return
    import pyttsx3
    engine = pyttsx3.init()
    engine.setProperty("rate", 145)
    engine.setProperty("volume", 1.0)
    engine.save_to_file(text, str(target))
    engine.runAndWait()

def processed_vocal(src: Path) -> AudioSegment:
    import librosa
    raw = AudioSegment.from_file(src).set_frame_rate(SAMPLE_RATE).set_channels(2)
    samples = np.array(raw.get_array_of_samples(), dtype=np.float32)
    samples = samples.reshape((-1, 2)).mean(axis=1) / 32768.0
    # A modest pitch contour plus layered thirds/fifths makes the narration sit in the score.
    # The center vocal remains intelligible; quieter harmonies and slap delay add a produced vocal texture.
    harmonic = []
    for semitones, gain in [(3, -17), (7, -22)]:
        shifted = librosa.effects.pitch_shift(samples, sr=SAMPLE_RATE, n_steps=semitones)
        pcm = np.clip(shifted * 32767.0, -32768, 32767).astype(np.int16).tobytes()
        layer = AudioSegment(data=pcm, sample_width=2, frame_rate=SAMPLE_RATE).set_channels(2) + gain
        harmonic.append(layer)
    center = effects.compress_dynamic_range(raw, threshold=-24.0, ratio=3.0, attack=8, release=120)
    vocal = center.overlay(harmonic[0]).overlay(harmonic[1])
    # Short stereo slap and a restrained room-like tail.
    delay = vocal - 19
    vocal = vocal.overlay(delay, position=115).overlay(delay.pan(0.65), position=235)
    return vocal.fade_in(35).fade_out(180)

def main() -> None:
    midi_path = WORK / "score.mid"
    wav_path = WORK / "music.wav"
    make_score(midi_path)
    sf_candidates = [
        "/usr/share/sounds/sf2/FluidR3_GM.sf2",
        "/usr/share/sounds/sf2/default-GM.sf2",
        *glob.glob("/usr/share/**/FluidR3_GM.sf2", recursive=True),
    ]
    soundfont = next((p for p in sf_candidates if Path(p).is_file()), None)
    if not soundfont:
        raise RuntimeError("General MIDI SoundFont not found. Install fluid-soundfont-gm.")
    fluidsynth = shutil.which("fluidsynth")
    if not fluidsynth:
        raise RuntimeError("FluidSynth executable is missing.")
    subprocess.run([fluidsynth, "-ni", "-F", str(wav_path), "-r", str(SAMPLE_RATE), soundfont, str(midi_path)], check=True)
    music = AudioSegment.from_file(wav_path).set_frame_rate(SAMPLE_RATE).set_channels(2)
    music = music[:DURATION_MS]
    if len(music) < DURATION_MS:
        music += AudioSegment.silent(duration=DURATION_MS-len(music), frame_rate=SAMPLE_RATE).set_channels(2)
    music = music - 5

    voice_bus = AudioSegment.silent(duration=DURATION_MS, frame_rate=SAMPLE_RATE).set_channels(2)
    voice_windows = []
    for index, (start, words) in enumerate(ACTS, 1):
        source = WORK / f"act_{index}.mp3"
        ok = asyncio.run(make_edge_voice(words, source))
        if not ok:
            source = WORK / f"act_{index}.wav"
            make_offline_voice(words, source)
        clip = processed_vocal(source)
        next_start = ACTS[index][0] if index < len(ACTS) else 184_000
        max_len = max(1, next_start - start - 1200)
        if len(clip) > max_len:
            clip = clip[:max_len].fade_out(250)
        voice_windows.append((start, start + len(clip)))
        voice_bus = voice_bus.overlay(clip, position=start)

    # Duck the orchestral bed around each spoken/sung passage, then let the score breathe.
    ducked = music
    for start, end in voice_windows:
        ducked = ducked[:start] + (ducked[start:end] - 10) + ducked[end:]
    master = ducked.overlay(voice_bus)
    # Finale/outro lifts from 3:04 to the end.
    outro_start = 184_000
    master = master[:outro_start] + (master[outro_start:] + 2)
    master = effects.normalize(master, headroom=1.0)[:DURATION_MS]
    if len(master) < DURATION_MS:
        master += AudioSegment.silent(duration=DURATION_MS-len(master), frame_rate=SAMPLE_RATE).set_channels(2)
    target = OUT / "bentley_playz_v3_sigma_extended.mp3"
    master.export(target, format="mp3", bitrate="192k", parameters=["-ar", str(SAMPLE_RATE), "-ac", "2"])
    if len(master) != DURATION_MS:
        raise RuntimeError(f"Internal duration mismatch: {len(master)} ms")
    print(f"Created {target} ({len(master)} ms, stereo, 192 kbps)")
    print(f"Voice windows: {voice_windows}")

if __name__ == "__main__":
    main()
