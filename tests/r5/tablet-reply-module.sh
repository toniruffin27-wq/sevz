# Sevz core: startup fixes + reply module (model-written replies). Paste into Termux. Safe to run twice.
# Backs up every file it changes once, as <file>.orig. Works on ~/jarvis (or ~/sevz if you renamed it).
D="$HOME/jarvis"; [ -d "$D" ] || D="$HOME/sevz"
cd "$D" || { echo "No ~/jarvis or ~/sevz folder found"; exit 1; }
for f in core/bus.py main.py modules/nlu/nlu_module.py modules/dialogue/dialogue_manager.py; do cp -n "$f" "$f.orig"; done
# --- startup fixes (same as tablet-fixes.sh) ---
echo "from modules.skills.init import SkillRegistry, SkillBase" > core/registry.py
printf 'import yaml, os\ndef load_yaml(name):\n    p = name if os.path.isabs(name) else os.path.join(os.path.dirname(__file__), name)\n    with open(p) as f:\n        return yaml.safe_load(f)\n' > config/__init__.py
echo "from modules.personality.personality_filter import PersonalityFilter" > modules/personality/__init__.py
# --- reply module ---
cat > modules/dialogue/responder.py << 'PYEOF'
"""Sevz core reply module: the local model (core.yaml llm) writes the replies.
One Llama instance is shared with the NLU module (shared_llama), guarded by a lock,
and inference runs in a worker thread so the bus keeps running."""
import asyncio
import threading

_lock = threading.Lock()
_cache = {}
_load_error = None

class _Locked:
    """Wraps a Llama so the NLU and the responder never run it at the same time."""
    def __init__(self, llm): self._llm = llm
    def __call__(self, *a, **k):
        with _lock: return self._llm(*a, **k)
    def create_chat_completion(self, *a, **k):
        with _lock: return self._llm.create_chat_completion(*a, **k)

def shared_llama(cls, **kw):
    """Used by nlu_module.py instead of Llama(...): loads the model file once per path."""
    key = kw.get("model_path")
    if key not in _cache:
        _cache[key] = _Locked(cls(**kw))
    return _cache[key]

def _get_llm(llm_cfg):
    global _load_error
    key = llm_cfg["model_path"]
    if key in _cache: return _cache[key]
    if _load_error: raise RuntimeError(_load_error)
    try:
        from llama_cpp import Llama
        return shared_llama(Llama, model_path=key, n_ctx=llm_cfg["n_ctx"], n_threads=llm_cfg["n_threads"],
                            n_batch=llm_cfg["n_batch"], use_mlock=llm_cfg.get("use_mlock", False), verbose=False)
    except Exception as e:
        _load_error = f"{type(e).__name__}: {e}"
        raise

def _system_prompt(p):
    i = p.get("identity", {})
    lines = [f"You are {i.get('name', 'Sevz')}, {i.get('owner', 'Kate')}'s personal assistant, running locally on her tablet."]
    if i.get("tone"): lines.append(f"Tone: {i['tone']}.")
    for d in i.get("directives", []): lines.append(f"- {d}")
    never = p.get("boundaries", {}).get("never", [])
    if never: lines.append("Never: " + "; ".join(never) + ".")
    for r in p.get("response_rules", []): lines.append(f"- {r}")
    lines.append("Your replies are shown as captions and spoken aloud: plain sentences, short unless she asks for depth.")
    return "\n".join(lines)

def _messages(text, memory, personality, window):
    msgs = [{"role": "system", "content": _system_prompt(getattr(personality, "p", {}) or {})}]
    turns = list(getattr(memory, "short_term", []) or [])
    if turns and turns[-1].get("role") == "user" and turns[-1].get("content") == text:
        turns = turns[:-1]                      # the current message is added below
    budget = 6000                               # chars of history, keeps the prompt inside n_ctx 4096
    picked = []
    for t in reversed(turns[-window * 2:]):
        c = str(t.get("content", ""))[:800]
        if budget - len(c) < 0: break
        budget -= len(c); picked.append({"role": t.get("role", "user"), "content": c})
    msgs += list(reversed(picked))
    msgs.append({"role": "user", "content": text[:8000]})
    return msgs

MAX_TOKENS = 192    # keeps a CPU reply inside Sevz's 60 s wait

async def reply(text, memory, personality, cfg):
    llm_cfg = cfg["llm"]
    window = cfg.get("memory", {}).get("short_term_window", 8)
    try:
        llm = _get_llm(llm_cfg)
    except Exception as e:
        return f"My language model couldn't load ({e}). Check llm.model_path in config/core.yaml and the log."
    msgs = _messages(text, memory, personality, window)
    def run():
        out = llm.create_chat_completion(messages=msgs, max_tokens=MAX_TOKENS,
                                         temperature=llm_cfg.get("temperature", 0.3), top_p=llm_cfg.get("top_p", 0.9),
                                         repeat_penalty=llm_cfg.get("repeat_penalty", 1.1))
        return out["choices"][0]["message"]["content"].strip()
    try:
        r = await asyncio.get_running_loop().run_in_executor(None, run)
        return r or "I have no answer for that."
    except Exception as e:
        return f"My language model failed on that one ({type(e).__name__}: {e})."
PYEOF
# --- patches (each applies only once) ---
python3 - << 'PYEOF'
def patch(path, old, new, done):
    s = open(path).read()
    if done in s: print("already patched:", path); return
    if old not in s: print("NOT PATCHED (text not found):", path); return
    open(path, "w").write(s.replace(old, new, 1)); print("patched:", path)
patch("core/bus.py",
      "    async def subscribe(self, topic: str, handler: callable):\n",
      "    def subscribe(self, topic: str, handler: callable):\n        asyncio.ensure_future(self._subscribe(topic, handler))\n\n    async def _subscribe(self, topic: str, handler: callable):\n",
      "async def _subscribe(")
patch("main.py",
      "dialogue = DialogueManager(bus, None,",
      "from modules.memory import MemorySystem\n    dialogue = DialogueManager(bus, MemorySystem(bus, cfg),",
      "MemorySystem(bus, cfg)")
patch("modules/nlu/nlu_module.py",
      "        self.llm = Llama(\n",
      "        from modules.dialogue.responder import shared_llama\n        self.llm = shared_llama(Llama,\n",
      "shared_llama(Llama,")
patch("modules/dialogue/dialogue_manager.py",
      '        return f"Understood. [{text}]"\n',
      '        from modules.dialogue.responder import reply\n        return await reply(text, self.memory, self.personality, self.cfg)\n',
      "responder import reply")
PYEOF
echo "Sevz core fixes + reply module done in $D"
