#!/usr/bin/env python3
"""
Builds the voice pack that the app downloads for the VieNeu-TTS voices: VieNeu-TTS v3 Nano with its weights
quantized, a few preset voices, a word to phoneme table and ONNX Runtime for 64-bit Android phones.

pip install vieneu==3.9.2 onnx onnxruntime
apt install wamerican-small
python3 tools/vieneu/build_voice_pack.py <output.zip>

Upload the file as a release asset, then update the URL, SHA-256 and size in VieNeu.java.
"""
import hashlib
import io
import itertools
import json
import re
import sys
import tempfile
import unicodedata
import urllib.request
import zipfile
from pathlib import Path

import numpy as np
import onnx
import sea_g2p
import vieneu
from huggingface_hub import hf_hub_download
from onnx import TensorProto, helper, numpy_helper
from onnxruntime.quantization import QuantType, quantize_dynamic

REPO = "pnnbao-ump/VieNeu-TTS-v3-Nano"
REVISION = "58743fbdfbc6675cfdbe7b6f6d75489660cb16d9"
VOICES = ["Mai Anh", "Trúc Ly", "Minh Quân", "Hữu Quân"]
ORT = "1.22.0"  # must match the version in extensions/extension/build.gradle.kts; later ones send telemetry
ORT_AAR = f"https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/{ORT}/onnxruntime-android-{ORT}.aar"

ONSETS = "b c ch d đ g gh gi h k kh l m n ng ngh nh p ph q qu r s t th tr v x".split() + [""]
RIMES = """a ac ach ai am an ang anh ao ap at au ay e ec em en eng eo ep et i ia ich im in inh ip it iu o oa oac oach oai
oam oan oang oanh oao oap oat oay oc oe oem oen oeo oet oi om on ong oong ooc op ot u ua uc ue ui um un ung up ut uy uya uych uyn
uynh uyt uyu y ê êch êm ên ênh êp êt êu iê iêc iêm iên iêng iêp iêt iêu yêm yên yêng yêt yêu ô ôc ôi ôm ôn ông ôp ôt uôc uôi uôm
uôn uông uôt uê uêch uên uênh uyê uyên uyêt uân uâng uât uây uơ â âc âm ân âng âp ât âu ây ă ăc ăm ăn ăng ăp ăt oăc oăm oăn oăng
oăt ơ ơi ơm ơn ơp ơt ư ưa ưc ưi ưng ưt ưu ươc ươi ươm ươn ương ươp ươt ươu uă uăn uăng uăt uăc""".split()
# English words people mix into Vietnamese, besides the ones in ENGLISH_WORDS.
LOANWORDS = """wifi internet online offline facebook zalo youtube tiktok google messenger iphone ipad samsung xiaomi android app web
website email gmail livestream selfie smartphone laptop tablet bluetooth shipper shopee lazada tiki grab uber momo netflix pizza
hamburger pepsi coca cola karaoke sofa robot drone ok okay hello hi bye yoosee""".split()
ENGLISH_WORDS = "/usr/share/dict/american-english-small"
TONES = ["", "\u0300", "\u0301", "\u0309", "\u0303", "\u0323"]


def quantize(source: str, target: Path):
    quantize_dynamic(source, target, op_types_to_quantize=["MatMul", "Gemm"], per_channel=True,
                     weight_type=QuantType.QInt8)
    # Convolutions stay float: store them in half precision and cast them back when the model loads.
    model = onnx.load(target)
    casts = []
    for tensor in model.graph.initializer:
        if tensor.data_type == TensorProto.FLOAT and np.prod(tensor.dims) > 4096:
            name = tensor.name
            tensor.CopyFrom(numpy_helper.from_array(numpy_helper.to_array(tensor).astype(np.float16), name + "_half"))
            casts.append(helper.make_node("Cast", [name + "_half"], [name], to=TensorProto.FLOAT))
    for cast in casts:
        model.graph.node.insert(0, cast)
    onnx.save(model, target)


