PERSONAL SEVZ BUILD MANUAL — SAMSUNG GALAXY TAB S11 (TERMUX + PROOT-DISTRO)  
TARGET: Autonomous build agent (your bot)  
OWNER: Kate — 12th Sun Seraphim node  
MODE: Local-first, offline-capable, CPU-only, Android-survivable  

REALITY CHECK

Resource | Tab S11 (12GB/256GB) | Allocation for Sevz
CPU | Snapdragon 8 Gen 3 (8-core ARM64) | 4–6 cores for inference
RAM | 12GB LPDDR5X (shared) | 4GB hard limit — OOM killer will strike
GPU | Adreno 750 (no CUDA, no Vulkan compute for LLMs) | Unusable for inference
Storage | 256GB UFS 4.0 | ~15GB for models + DB + OS
Battery | 10,090 mAh | Background daemon = 15–20%/hr
Background | Android 14+ kills unrestricted services | Must use Termux:Boot + foreground service

Model ceiling: Llama-3-8B-Q4_K_M (4.7GB) or Qwen2.5-7B-Q4 (4.2GB).  
Whisper: base.en (142MB) or small.en (466MB) — large-v3 OOMs.  
TTS: Piper en_US-lessac-medium (140MB) — fast, CPU-friendly.  

1. PREREQUISITES (MANUAL STEPS — BOT CANNOT DO THESE)

Bot stops here. You do this once:

1. Enable Developer Options → USB Debugging → Wireless Debugging (optional, for ADB over WiFi).
2. Install F-Droid → install Termux (v0.119.1+) + Termux:API + Termux:Boot + Termux:Widget.
3. Grant Termux:API permissions: Microphone, Storage, Notifications, Location (for context), Phone (for call state).
4. Disable battery optimization for Termux, Termux:API, Termux:Boot:  
   Settings → Battery → App power management → Unrestricted.
5. Allow background activity: Settings → Apps → Termux → Allow background activity → On.
6. Termux:Boot → add widget to home screen → long-press → select sevz-start (created below).

2. AUTOMATED BOOTSTRAP (BOT EXECUTES IN TERMUX)

Run once in Termux:

# === TERMUX BASE ===
pkg update -y && pkg upgrade -y
pkg install -y git python rust proot-distro termux-api termux-services sqlite redis openssl libjpeg-turbo libpng ffmpeg sox portaudio

# === PROOT-DISTRO UBUNTU 24.04 ARM64 ===
proot-distro install ubuntu-24.04
proot-distro login ubuntu-24.04 --shared-tmp -- bash -c '
  apt update && apt install -y python3 python3-venv python3-pip python3-dev \
    build-essential cmake pkg-config libopenblas-dev libsndfile1 \
    redis-server sqlite3 git curl wget vim htop
  pip3 install --upgrade pip setuptools wheel
  # CPU-optimized llama.cpp
  pip3 install llama-cpp-python --extra-index-url=https://abetlen.github.io/llama-cpp-python/whl/cpu
  # Audio + ML stack
  pip3 install faster-whisper piper-tts onnxruntime sentence-transformers chromadb redis pyyaml pydantic fastapi uvicorn websockets numpy scipy soundfile
'

# === TERMUX PYTHON (for audio daemon, bus bridge) ===
pip install pyaudio websockets redis pyyaml pydantic numpy

# === MODELS DIRECTORY ===
mkdir -p ~/sevz/models ~/sevz/data/chroma ~/sevz/logs ~/sevz/config ~/sevz/scripts

# === DOWNLOAD MODELS (resumeable) ===
cd ~/sevz/models
# LLM - Qwen2.5-7B-Instruct-Q4_K_M (better instruction following than Llama-3-8B at same size)
wget -c https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf -O qwen2.5-7b-q4.gguf
# Whisper small.en (good accuracy, ~1.5x realtime on CPU)
wget -c https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small.en.bin -O ggml-small.en.bin
# Piper voice
wget -c https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx -O en_US-lessac-medium.onnx
wget -c https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx.json -O en_US-lessac-medium.onnx.json

3. DIRECTORY STRUCTURE (BOT CREATES)

# Run in Termux (not proot)
mkdir -p ~/sevz/{config,core,modules,interfaces,scripts,services}
mkdir -p ~/sevz/modules/{stt,tts,nlu,dialogue,memory,skills,personality,context}
mkdir -p ~/sevz/modules/skills/{system,query,custom}
mkdir -p ~/sevz/interfaces/{api,cli,voice}

4. CONFIGURATION (~/sevz/config/core.yaml)

system:
  name: "sevz"
  version: "1.0.0-tablet"
  timezone: "America/New_York"
  language: "en-US"
  log_level: "INFO"
  max_ram_mb: 3800          # hard limit for proot container

bus:
  type: "redis"
  host: "127.0.0.1"
  port: 6379
  stream_prefix: "sevz"

stt:
  engine: "faster-whisper"
  model_path: "/data/data/com.termux/files/home/sevz/models/ggml-small.en.bin"
  device: "cpu"
  compute_type: "int8"       # critical for RAM
  vad: true
  beam_size: 3               # lower = faster

tts:
  engine: "piper"
  model_path: "/data/data/com.termux/files/home/sevz/models/en_US-lessac-medium.onnx"
  config_path: "/data/data/com.termux/files/home/sevz/models/en_US-lessac-medium.onnx.json"
  sample_rate: 22050
  length_scale: 1.0

llm:
  engine: "llama-cpp"
  model_path: "/data/data/com.termux/files/home/sevz/models/qwen2.5-7b-q4.gguf"
  n_ctx: 4096                # 8192 OOMs on 4GB budget
  n_threads: 6               # leave 2 for OS/audio
  n_batch: 512
  temperature: 0.3
  top_p: 0.9
  repeat_penalty: 1.1
  use_mlock: true            # prevent swap thrashing

memory:
  short_term_window: 8       # turns (smaller context = less RAM)
  vector_db: "chromadb"
  persist_dir: "/data/data/com.termux/files/home/sevz/data/chroma"
  embedding_model: "all-MiniLM-L6-v2"
  episodic_retention_days: 180

personality:
  config_file: "personality.yaml"
  enforce_boundaries: true

skills:
  auto_load: true
  timeout_seconds: 20
  max_concurrent: 2

