import os
import shutil
import sys

home = os.environ.get("HOME", "")
cands = [os.path.join(home, "jarvis"), os.path.join(home, "sevz"), "/data/data/com.termux/files/home/jarvis", "/data/data/com.termux/files/home/sevz"]
root = next((c for c in cands if os.path.isdir(c)), None)
if root is None:
    print("No jarvis or sevz folder found")
    sys.exit(1)
os.chdir(root)
print("Folder:", root)

for f in ["core/bus.py", "main.py", "modules/nlu/nlu_module.py", "modules/dialogue/dialogue_manager.py"]:
    if os.path.exists(f) and not os.path.exists(f + ".orig"):
        shutil.copy2(f, f + ".orig")
        print("backup:", f + ".orig")

def write(path, text):
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    with open(path, "w") as fh:
        fh.write(text)
    print("wrote:", path)

write("core/registry.py", "from modules.skills.init import SkillRegistry, SkillBase\n")
write("config/__init__.py", "import yaml, os\ndef load_yaml(name):\n    p = name if os.path.isabs(name) else os.path.join(os.path.dirname(__file__), name)\n    with open(p) as f:\n        return yaml.safe_load(f)\n")
write("modules/personality/__init__.py", "from modules.personality.personality_filter import PersonalityFilter\n")
write("modules/dialogue/responder.py", 'import asyncio\nimport threading\n\n_lock = threading.Lock()\n_cache = {}\n_load_error = None\n\nclass _Locked:\n    def __init__(self, llm): self._llm = llm\n    def __call__(self, *a, **k):\n        with _lock: return self._llm(*a, **k)\n    def create_chat_completion(self, *a, **k):\n        with _lock: return self._llm.create_chat_completion(*a, **k)\n\ndef shared_llama(cls, **kw):\n    key = kw.get("model_path")\n    if key not in _cache:\n        _cache[key] = _Locked(cls(**kw))\n    return _cache[key]\n\ndef _get_llm(llm_cfg):\n    global _load_error\n    key = llm_cfg["model_path"]\n    if key in _cache: return _cache[key]\n    if _load_error: raise RuntimeError(_load_error)\n    try:\n        from llama_cpp import Llama\n        return shared_llama(Llama, model_path=key, n_ctx=llm_cfg["n_ctx"], n_threads=llm_cfg["n_threads"],\n                            n_batch=llm_cfg["n_batch"], use_mlock=llm_cfg.get("use_mlock", False), verbose=False)\n    except Exception as e:\n        _load_error = f"{type(e).__name__}: {e}"\n        raise\n\ndef _system_prompt(p):\n    i = p.get("identity", {})\n    lines = [f"You are {i.get(\'name\', \'Sevz\')}, {i.get(\'owner\', \'Kate\')}\'s personal assistant, running locally on her tablet."]\n    if i.get("tone"): lines.append(f"Tone: {i[\'tone\']}.")\n    for d in i.get("directives", []): lines.append(f"- {d}")\n    never = p.get("boundaries", {}).get("never", [])\n    if never: lines.append("Never: " + "; ".join(never) + ".")\n    for r in p.get("response_rules", []): lines.append(f"- {r}")\n    lines.append("Your replies are shown as captions and spoken aloud: plain sentences, short unless she asks for depth.")\n    return "\\n".join(lines)\n\ndef _messages(text, memory, personality, window):\n    msgs = [{"role": "system", "content": _system_prompt(getattr(personality, "p", {}) or {})}]\n    turns = list(getattr(memory, "short_term", []) or [])\n    if turns and turns[-1].get("role") == "user" and turns[-1].get("content") == text:\n        turns = turns[:-1]\n    budget = 6000\n    picked = []\n    for t in reversed(turns[-window * 2:]):\n        c = str(t.get("content", ""))[:800]\n        if budget - len(c) < 0: break\n        budget -= len(c); picked.append({"role": t.get("role", "user"), "content": c})\n    msgs += list(reversed(picked))\n    msgs.append({"role": "user", "content": text[:8000]})\n    return msgs\n\nMAX_TOKENS = 192\n\nasync def reply(text, memory, personality, cfg):\n    llm_cfg = cfg["llm"]\n    window = cfg.get("memory", {}).get("short_term_window", 8)\n    try:\n        llm = _get_llm(llm_cfg)\n    except Exception as e:\n        return f"My language model couldn\'t load ({e}). Check llm.model_path in config/core.yaml and the log."\n    msgs = _messages(text, memory, personality, window)\n    def run():\n        out = llm.create_chat_completion(messages=msgs, max_tokens=MAX_TOKENS,\n                                         temperature=llm_cfg.get("temperature", 0.3), top_p=llm_cfg.get("top_p", 0.9),\n                                         repeat_penalty=llm_cfg.get("repeat_penalty", 1.1))\n        return out["choices"][0]["message"]["content"].strip()\n    try:\n        r = await asyncio.get_running_loop().run_in_executor(None, run)\n        return r or "I have no answer for that."\n    except Exception as e:\n        return f"My language model failed on that one ({type(e).__name__}: {e})."\n')

def patch(path, old, new, done):
    with open(path) as fh:
        s = fh.read()
    if done in s:
        print("already patched:", path)
        return
    if old not in s:
        print("NOT PATCHED, text not found:", path)
        return
    with open(path, "w") as fh:
        fh.write(s.replace(old, new, 1))
    print("patched:", path)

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
      "        from modules.dialogue.responder import reply\n        return await reply(text, self.memory, self.personality, self.cfg)\n",
      "responder import reply")
print("Sevz reply module done")
