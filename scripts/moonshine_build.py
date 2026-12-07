"""Pinned German Moonshine runtime and model shared by both APK builds."""
import hashlib
from pathlib import Path
import urllib.request
import zipfile

MOON_AAR_SHA = "65282ac1a1381ee99ecf1190f9059c9ef41684e8afb3fea90db8ca150865b52d"
MOON_MODEL = {
    "adapter.ort": "be438a3eb12ba3697a9e474d20f899e52d8e27b43a6fc4c4c809d2a099646744",
    "cross_kv.ort": "0c329cbf001bebbb9e34835e95676b9eb29e010405da46f65af511b8da16620e",
    "decoder_kv.ort": "7da8ac9a1da2a486158ccde88c756fd876bf7f11ef1c2ba14b80e8edcd30028c",
    "encoder.ort": "f31ef482f940e23af87906aeec986bf2e0a4862cad577bbc745264caab5a1858",
    "frontend.model.ort": "a93453223d93aa41d21691568cde3a01125fe00710a5f7004a825e1a322d3025",
    "frontend.weights.ort": "8b417e2e0ee762e34d7163d24383823bb8bd1d037fb6966c32b3f86a3de4961f",
    "streaming_config.json": "12d16c7f5ea6734d197b79baf47914ea7e996d6fca8d303a19aca10d0617cecc",
    "tokenizer.bin": "5725ad3771a1339802f8cebeda0fa8f7723f5282b1ee726c2544774d7399b9a7",
}

MOON_AAR_URL = "https://repo.maven.apache.org/maven2/ai/moonshine/moonshine-voice/0.1.6/moonshine-voice-0.1.6.aar"
MOON_MODEL_URL = "https://download.moonshine.ai/model/small-streaming-de/quantized_26_08_24/"

def require_digest(path, expected):
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
            raise ValueError(f"Hash mismatch: {path.name}")



def download(path, url, digest):
    if not path.is_file():
        path.parent.mkdir(parents=True, exist_ok=True)
        temporary = path.with_suffix(path.suffix + ".download")
        urllib.request.urlretrieve(url, temporary)
        require_digest(temporary, digest)
        temporary.replace(path)
    require_digest(path, digest)


def package_model(model_dir, output):
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED) as target:
        for name, digest in MOON_MODEL.items():
            source = model_dir / name
            require_digest(source, digest)
            target.write(source, name)


def prepare(cache, assets, model_dir=None):
    stage = cache / "asr-device"
    aar = stage / "moonshine-voice-0.1.6.aar"
    download(aar, MOON_AAR_URL, MOON_AAR_SHA)
    if model_dir is None:
        model_dir = stage / "german-small-streaming"
        for name, digest in MOON_MODEL.items():
            download(model_dir / name, MOON_MODEL_URL + name, digest)
    package_model(Path(model_dir), assets / "moonshine-de.zip")
    with zipfile.ZipFile(aar) as source:
        (stage / "moonshine.jar").write_bytes(source.read("classes.jar"))
        for name in source.namelist():
            if name.startswith("jni/arm64-v8a/") and name.endswith(".so"):
                source.extract(name, stage)
    return stage / "moonshine.jar", stage / "jni/arm64-v8a"