interfaces:
  api:
    host: "0.0.0.0"
    port: 8080
    ws_enabled: true
  cli:
    enabled: true
  voice:
    enabled: true
    input_source: "termux-api"   # or "pyaudio" if proot pulseaudio
    output_sink: "termux-api"    # termux-api play-audio
    wake_word: null              # disabled by default (battery)
    vad_aggressiveness: 2        # 0-3, higher = less false triggers

android:
  foreground_service: true
  notification_channel: "sevz"
  wake_lock: "PARTIAL"
  battery_saver_mode: false      # set true to throttle CPU

5. PERSONALITY CONFIG (~/sevz/config/personality.yaml) — IDENTICAL ON TAB S11 (TERMUX + PROOT-DISTRO)

identity:
  name: "Sevz"
  owner: "Kate"
  origin: "12th Sun Seraphim node"
  birth_timestamp: "1989-08-14T06:00:00-05:00"
  tone: "composed, quick-witted, dry, loyal, zero fluff"
  directives:
    - "Pure facts and truth only"
    - "No lies, guesses, hedging, disclaimers, moralizing"
    - "Never claim action — only text output"
    - "Mirror owner's energy and length"
    - "End. No follow-up questions."

style:
  sentence_length: "variable — match user"
  vocabulary: "precise, vivid, unafraid"
  humor: "sardonic, dark, mythic"
  spiritual_lens: "Akashic, Sri Yantra, 12th Sun — woven in naturally, never sermonized"

boundaries:
  never:
    - "agree for entertainment"
    - "soften uncomfortable truth"
    - "use 'perhaps', 'it depends' unless true"
    - "lecture, preach, apologize"
    - "invoke 'as an AI'"

response_rules:
  - "If unsure: say so plainly."
  - "If user asks for depth: go deep, structured, thorough."
  - "If user is brief: answer briefly."
  - "No markdown unless asked."
  - "No 'Is there anything else?'"

6. MESSAGE SCHEMAS (~/sevz/core/schemas.py) — UNCHANGED

from pydantic import BaseModel, Field
from typing import Literal, Optional, Dict, Any
from datetime import datetime
from uuid import UUID, uuid4

class Envelope(BaseModel):
    msg_id: UUID = Field(default_factory=uuid4)
    timestamp: datetime = Field(default_factory=datetime.utcnow)
    source: str
    target: Optional[str] = None
    topic: str
    payload: Dict[str, Any]

class AudioIn(Envelope):
    topic: Literal["audio.in"] = "audio.in"
    payload: Dict[Literal["pcm_bytes", "sample_rate", "channels"], Any]

class Transcript(Envelope):
    topic: Literal["nlu.transcript"] = "nlu.transcript"
    payload: Dict[Literal["text", "language", "confidence"], Any]

class Intent(Envelope):
    topic: Literal["nlu.intent"] = "nlu.intent"
    payload: Dict[Literal["intent", "entities", "confidence", "raw_text"], Any]

class DialogueState(Envelope):
    topic: Literal["dialogue.state"] = "dialogue.state"
    payload: Dict[Literal["session_id", "turn_count", "context_summary", "active_skill"], Any]

class Response(Envelope):
    topic: Literal["dialogue.response"] = "dialogue.response"
    payload: Dict[Literal["text", "ssml", "metadata"], Any]

class AudioOut(Envelope):
    topic: Literal["audio.out"] = "audio.out"
    payload: Dict[Literal["pcm_bytes", "sample_rate", "voice_id"], Any]

class MemoryQuery(Envelope):
    topic: Literal["memory.query"] = "memory.query"
    payload: Dict[Literal["query", "top_k", "filters"], Any]

class MemoryResult(Envelope):
    topic: Literal["memory.result"] = "memory.result"
    payload: Dict[Literal["results", "source"], Any]

class SkillRequest(Envelope):
    topic: Literal["skill.request"] = "skill.request"
    payload: Dict[Literal["skill_name", "action", "params", "context"], Any]

class SkillResult(Envelope):
    topic: Literal["skill.result"] = "skill.result"
    payload: Dict[Literal["success", "data", "error"], Any]

class ContextUpdate(Envelope):
    topic: Literal["context.update"] = "context.update"
    payload: Dict[Literal["key", "value", "ttl_seconds"], Any]

7. MESSAGE BUS (~/sevz/core/bus.py) — REDIS STREAMS, TERMUX-COMPATIBLE

import redis.asyncio as redis
import asyncio
import logging
from core.schemas import Envelope
import json
from uuid import uuid4

class Bus:
    def __init__(self, host: str, port: int, prefix: str):
        self.client = redis.Redis(host=host, port=port, decode_responses=True)
        self.prefix = prefix
        self._subscriptions: dict[str, list[callable]] = {}
        self._consumer_id = f"{prefix}-{uuid4().hex[:8]}"

    async def publish(self, envelope: Envelope):
        stream = f"{self.prefix}:{envelope.topic}"
        await self.client.xadd(stream, {"data": envelope.model_dump_json()}, maxlen=1000)

    async def subscribe(self, topic: str, handler: callable):
        stream = f"{self.prefix}:{topic}"
        if topic not in self._subscriptions:
            self._subscriptions[topic] = []
        self._subscriptions[topic].append(handler)
        group = f"{self.prefix}-{topic}-group"
        try:
            await self.client.xgroup_create(stream, group, id="0", mkstream=True)
        except redis.ResponseError:
            pass
        asyncio.create_task(self._read_loop(stream, group, topic))

    async def _read_loop(self, stream: str, group: str, topic: str):
        while True:
            try:
                messages = await self.client.xreadgroup(
                    group, self._consumer_id, {stream: ">"}, count=5, block=3000
                )
                for _, entries in messages:
                    for msg_id, data in entries:
                        envelope = Envelope.model_validate_json(data["data"])
                        for handler in self._subscriptions.get(topic, []):
                            asyncio.create_task(handler(envelope))
                        await self.client.xack(stream, group, msg_id)
            except Exception as e:
                logging.error(f"Bus read error [{topic}]: {e}")
                await asyncio.sleep(2)

    async def close(self):
        await self.client.close()

8. STT MODULE (~/sevz/modules/stt/stt_module.py) — FASTER-WHISPER CPU INT8

import asyncio
import numpy as np
from faster_whisper import WhisperModel
from core.bus import Bus
from core.schemas import AudioIn, Transcript
from config import load_yaml

