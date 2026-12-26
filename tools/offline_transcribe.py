"""Offline speech inference with an explicitly supplied local Whisper model."""
import argparse
import json
from pathlib import Path

def transcribe(audio, model):
    from faster_whisper import WhisperModel
    audio, model = Path(audio), Path(model)
    if not audio.is_file() or not model.is_dir():
        raise ValueError("Local audio and model directory required")
    engine = WhisperModel(str(model.resolve()), device="cpu", compute_type="int8", local_files_only=True)
    segments, info = engine.transcribe(str(audio.resolve()), beam_size=5)
    result = [{"start": s.start, "end": s.end, "text": s.text} for s in segments]
    if not any(s["text"].strip() for s in result):
        raise ValueError("No speech recognized")
    return {"engine": "faster-whisper", "language": info.language, "language_probability": info.language_probability, "segments": result, "requires_user_confirmation": True}

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("audio")
    parser.add_argument("model")
    args = parser.parse_args()
    print(json.dumps(transcribe(args.audio, args.model), ensure_ascii=False))
