#!/usr/bin/env python3
"""Source Voice v1 - one free, human-sounding neural voice for Sevz, Great Source AI and SourceBots.

Runs on Kate's tablet (Termux, or proot-distro Ubuntu/Debian inside Termux), loopback only (127.0.0.1:8096).
Engine: Kokoro-82M (Apache-2.0) through kokoro-onnx (int8 ONNX, ~92 MB + 28 MB voices). If Kokoro can't be loaded it
falls back to a Piper voice already on the tablet (for example en_US-lessac-medium from the Sevz manual).

Protocol (the same for every app):
  GET  /health  -> {"ok": true, "engine": "kokoro", "model": "kokoro-v1.0-int8", "sample_rate": 24000, "voices": [...]}
  GET  /voices  -> {"voices": [...]}
  POST /tts     {"text": "...", "voice": "am_michael", "speed": 1.0}  -> audio/wav, 16-bit mono PCM

Setup once:   python source_voice.py --setup
Start:        python source_voice.py            (add --port N to change the port)
"""
import argparse, glob, io, json, os, subprocess, sys, threading, time, urllib.request, wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HOME = os.path.expanduser("~")
DIR = os.path.join(HOME, "source-voice")
MODEL_URL = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/kokoro-v1.0.int8.onnx"
VOICES_URL = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/voices-v1.0.bin"
MODEL = os.path.join(DIR, "kokoro-v1.0.int8.onnx")
VOICES = os.path.join(DIR, "voices-v1.0.bin")
DEFAULT_VOICE = "am_michael"
MAX_CHARS = 1200

engine = {"name": "none", "model": "", "rate": 24000, "voices": [], "obj": None}
lock = threading.Lock()


def log(*a):
    print(time.strftime("%H:%M:%S"), *a, flush=True)


def download(url, path):
    if os.path.exists(path) and os.path.getsize(path) > 1000000:
        log("have", os.path.basename(path)); return
    log("downloading", url)
    tmp = path + ".part"
    with urllib.request.urlopen(url) as r, open(tmp, "wb") as f:
        while True:
            b = r.read(1 << 20)
            if not b: break
            f.write(b)
    os.replace(tmp, path)
    log("saved", path, os.path.getsize(path), "bytes")


def setup():
    os.makedirs(DIR, exist_ok=True)
    pip = [sys.executable, "-m", "pip", "install", "--upgrade", "kokoro-onnx", "soundfile", "numpy"]
    log("installing:", " ".join(pip[3:]))
    rc = subprocess.call(pip)
    if rc != 0:
        log("pip failed (rc %d). In Termux try: pkg install python-numpy && pip install kokoro-onnx ; or run this script inside proot-distro Ubuntu." % rc)
    download(MODEL_URL, MODEL)
    download(VOICES_URL, VOICES)
    try:
        load(); log("setup OK: engine", engine["name"], "voices", len(engine["voices"]))
    except Exception as e:
        log("setup finished but the voice didn't load:", e)


def find_piper():
    pats = [HOME + "/sevz/**/*.onnx", HOME + "/sev/**/*.onnx", HOME + "/*.onnx", HOME + "/piper/**/*.onnx"]
    for p in pats:
        for f in sorted(glob.glob(p, recursive=True)):
            if os.path.exists(f + ".json") and "kokoro" not in f:
                return f
    return None


def load():
    try:
        from kokoro_onnx import Kokoro
        k = Kokoro(MODEL, VOICES)
        try: voices = sorted(k.get_voices())
        except Exception: voices = []
        engine.update(name="kokoro", model="kokoro-v1.0-int8", rate=24000, voices=voices, obj=k)
        k.create("Ready.", voice=DEFAULT_VOICE, speed=1.0, lang="en-us")   # warm up so the first reply is fast
        return
    except Exception as e:
        log("kokoro not available:", e)
    f = find_piper()
    if f:
        from piper import PiperVoice
        v = PiperVoice.load(f)
        rate = getattr(getattr(v, "config", None), "sample_rate", 22050)
        engine.update(name="piper", model=os.path.basename(f), rate=rate, voices=[os.path.basename(f)], obj=v)
        return
    raise RuntimeError("no voice engine: run  python source_voice.py --setup")


def wav_bytes(samples, rate):
    import numpy as np
    a = np.clip(np.asarray(samples, dtype="float32"), -1.0, 1.0)
    pcm = (a * 32767.0).astype("<i2").tobytes()
    bio = io.BytesIO()
    with wave.open(bio, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate); w.writeframes(pcm)
    return bio.getvalue()


def speak(text, voice, speed):
    text = (text or "").strip()[:MAX_CHARS]
    if not text: raise ValueError("empty text")
    speed = max(0.5, min(1.6, float(speed or 1.0)))
    with lock:
        if engine["name"] == "kokoro":
            v = voice if voice in engine["voices"] or not engine["voices"] else DEFAULT_VOICE
            samples, rate = engine["obj"].create(text, voice=v, speed=speed, lang="en-gb" if v.startswith("b") else "en-us")
            return wav_bytes(samples, rate)
        if engine["name"] == "piper":
            bio = io.BytesIO()
            with wave.open(bio, "wb") as w:
                try:
                    from piper import SynthesisConfig
                    engine["obj"].synthesize_wav(text, w, syn_config=SynthesisConfig(length_scale=1.0 / speed))
                except ImportError:
                    engine["obj"].synthesize(text, w, length_scale=1.0 / speed)
            return bio.getvalue()
    raise RuntimeError("no voice engine loaded")


class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a): pass

    def send(self, code, body, ctype):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def js(self, code, obj): self.send(code, json.dumps(obj).encode(), "application/json")

    def do_GET(self):
        if self.path.startswith("/health"):
            ok = engine["name"] != "none"
            self.js(200 if ok else 503, {"ok": ok, "engine": engine["name"], "model": engine["model"], "sample_rate": engine["rate"], "voices": engine["voices"], "protocol": "source-voice/1"})
        elif self.path.startswith("/voices"):
            self.js(200, {"voices": engine["voices"]})
        else:
            self.js(404, {"error": "not found"})

    def do_POST(self):
        if not self.path.startswith("/tts"): return self.js(404, {"error": "not found"})
        try:
            n = int(self.headers.get("Content-Length") or 0)
            if n <= 0 or n > 65536: return self.js(400, {"error": "bad length"})
            req = json.loads(self.rfile.read(n).decode("utf-8"))
            t0 = time.time()
            body = speak(req.get("text", ""), req.get("voice") or DEFAULT_VOICE, req.get("speed", 1.0))
            log("tts %d chars -> %d bytes in %.2f s" % (len(req.get("text", "")), len(body), time.time() - t0))
            self.send(200, body, "audio/wav")
        except ValueError as e:
            self.js(400, {"error": str(e)})
        except Exception as e:
            self.js(500, {"error": str(e)})


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--setup", action="store_true")
    ap.add_argument("--port", type=int, default=8096)
    a = ap.parse_args()
    if a.setup: setup(); return
    load()
    log("Source Voice ready on 127.0.0.1:%d engine=%s model=%s voices=%d" % (a.port, engine["name"], engine["model"], len(engine["voices"])))
    ThreadingHTTPServer(("127.0.0.1", a.port), H).serve_forever()


if __name__ == "__main__":
    main()