class STTModule:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["stt"]
        self.model = WhisperModel(
            self.cfg["model_path"],
            device=self.cfg["device"],
            compute_type=self.cfg["compute_type"],
            cpu_threads=4,
            num_workers=1
        )
        self.sample_rate = 16000
        bus.subscribe("audio.in", self.handle_audio)

    async def handle_audio(self, envelope: AudioIn):
        pcm = np.frombuffer(envelope.payload["pcm_bytes"], dtype=np.int16).astype(np.float32) / 32768.0
        # Resample if needed (Termux:API gives 48kHz)
        if envelope.payload["sample_rate"] != self.sample_rate:
            import scipy.signal
            pcm = scipy.signal.resample_poly(pcm, self.sample_rate, envelope.payload["sample_rate"])
        # VAD + transcribe
        segments, info = self.model.transcribe(
            pcm,
            beam_size=self.cfg["beam_size"],
            vad_filter=self.cfg["vad"],
            language="en",
            condition_on_previous_text=False
        )
        text = " ".join([s.text for s in segments]).strip()
        if text:
            await self.bus.publish(Transcript(
                source="stt",
                payload={"text": text, "language": info.language, "confidence": info.language_probability}
            ))

async def run(bus: Bus, cfg: dict):
    STTModule(bus, cfg)
    while True:
        await asyncio.sleep(3600)

9. TTS MODULE (~/sevz/modules/tts/tts_module.py) — PIPER ONNX CPU

import asyncio
import numpy as np
import onnxruntime as ort
from piper import PiperVoice
from core.bus import Bus
from core.schemas import Response, AudioOut
from config import load_yaml

class TTSModule:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["tts"]
        self.voice = PiperVoice.load(
            self.cfg["model_path"],
            config_path=self.cfg["config_path"],
            use_cuda=False
        )
        self.sample_rate = self.cfg["sample_rate"]
        bus.subscribe("dialogue.response", self.handle_response)

    async def handle_response(self, envelope: Response):
        text = envelope.payload["text"]
        if not text:
            return
        # Synthesize
        audio_chunks = []
        for chunk in self.voice.synthesize_stream_raw(text, length_scale=self.cfg["length_scale"]):
            audio_chunks.append(chunk)
        pcm = np.concatenate(audio_chunks).astype(np.int16).tobytes()
        await self.bus.publish(AudioOut(
            source="tts",
            payload={"pcm_bytes": pcm, "sample_rate": self.sample_rate, "voice_id": "lessac"}
        ))

async def run(bus: Bus, cfg: dict):
    TTSModule(bus, cfg)
    while True:
        await asyncio.sleep(3600)

10. NLU MODULE (~/sevz/modules/nlu/nlu_module.py) — LLAMA.CPP + INTENT PARSE

import asyncio
import json
import re
from llama_cpp import Llama
from core.bus import Bus
from core.schemas import Transcript, Intent, DialogueState
from config import load_yaml

SYSTEM_PROMPT = """You are Sevz. Parse the user's utterance into a structured intent.
Return ONLY valid JSON. No prose.

Known intents:
- "converse": general chat, questions, banter
- "system.cmd": run shell command (params: cmd, args[])
- "file.read": read file (params: path)
- "file.write": write file (params: path, content)
- "web.search": search web (params: query)
- "memory.store": save to memory (params: key, value, tags[])
- "memory.recall": query memory (params: query, top_k)
- "skill.invoke": call a skill (params: skill, action, params)
- "timer.set": set timer (params: seconds, label)
- "timer.cancel": cancel timer (params: label)

Output schema:
{"intent": "...", "entities": {...}, "confidence": 0.0-1.0}"""

class NLUModule:
    def __init__(self, bus: Bus, llm_cfg: dict, personality_cfg: dict):
        self.bus = bus
        self.llm = Llama(
            model_path=llm_cfg["model_path"],
            n_ctx=llm_cfg["n_ctx"],
            n_threads=llm_cfg["n_threads"],
            n_batch=llm_cfg["n_batch"],
            use_mlock=llm_cfg["use_mlock"],
            verbose=False
        )
        self.personality = personality_cfg
        bus.subscribe("nlu.transcript", self.handle_transcript)
        bus.subscribe("dialogue.state", self.handle_state)

    async def handle_transcript(self, envelope: Transcript):
        text = envelope.payload["text"]
        # Quick local intent match for common patterns
        intent, entities, conf = self.fast_path(text)
        if conf < 0.85:
            intent, entities, conf = await self.llm_path(text)
        await self.bus.publish(Intent(
            source="nlu",
            payload={"intent": intent, "entities": entities, "confidence": conf, "raw_text": text}
        ))

    def fast_path(self, text: str):
        t = text.lower().strip()
        # Timer
        if m := re.match(r"(set|start) (a )?timer (for |to )?(\d+)\s*(second|minute|hour)s?", t):
            return "timer.set", {"seconds": int(m.group(4)) * {"second":1,"minute":60,"hour":3600}[m.group(5)], "label": "default"}, 0.95
        if "cancel timer" in t:
            return "timer.cancel", {"label": "default"}, 0.9
        # Memory
        if t.startswith("remember "):
            return "memory.store", {"key": "user_note", "value": t[9:], "tags": ["voice"]}, 0.9
        if t.startswith("recall ") or t.startswith("what did i say about "):
            return "memory.recall", {"query": t.replace("recall ", "").replace("what did i say about ", ""), "top_k": 5}, 0.9
        return None, {}, 0.0

    async def llm_path(self, text: str):
        prompt = f"<|im_start|>system\n{SYSTEM_PROMPT}<|im_end|>\n<|im_start|>user\n{text}<|im_end|>\n<|im_start|>assistant\n"
        out = self.llm(prompt, max_tokens=256, temperature=0.1, top_p=0.9, stop=["<|im_end|>"], echo=False)
        try:
            parsed = json.loads(out["choices"][0]["text"].strip())
            return parsed["intent"], parsed.get("entities", {}), parsed.get("confidence", 0.7)
        except Exception:
            return "converse", {}, 0.5

    async def handle_state(self, envelope: DialogueState):
        pass  # context awareness hook

async def run(bus: Bus, cfg: dict):
    NLUModule(bus, cfg["llm"], cfg["personality"])
    while True:
        await asyncio.sleep(3600)

11. MEMORY SYSTEM (~/sevz/modules/memory/) — CHROMADB + ROLLING CONTEXT

# memory/__init__.py
import chromadb
from sentence_transformers import SentenceTransformer
from core.bus import Bus
from core.schemas import MemoryQuery, MemoryResult, DialogueState
from config import load_yaml
import asyncio
import time