def spellings(syllable: str):
    """A syllable with each tone, in both the old and the new style (hòa, hoà)."""
    for tone in TONES:
        if not tone:
            yield syllable
            continue
        vowels = [i for i, c in enumerate(syllable) if c in "aeiouyăâêôơư"]
        for i in vowels:
            yield unicodedata.normalize("NFC", syllable[:i + 1] + tone + syllable[i + 1:])


def phonemes(vocabulary: set) -> str:
    """Lines of "word<tab>phonemes". Every word sounds the same wherever it stands, so a table is enough."""
    g2p = sea_g2p.G2P(lang="vi")
    dictionary = set((Path(sea_g2p.__file__).parent / "sea_g2p.bin").read_bytes().split(b"\0"))
    candidates = {s for onset, rime in itertools.product(ONSETS, RIMES) for s in spellings(onset + rime)}
    vietnamese = {s for s in candidates if s.encode() in dictionary}
    english = {w for w in Path(ENGLISH_WORDS).read_text().split() + LOANWORDS if re.fullmatch("[a-z]+", w)} - vietnamese
    words = sorted(vietnamese | english | set("bcdfghjklmnpqstvxz"))
    lines = []
    for word, sound in zip(words, g2p.convert(words, prefer_vi=True)):
        sound = sound.strip()
        if sound and " " not in sound and set(sound) <= vocabulary:
            lines.append(f"{word}\t{sound}")
    print(len(vietnamese), "Vietnamese and", len(english), "English words,", len(lines), "kept")
    return "\n" + "\n".join(lines) + "\n"


def main(target: str):
    fetch = lambda name: hf_hub_download(REPO, name, revision=REVISION)
    config = json.loads(Path(fetch("config.json")).read_text(encoding="utf-8"))
    constants = np.load(fetch("constants.npz"))
    presets = json.loads((Path(vieneu.__file__).parent / "assets/voices_v3_nano.json").read_text(encoding="utf-8"))["presets"]
    floats = lambda *arrays: b"".join(np.asarray(a, dtype="<f4").tobytes() for a in arrays)
    files = {
        # One phoneme character per line, its number is the line number.
        "vocab.txt": "\n".join(c if len(c) == 1 else "" for c, _ in sorted(config["vocab"].items(), key=lambda x: x[1])),
        "words.txt": phonemes({c for c in config["vocab"] if len(c) == 1}),
        "none.bin": floats(constants["null_spk"], constants["null_style"]),
        "voices.txt": "\n".join(f"{name}\t{presets[name]['gender']}" for name in VOICES),
        "NOTICE.txt": "VieNeu-TTS v3 Nano (modified: quantized) and sea-g2p by Pham Nguyen Ngoc Bao, Apache License 2.0, "
                      "https://github.com/pnnbao97/VieNeu-TTS\nONNX Runtime by Microsoft, MIT License, "
                      "https://github.com/microsoft/onnxruntime\n",
        "LICENSE.txt": next(Path(sea_g2p.__file__).parent.parent.glob("sea_g2p-*.dist-info/licenses/LICENSE")).read_bytes(),
    }
    for i, name in enumerate(VOICES):
        files[f"voice{i}.bin"] = floats(presets[name]["speaker_emb"], presets[name]["style"])
    with tempfile.TemporaryDirectory() as folder:
        for graph in ("text_encoder", "vector_estimator", "codec_decoder"):
            quantize(fetch(graph + ".onnx"), Path(folder, graph))
            files[graph + ".onnx"] = Path(folder, graph).read_bytes()
    files["duration_predictor.onnx"] = Path(fetch("duration_predictor.onnx")).read_bytes()
    with zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(ORT_AAR).read())) as aar:
        for name in ("libonnxruntime.so", "libonnxruntime4j_jni.so"):
            files[name] = aar.read("jni/arm64-v8a/" + name)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as pack:
        for name, data in files.items():
            print(f"{len(data):>10} {name}")
            pack.writestr(zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)), data, zipfile.ZIP_DEFLATED)
    data = Path(target).read_bytes()
    print(len(data), hashlib.sha256(data).hexdigest())


if __name__ == "__main__":
    main(sys.argv[1])
