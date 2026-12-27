"""Prepare the local Android build inputs. The installed app uses APK assets."""

import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tarfile
from concurrent.futures import ThreadPoolExecutor


SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
SMALL100 = "https://huggingface.co/casawolice/small100-onnx/resolve/5c2c73ac70bee9c58f5a7ac5e84a36bee25db8ee"
VOICES = {
    "pt": "pt_BR-faber-medium",
    "nl": "nl_NL-ronnie-medium",
    "en": "en_US-lessac-medium",
    "fr": "fr_FR-siwis-medium",
    "de": "de_DE-thorsten-medium",
}


def download(root, name, url):
    path = root / name
    if path.is_file() and path.stat().st_size:
        return path
    path.parent.mkdir(parents=True, exist_ok=True)
    part = path.with_suffix(path.suffix + ".download")
    subprocess.run(["curl", "-fLsS", "--retry", "3", "-o", str(part), url], check=True)
    part.replace(path)
    return path


def copy_entry(archive, member, destination):
    destination.parent.mkdir(parents=True, exist_ok=True)
    with archive.extractfile(member) as source, destination.open("wb") as target:
        shutil.copyfileobj(source, target)


def prepare_translation(root):
    dest = root / "assets" / "translation"
    dest.mkdir(parents=True, exist_ok=True)
    translation = root / "small100"
    converted = translation / "converted"
    for name in ("encoder", "decoder"):
        source = translation / f"{name}.onnx"
        packed = converted / f"{name}.basic.ort"
        if not packed.is_file() or packed.stat().st_mtime < source.stat().st_mtime:
            subprocess.run([sys.executable, "-m", "onnxruntime.tools.convert_onnx_models_to_ort",
                            str(source), "--output_dir", str(converted), "--optimization_style", "Fixed",
                            "--target_platform", "arm"], check=True,
                           env={**os.environ, "ORT_CONVERT_ONNX_MODELS_TO_ORT_OPTIMIZATION_LEVEL": "basic"})
        source = packed
        target = dest / f"{name}.ort"
        if not target.exists() or target.stat().st_size != source.stat().st_size:
            shutil.copyfile(source, target)
        (dest / f"{name}.onnx").unlink(missing_ok=True)
    tokenizer = json.loads((translation / "tokenizer.json").read_text(encoding="utf-8"))
    with (dest / "vocabulary.tsv").open("w", encoding="utf-8", newline="\n") as out:
        for piece, index in tokenizer["model"]["vocab"].items():
            out.write(f"{index}\t{piece}\n")
        for token in tokenizer["added_tokens"]:
            piece = token["content"]
            if piece not in tokenizer["model"]["vocab"]:
                out.write(f"{token['id']}\t{piece}\n")
        for merge in tokenizer["model"]["merges"]:
            out.write((merge if isinstance(merge, str) else " ".join(merge)) + "\n")


def prepare_whisper(root, model, directory="whisper"):
    folder = f"sherpa-onnx-whisper-{model}"
    files = {
        f"{model}-encoder.int8.onnx": "encoder.onnx",
        f"{model}-decoder.int8.onnx": "decoder.onnx",
        f"{model}-tokens.txt": "tokens.txt",
    }
    with tarfile.open(root / f"whisper-{model}.tar.bz2") as archive:
        for member in archive:
            name = Path(member.name).name
            if member.isfile() and name in files:
                copy_entry(archive, member, root / "assets" / directory / files.pop(name))
    if files:
        raise ValueError(f"Missing Whisper {folder} entries: {', '.join(files)}")


def prepare_piper(root):
    for language, voice in VOICES.items():
        with tarfile.open(root / f"piper-{language}.tar.bz2") as archive:
            folder = root / "assets" / "voices"
            required = {f"{voice}.onnx": "voice.onnx", "tokens.txt": "tokens.txt", "MODEL_CARD": "MODEL_CARD"}
            for member in archive:
                if not member.isfile():
                    continue
                parts = Path(member.name).parts[1:]
                if parts[0] in required:
                    copy_entry(archive, member, folder / language / required.pop(parts[0]))
                elif language == "de" and parts[0] == "espeak-ng-data" and ".." not in parts:
                    copy_entry(archive, member, folder.joinpath(*parts))
            if required:
                raise ValueError(f"Missing Piper {language} entries: {', '.join(required)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(os.environ.get("LOCALAPPDATA", Path.home())) / "TradutorBuild")
    parser.add_argument("--whisper", choices=("base", "small"), default="base")
    parser.add_argument("--translation-only", action="store_true")
    args = parser.parse_args()
    args.root.mkdir(parents=True, exist_ok=True)
    files = {
        "small100/tokenizer.json": f"{SMALL100}/tokenizer.json",
        "small100/encoder.onnx": f"{SMALL100}/onnx/encoder_model.onnx",
        "small100/decoder.onnx": f"{SMALL100}/onnx/decoder_model_merged.onnx",
    }
    if not args.translation_only:
        model = args.whisper
        files["sherpa.aar"] = f"{SHERPA}/v1.12.23/sherpa-onnx-static-link-onnxruntime-1.12.23.aar"
        files[f"whisper-{model}.tar.bz2"] = f"{SHERPA}/asr-models/sherpa-onnx-whisper-{model}.tar.bz2"
        files["whisper-small.tar.bz2"] = f"{SHERPA}/asr-models/sherpa-onnx-whisper-small.tar.bz2"
        for language, voice in VOICES.items():
            files[f"piper-{language}.tar.bz2"] = f"{SHERPA}/tts-models/vits-piper-{voice}.tar.bz2"
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(lambda entry: download(args.root, *entry), files.items()))
    prepare_translation(args.root)
    if not args.translation_only:
        prepare_whisper(args.root, args.whisper)
        prepare_whisper(args.root, "small", "whisper-accurate")
        prepare_piper(args.root)


if __name__ == "__main__":
    main()