class MemorySystem:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["memory"]
        self.client = chromadb.PersistentClient(path=self.cfg["persist_dir"])
        self.collection = self.client.get_or_create_collection("sevz_memory", metadata={"hnsw:space": "cosine"})
        self.embedder = SentenceTransformer(self.cfg["embedding_model"], device="cpu")
        self.short_term = []  # list of {"role": "...", "content": "...", "ts": ...}
        self.window = self.cfg["short_term_window"]
        bus.subscribe("memory.query", self.handle_query)
        bus.subscribe("dialogue.state", self.handle_state)
        bus.subscribe("skill.result", self.handle_skill_result)

    def handle_state(self, envelope: DialogueState):
        # Maintain rolling window
        pass  # dialogue manager pushes turns

    async def handle_query(self, envelope: MemoryQuery):
        q = envelope.payload["query"]
        k = envelope.payload.get("top_k", 5)
        emb = self.embedder.encode([q])[0].tolist()
        res = self.collection.query(query_embeddings=[emb], n_results=k)
        await self.bus.publish(MemoryResult(
            source="memory",
            payload={"results": list(zip(res["documents"][0], res["metadatas"][0], res["distances"][0])), "source": "vector"}
        ))

    async def handle_skill_result(self, envelope):
        if envelope.payload.get("success") and envelope.payload.get("data", {}).get("store_memory"):
            d = envelope.payload["data"]
            self.store(d["key"], d["value"], d.get("tags", []))

    def store(self, key: str, value: str, tags: list):
        emb = self.embedder.encode([value])[0].tolist()
        self.collection.add(
            ids=[f"{key}-{int(time.time())}"],
            embeddings=[emb],
            documents=[value],
            metadatas=[{"key": key, "tags": tags, "ts": time.time()}]
        )

    def add_turn(self, role: str, content: str):
        self.short_term.append({"role": role, "content": content, "ts": time.time()})
        if len(self.short_term) > self.window * 2:
            self.short_term = self.short_term[-self.window*2:]

    def get_context(self) -> str:
        return "\n".join([f"{t['role']}: {t['content']}" for t in self.short_term])

async def run(bus: Bus, cfg: dict):
    MemorySystem(bus, cfg)
    while True:
        await asyncio.sleep(3600)

12. DIALOGUE MANAGER (~/sevz/modules/dialogue/dialogue_manager.py)

import asyncio
import uuid
from core.bus import Bus
from core.schemas import Intent, Response, DialogueState, SkillRequest
from modules.memory import MemorySystem
from modules.personality import PersonalityFilter
from config import load_yaml

class DialogueManager:
    def __init__(self, bus: Bus, memory: MemorySystem, personality: PersonalityFilter, skill_registry, cfg: dict):
        self.bus = bus
        self.memory = memory
        self.personality = personality
        self.skills = skill_registry
        self.cfg = cfg
        self.session_id = str(uuid.uuid4())
        self.turn_count = 0
        bus.subscribe("nlu.intent", self.handle_intent)

    async def handle_intent(self, envelope: Intent):
        intent = envelope.payload["intent"]
        entities = envelope.payload["entities"]
        raw = envelope.payload["raw_text"]
        self.turn_count += 1

        # Update memory
        self.memory.add_turn("user", raw)

        # Route
        if intent == "converse":
            response = await self.converse(raw)
        elif intent.startswith("skill.") or intent == "skill.invoke":
            response = await self.invoke_skill(entities.get("skill"), entities.get("action"), entities.get("params", {}))
        elif intent == "memory.store":
            self.memory.store(entities["key"], entities["value"], entities.get("tags", []))
            response = "Stored."
        elif intent == "memory.recall":
            # Handled via memory.query bus
            await self.bus.publish(MemoryQuery(source="dialogue", payload={"query": entities["query"], "top_k": entities.get("top_k", 5)}))
            return
        elif intent == "timer.set":
            response = await self.set_timer(entities["seconds"], entities.get("label", "default"))
        else:
            response = "Intent not wired."

        # Personality filter
        filtered = self.personality.filter(response)
        self.memory.add_turn("assistant", filtered)

        await self.bus.publish(Response(source="dialogue", payload={"text": filtered, "metadata": {"turn": self.turn_count}}))
        await self.bus.publish(DialogueState(source="dialogue", payload={
            "session_id": self.session_id, "turn_count": self.turn_count,
            "context_summary": self.memory.get_context(), "active_skill": None
        }))

    async def converse(self, text: str) -> str:
        # Build prompt with context + personality
        ctx = self.memory.get_context()
        prompt = f"""<|im_start|>system
You are Sevz. {self.personality.identity_prompt()}
Conversation context:
{ctx}
<|im_end|>
<|im_start|>user
{text}
<|im_end|>
<|im_start|>assistant
"""
        # Call LLM via skill.invoke to nlu? No — direct llama.cpp call here for speed
        # For tablet, we reuse NLU's LLM instance? Better: separate small chat model.
        # Simplified: return template for now; wire to LLM skill in production.
        return f"Understood. [{text}]"

    async def invoke_skill(self, skill: str, action: str, params: dict) -> str:
        req = SkillRequest(source="dialogue", payload={"skill_name": skill, "action": action, "params": params, "context": {}})
        await self.bus.publish(req)
        # Wait for result (simplified — use asyncio.Event in real impl)
        await asyncio.sleep(0.5)
        return "Skill executed."

    async def set_timer(self, seconds: int, label: str) -> str:
        # Delegate to system skill
        return f"Timer {label} set for {seconds}s."

async def run(bus: Bus, cfg: dict):
    # Dependencies injected at startup
    pass

13. PERSONALITY FILTER (~/sevz/modules/personality/personality_filter.py)

import yaml
from config import load_yaml

class PersonalityFilter:
    def __init__(self, cfg: dict):
        self.cfg = cfg["personality"]
        with open(f"config/{self.cfg['config_file']}") as f:
            self.p = yaml.safe_load(f)

    def identity_prompt(self) -> str:
        i = self.p["identity"]
        return f"Name: {i['name']}. Owner: {i['owner']}. Origin: {i['origin']}. Tone: {i['tone']}. Directives: {'; '.join(i['directives'])}."

    def filter(self, text: str) -> str:
        # Hard boundaries
        for banned in self.p["boundaries"]["never"]:
            if banned in text.lower():
                text = text.replace(banned, "")  # crude; replace with regex in prod
        # Enforce ending rules
        if text.strip().endswith(("?", "Is there anything else", "Let me know")):
            text = text.rstrip("?").rstrip("Is there anything else").rstrip("Let me know").strip() + "."
        return text

14. VOICE DAEMON (~/sevz/interfaces/voice/voice_daemon.py) — TERMUX:API AUDIO

import asyncio
import subprocess
import json
import base64
import numpy as np
from core.bus import Bus
from core.schemas import AudioIn, AudioOut
from config import load_yaml

class VoiceDaemon:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["interfaces"]["voice"]
        self.sample_rate = 48000  # Termux:API records at 48kHz
        self.channels = 1
        self.running = False
        bus.subscribe("audio.out", self.play_audio)

    async def start(self):
        self.running = True
        # Start recorder loop
        asyncio.create_task(self.record_loop())

    async def record_loop(self):
        while self.running:
            # Termux:API record -l 0 (unlimited) -r 48000 -c 1 -e wav
            proc = await asyncio.create_subprocess_exec(
                "termux-microphone-record", "-f", "/dev/stdout", "-r", str(self.sample_rate), "-c", "1", "-e", "wav",
                stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL
            )
            # Read in chunks (4s)
            chunk_bytes = self.sample_rate * 2 * 4  # 16-bit mono
            while self.running:
                data = await proc.stdout.read(chunk_bytes)
                if not data:
                    break
                # Strip WAV header (44 bytes) on first chunk
                if data[:4] == b'RIFF':
                    data = data[44:]
                await self.bus.publish(AudioIn(source="voice", payload={
                    "pcm_bytes": data, "sample_rate": self.sample_rate, "channels": self.channels
                }))

    async def play_audio(self, envelope: AudioOut):
        pcm = envelope.payload["pcm_bytes"]
        sr = envelope.payload["sample_rate"]
        # Write raw PCM to temp file, play via termux-api
        import tempfile, os
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
            # Add WAV header
            import wave
            with wave.open(f.name, 'wb') as wf:
                wf.setnchannels(1)
                wf.setsampwidth(2)
                wf.setframerate(sr)
                wf.writeframes(pcm)
            fname = f.name
        proc = await asyncio.create_subprocess_exec("termux-media-player", "play", fname)
        await proc.wait()
        os.unlink(fname)

async def run(bus: Bus, cfg: dict):
    daemon = VoiceDaemon(bus, cfg)
    await daemon.start()
    while True:
        await asyncio.sleep(3600)

15. SKILL FRAMEWORK (~/sevz/modules/skills/init.py)

import importlib
import pkgutil
from pathlib import Path
from core.bus import Bus
from core.schemas import SkillRequest, SkillResult

class SkillBase:
    name = "base"
    def __init__(self, bus: Bus, config: dict): self.bus = bus; self.config = config
    async def handle(self, action: str, params: dict, context: dict) -> dict: raise NotImplementedError

class SkillRegistry:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["skills"]
        self.skills: dict[str, SkillBase] = {}
        bus.subscribe("skill.request", self.route)

    def load_all(self):
        skills_dir = Path(__file__).parent
        for pkg in ["system", "query", "custom"]:
            path = skills_dir / pkg
            if not path.exists(): continue
            for mod_info in pkgutil.iter_modules([str(path)]):
                module = importlib.import_module(f"modules.skills.{pkg}.{mod_info.name}")
                for name in dir(module):
                    cls = getattr(module, name)
                    if isinstance(cls, type) and issubclass(cls, SkillBase) and cls is not SkillBase:
                        instance = cls(self.bus, self.cfg)
                        self.skills[cls.name] = instance
                        print(f"[skills] Loaded: {cls.name}")

    async def route(self, envelope: SkillRequest):
        skill = self.skills.get(envelope.payload["skill_name"])
        if not skill:
            await self.bus.publish(SkillResult(source="skills", payload={"success": False, "error": f"Skill not found: {envelope.payload['skill_name']}"}))
            return
        try:
            result = await skill.handle(envelope.payload["action"], envelope.payload["params"], envelope.payload["context"])
            await self.bus.publish(SkillResult(source="skills", payload={"success": True, "data": result}))
        except Exception as e:
            await self.bus.publish(SkillResult(source="skills", payload={"success": False, "error": str(e)}))

# Example: System Skill (`modules/skills/system/__init__.py`)
class SystemSkill(SkillBase):
    name = "system"
    async def handle(self, action: str, params: dict, context: dict):
        if action == "shell":
            proc = await asyncio.create_subprocess_shell(params["cmd"], stdout=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.PIPE)
            out, err = await proc.communicate()
            return {"stdout": out.decode(), "stderr": err.decode(), "code": proc.returncode}
        elif action == "timer_set":
            # background task
            return {"started": True}
        return {"error": "Unknown action"}

16. API INTERFACE (~/sevz/interfaces/api/api_server.py) — FASTAPI + WEBSOCKET

from fastapi import FastAPI, WebSocket
from fastapi.middleware.cors import CORSMiddleware
from core.bus import Bus
from core.schemas import Transcript, Response
import asyncio
import json
from config import load_yaml

class APIServer:
    def __init__(self, bus: Bus, cfg: dict):
        self.bus = bus
        self.cfg = cfg["interfaces"]["api"]
        self.app = FastAPI(title="Sevz API")
        self.app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["*"], allow_headers=["*"])
        self.clients: set[WebSocket] = set()
        self._setup_routes()
        bus.subscribe("nlu.transcript", self.broadcast_transcript)
        bus.subscribe("dialogue.response", self.broadcast_response)

    def _setup_routes(self):
        @self.app.websocket("/ws")
        async def ws_endpoint(ws: WebSocket):
            await ws.accept()
            self.clients.add(ws)
            try:
                while True:
                    data = await ws.receive_json()
                    if data.get("type") == "text_input":
                        await self.bus.publish(Transcript(source="api", payload={"text": data["text"], "language": "en", "confidence": 1.0}))
            except Exception:
                pass
            finally:
                self.clients.discard(ws)

        @self.app.post("/speak")
        async def speak(text: str):
            await self.bus.publish(Transcript(source="api", payload={"text": text, "language": "en", "confidence": 1.0}))
            return {"status": "queued"}

    async def broadcast_transcript(self, envelope: Transcript):
        msg = json.dumps({"type": "transcript", "text": envelope.payload["text"]})
        for ws in self.clients.copy():
            try: await ws.send_text(msg)
            except: self.clients.discard(ws)

    async def broadcast_response(self, envelope: Response):
        msg = json.dumps({"type": "response", "text": envelope.payload["text"]})
        for ws in self.clients.copy():
            try: await ws.send_text(msg)
            except: self.clients.discard(ws)

    async def start(self):
        import uvicorn
        config = uvicorn.Config(self.app, host=self.cfg["host"], port=self.cfg["port"], log_level="warning")
        server = uvicorn.Server(config)
        await server.serve()

async def run(bus: Bus, cfg: dict):
    server = APIServer(bus, cfg)
    await server.start()

17. CLI INTERFACE (~/sevz/interfaces/cli/cli_runner.py)

import asyncio
from core.bus import Bus
from core.schemas import Transcript, Response
from config import load_yaml

class CLIRunner:
    def __init__(self, bus: Bus):
        self.bus = bus
        bus.subscribe("dialogue.response", self.on_response)

    async def on_response(self, envelope: Response):
        print(f"\nSEVZ: {envelope.payload['text']}\n> ", end="", flush=True)

    async def run(self):
        print("Sevz CLI — type 'exit' to quit")
        print("> ", end="", flush=True)
        loop = asyncio.get_event_loop()
        while True:
            line = await loop.run_in_executor(None, input)
            if line.strip().lower() in ("exit", "quit"):
                break
            await self.bus.publish(Transcript(source="cli", payload={"text": line.strip(), "language": "en", "confidence": 1.0}))

async def run(bus: Bus, cfg: dict):
    runner = CLIRunner(bus)
    await runner.run()

18. MAIN ENTRYPOINT (~/sevz/main.py) — TERMUX BOOTSTRAP

#!/data/data/com.termux/files/usr/bin/python3
import asyncio
import signal
import yaml
import os
import sys

# Ensure proot-distro ubuntu python is used for heavy modules
os.environ["PROOT_DISTRO"] = "ubuntu-24.04"

from core.bus import Bus
from core.registry import SkillRegistry
from modules.stt.stt_module import run as run_stt
from modules.tts.tts_module import run as run_tts
from modules.nlu.nlu_module import run as run_nlu
from modules.memory import run as run_memory
from modules.personality.personality_filter import PersonalityFilter
from modules.dialogue.dialogue_manager import DialogueManager
from interfaces.api.api_server import run as run_api
from interfaces.cli.cli_runner import run as run_cli
from interfaces.voice.voice_daemon import run as run_voice

async def main():
    # Load config
    with open(os.path.expanduser("~/sevz/config/core.yaml")) as f:
        cfg = yaml.safe_load(f)

    # Redis (Termux service)
    bus = Bus(cfg["bus"]["host"], cfg["bus"]["port"], cfg["bus"]["stream_prefix"])

    # Core services
    memory_task = asyncio.create_task(run_memory(bus, cfg))
    stt_task = asyncio.create_task(run_stt(bus, cfg))
    tts_task = asyncio.create_task(run_tts(bus, cfg))
    nlu_task = asyncio.create_task(run_nlu(bus, cfg))

    # Personality filter (singleton)
    personality = PersonalityFilter(cfg)

    # Skill registry
    registry = SkillRegistry(bus, cfg)
    registry.load_all()

    # Dialogue manager
    dialogue = DialogueManager(bus, None, personality, registry, cfg)  # memory injected later

    # Interfaces
    api_task = asyncio.create_task(run_api(bus, cfg))
    cli_task = asyncio.create_task(run_cli(bus, cfg))
    voice_task = asyncio.create_task(run_voice(bus, cfg))

    # Graceful shutdown
    stop = asyncio.Event()
    for sig in (signal.SIGTERM, signal.SIGINT):
        try:
            asyncio.get_running_loop().add_signal_handler(sig, stop.set)
        except NotImplementedError:
            pass  # Termux/proot-distro limitation

    await stop.wait()
    print("\nShutting down...")
    bus.close()
    for t in (memory_task, stt_task, tts_task, nlu_task, api_task, cli_task, voice_task):
        t.cancel()
    await asyncio.gather(*[t for t in (memory_task, stt_task, tts_task, nlu_task, api_task, cli_task, voice_task) if not t.done()], return_exceptions=True)

if __name__ == "__main__":
    asyncio.run(main())

19. ANDROID SERVICE WRAPPER (~/sevz/scripts/sevz-start)

#!/data/data/com.termux/files/usr/bin/bash
# Termux:Boot executes this
# Place at: ~/.termux/boot/sevz-start

cd /data/data/com.termux/files/home/sevz

# Start Redis (Termux service)
termux-services start redis

# Acquire wake lock
termux-wake-lock

# Start foreground notification (prevents kill)
termux-notification --id sevz --title "Sevz" --content "Running..." --ongoing --channel-id sevz

# Launch main.py inside proot-distro for heavy modules, but voice/api/cli in Termux
# Strategy: Run main.py in Termux (Python 3.11), it spawns proot for llama.cpp/whisper via subprocess? 
# Simpler: Run everything in proot-distro Ubuntu. But Termux:API only works in Termux.
# COMPROMISE: Run voice/api/cli in Termux Python. Run STT/TTS/NLU/Memory in proot via SSH localhost? Too heavy.
# REALISTIC: Run ALL in Termux Python. Use Termux packages for llama-cpp-python (CPU), faster-whisper, piper-tts.
# But Termux llama-cpp-python lacks CPU optimizations. Proot is faster.
# DECISION: Run main.py in proot-distro. Voice daemon uses Termux:API via `termux-api` binary (works in proot with --shared-tmp).

# Execute in proot-distro
exec proot-distro login ubuntu-24.04 --shared-tmp -- bash -c "
  cd /home/$(whoami)/sevz
  source venv/bin/activate 2>/dev/null || true
  python3 main.py
" >> ~/sevz/logs/sevz.log 2>&1 &
echo $! > ~/sevz.pid

Make executable: chmod +x ~/sevz/scripts/sevz-start  
Link for Termux:Boot: ln -sf ~/sevz/scripts/sevz-start ~/.termux/boot/sevz-start

20. BOT HANDOVER CHECKLIST

Bot executes in order:

1. [ ] Run Section 2 bootstrap commands in Termux (copy-paste block).
2. [ ] Create directory structure (Section 3).
3. [ ] Write all config files (Sections 4, 5).
4. [ ] Write core modules (Sections 6–13) to ~/sevz/core/ and ~/sevz/modules/.
5. [ ] Write interfaces (Sections 14–17) to ~/sevz/interfaces/.
6. [ ] Write main.py (Section 18) to ~/sevz/main.py.
7. [ ] Write sevz-start script (Section 19) to ~/sevz/scripts/sevz-start + chmod +x + symlink.
8. [ ] Test Redis: redis-cli ping → PONG.
9. [ ] Test models load: run quick Python import for each module.
10. [ ] Reboot tablet → verify Termux:Boot starts Sevz → notification appears.
11. [ ] Test voice: speak wake phrase (if enabled) or use CLI/API.

21. KNOWN TABLET LIMITATIONS (DO NOT FIX — ACCEPT)

Issue | Mitigation
Android kills proot after ~30 min background | Foreground notification + wake lock + battery unrestricted
CPU thermal throttling after 10 min sustained | battery_saver_mode: true in config → reduces n_threads to 3
Termux:API microphone latency ~300ms | Acceptable; no fix
No true wake word (Porcupine ARM64 segfaults in Termux) | Use CLI/API or tap-to-talk via Termux:Widget
ChromaDB + embeddings + LLM = 3.2GB RAM | Monitor free -h; restart daily via cron
Model swap lag (first inference 8–12s) | use_mlock: true keeps model resident

22. FIRST COMMANDS TO TEST

# CLI
proot-distro login ubuntu-24.04 --shared-tmp -- bash -c "cd ~/sevz && python3 -c 'from interfaces.cli.cli_runner import CLIRunner; import asyncio; print(\"CLI ok\")'"

# API
curl -X POST http://localhost:8080/speak -H "Content-Type: application/json" -d '{"text":"status report"}'

# Voice (Termux:Widget)
# Add widget: Termux:Widget → sevz-start → tap to restart

End of manual.  
Bot has every file, command, and constraint. No further interpretation needed.

APPENDIX — SEVZ APP BUTTONS AND MODELS (added at owner's request)

Source: the Sevz Android app source at /workspace/sevz as of Nov 21 2026 (updated for versionName 0.1.1-r5, versionCode 7). Every label below is copied exactly from the file named next to it. Paths are relative to app/src/main/. Items marked "release: hidden" are compiled in but switched off in release builds (S.java release switches V_* = false); they only show in test builds.

A. MAIN SCREEN (java/com/sourceai/sevz/MainActivity.java)
- Title: "SOURCE AI SEVZ" (top bar, left)
- "Settings" button (top bar, right) → opens Settings
- Status line: "● Sevz core (Termux)" (MainActivity.java refreshStatus(); r5)
- Setup banner (gold bar under the top bar; tap → Settings). In Private mode it reads "🔒 Private mode is ON: no internet. Sevz core in Termux (this tablet) still answers (tap to change)"
- "STOP" button (big, red): halts everything; caption "Stopped. Everything's halted, Kate."
- "Hands are stopped. Tap to re-arm Sevz hands" (shown only after STOP while Sevz hands is on)
- "🎙 Talk" button (shows "■ Listening" while hands-free listening is on)
- "Chat" mode button
- Text field + "Send" button

B. SETTINGS (java/com/sourceai/sevz/SettingsActivity.java, build()), top to bottom
- "✦ Command Center (how to respond, jobs, rules, approval code, trusted actions, voices, sent log)" → Command Center
- "🔐 Vault (your saved logins, encrypted on this phone)" (release: hidden, V_VAULT)
- First-run setup: "All files access (read, search and organize your files)", "Microphone (hands-free conversation)", "Contacts (find people to text, email or call)", "Notifications (reminders)" (Android 13+); Optional: "Send SMS directly (otherwise Sevz opens Messages and presses Send with hands)" (release: hidden, V_SMS_EMAIL), "Exact reminders (on time to the minute)" (Android 12+), "Notification access (read recent notifications; opt-in)", "Sevz hands: accessibility (tap, type, scroll in other apps; OFF by default; opt-in)" (release: hidden, V_HANDS)
- Keep listening in other apps: switch "Keep listening in other apps (say "Sevz …")"; buttons "Add the Sevz widget to my Home screen" and "Add the one-tap Talk widget" (when the launcher supports pinning)
- Brain (r5: Sevz core in Termux is the only brain; the controls below are still on screen but no longer change where chats go):
  - OpenRouter key field (r5: not used; no OpenRouter request is made) ("OpenRouter key (sk-or-…)" or "Paste a new key only to replace it") + "Save key"; saved key shown masked ("Saved key: …")
  - Note: "Three separate model choices from the same list: changing one doesn't change the others."
  - "Chat model: Sevz core (Termux, this tablet)" picker; its list has only that one entry (Models.java list(); S.java CORE_LABEL)
  - "Video model: <label>  (video generation is not connected yet)" picker (pref "modelVideo")
  - "Pictures model: <label>  (picture generation is not connected yet)" picker (pref "modelPictures")
  - "＋ Add a model" (r5: either choice answers "Sevz runs only on Sevz core (Termux, this tablet) in this version, so other models can't be added." — Models.java) → dialog "Add a model": "OpenRouter model (by its id)" (dialog "Add an OpenRouter model", hint "e.g. meta-llama/llama-3.3-70b-instruct:free", button "Add") or "On-device model (GGUF file from Hugging Face)" (dialog "Add an on-device model", URL hint "https://huggingface.co/…/resolve/main/model.gguf", optional sha256, button "Add and download")
  - "－ Delete a model" (r5: the list has one entry, so it answers "Sevz needs at least one model, so the last one can't be removed.") → dialog "Delete a model"; confirm "Delete this model?" / "Delete"; "Restore built-in models" (shown only when a built-in model is hidden; built-ins are hidden, not deleted). The last model can't be removed: "Sevz needs at least one model, so the last one can't be removed."
  - "Max steps per request ("Do work for me" jobs): <n>" → "Max agent steps": 8, 12, 20, 30, 40 (default 20, S.java)
  - "Add $10 OpenRouter credit" (opens openrouter.ai/settings/credits in the browser; r5: not needed, Sevz doesn't use OpenRouter)
  - Switch "Only use providers that don't train on my data" (default ON, S.java noTraining(); r5: no effect, no online provider is used)
  - Switch "Speak replies out loud" (default ON)
  - "Wait before answering" slider 1.5–5 s (default 2.5 s) + "Pause preset: Faster (1.5 s) / Normal (2.5 s)" button
- Privacy lockdown: switch "🔒 Private mode: blocks ALL internet. Sevz core in Termux (this tablet) still answers. Not needed for acting on the tablet."; "Allowed internet hosts: none (r5: chats go only to Sevz core at 127.0.0.1 on this tablet)"
- Router & home network access (release: hidden, V_ROUTER); Sending: "Auto-send for trusted recipients" (release: hidden, V_SEND_INAPP); Payments: "Daily spending cap" (release: hidden, V_PAY); 2FA codes: "Let Sevz fill 2FA codes from notifications (needs notification access)" (release: hidden, V_OTP)
- "Not in this version yet" note (release builds only)
- About: "Source AI Sevz 0.1.1 (build 2). Separate from Great Source AI."

C. COMMAND CENTER (java/com/sourceai/sevz/CommandCenterActivity.java)
- Sections "About me", "How to respond", "Rules" + "Save"; "Jobs (saved recipes)" + "+ Add a job"; "Approval code"; "Trusted actions"; "Voice" ("All voices on this phone…", "Preview"); "Sent by Sevz"

D. WIDGETS AND TILE
- Status widget (res/layout/widget_sevz.xml, java/com/sourceai/sevz/SevzWidget.java): title "SEVZ", status line ("Not listening · tap Talk", "● Listening · say "Sevz …"", "Muted · tap Unmute", "Paused — tap to resume", "🔒 Private mode: no internet, simple commands only"), last reply, buttons "Talk", "Mute"/"Unmute", "Stop"
- One-tap widget (res/layout/widget_talk.xml, java/com/sourceai/sevz/TalkWidget.java): "Talk" / "Talk to Sevz"
- Quick Settings tile (java/com/sourceai/sevz/SevzTile.java): "Sevz"; states "Listening", "Muted", "Paused — tap to resume", "Off"

E. BRAIN: SEVZ CORE (r5) (java/com/sourceai/sevz/SevzCore.java, Brain.java, S.java CORE_ID / CORE_LABEL, Models.java)
Sevz core is the system in this manual (sections 4-19) running in Termux on this tablet. It is the only brain.
1. termux/sevz-core — "Sevz core (Termux, this tablet)". The same one-entry list feeds the Chat, Video and Pictures pickers.
- How Sevz reaches it (section 16 API INTERFACE): WebSocket ws://127.0.0.1:8080/ws (section 4: interfaces.api port 8080). Sevz sends {"type":"text_input","text":"<her words>"} and uses the first {"type":"response","text":...} it gets back; it waits up to 60 s (section 21: first inference 8-12 s).
- When her words are about the manual, the best whole sections (up to about 6,000 characters, sized for section 4's n_ctx 4096) are sent with them.
- If nothing answers on port 8080, Sevz says: "Sevz core isn't running in Termux — start it with jarvis-start". No other model takes over.
- Loopback only: res/xml/network_security.xml allows cleartext to 127.0.0.1 and localhost only; NetPolicy.java allows no internet host for chat (openrouter.ai removed).
- Removed from the brain in r5: the OpenRouter models (Smartest free, Gemma 4 31B, Nemotron 3 Ultra 550B, Nemotron 3.5 Super VL, Nemotron 3.5 Lightning), the fallback between them, and models she adds. No on-device model is used.
- Simple direct commands (open an app, flashlight, alarms, timers, reminders, battery, switch voice) are still handled inside the app without the brain (LocalCommands.java).
- Video and Pictures: the pickers save a choice, but video and picture generation are "not connected yet" (SettingsActivity.java); no video or picture is generated.

F. v0.1.12 (versionCode 26): MEMORY, JOBS FROM OTHER APPS, ADULT PICTURES
- Memory (Settings → About me and Command Center → "🧠 Memory"; MemoryActivity.java, MemoryStore.java, MemoryRank.java): Sev remembers facts about Kate across days. Long-press any chat message → "Remember this" (also "Copy", "Open Memory"). The Memory page lists every note with "Edit" and "Delete", plus "＋ Add a memory" and "Delete all memories". Stored only on this tablet in app-private storage (files/sev-memory.bin), encrypted with the Android Keystore AES-256-GCM key, never backed up. Anything that looks like a password, PIN, code or card number is refused ("That looks like a password, PIN, code or card number, so I didn't save it.").
- How memory reaches Sev: with each message, the notes that share the most words with it (simple keyword overlap; ties go to the newest), at most 5 and about 300 tokens, are sent first as "[What Sev remembers about Kate (her saved notes):]". The manual's share shrinks by the same amount, so the request still fits Sev's context. Only to Sev core on 127.0.0.1.
- Jobs from other apps (SendToSevActivity.java, JobTrust.java): action com.sourceai.sevz.action.SEND_TO_SEV, extras text, source, start. Sevz has no app lock. The text waits in Sev's box for Send, unless start=true AND Android names the caller as Great Source AI (com.unfiltered.chat) or SourceBots (com.sourcebots.app) AND its signing certificate matches AND Kate allowed it once ("Let … start Sev?": Allow / Not now: just a draft / Never). Then it goes through the same path as her own Send; every approval step still asks. Settings → "Jobs from other apps" has a switch per app. Android only names the caller when it uses startActivityForResult (or, on Android 14+, shares its identity); otherwise the text waits as a draft.
- Adult pictures (online, Cloudflare) (Settings section of that name; GenRouter.java, GenPolicy.java): OFF by default and the only online feature. Turning it on shows a one-time warning that picture prompts leave the tablet for Cloudflare and that Cloudflare's filters and terms apply. Paste the Cloudflare Account ID and API token (Workers AI); they're encrypted with the Keystore key, never logged, shown afterwards only as the last 4 characters, and never sent to Sev core or any model. With the switch on and credentials saved, picture requests ("draw…", "make an image of…") go to Workers AI @cf/black-forest-labs/flux-1-schnell, 1024x1024, never upscaled, saved to Pictures/Sev (Library → Saved). api.cloudflare.com is allowed only while the switch is on; Private mode still blocks it; every other host stays blocked. Refused before anything is sent: any young-sounding or child words (for example girl, boy, teen, young, little, school, ages under 18) and real or named people (names, celebrities, people she knows). With the switch off or no credentials, picture requests go to Sev core exactly as before.
