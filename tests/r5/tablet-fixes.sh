cd ~/jarvis
cp -n core/bus.py core/bus.py.orig; cp -n main.py main.py.orig
echo "from modules.skills.init import SkillRegistry, SkillBase" > core/registry.py
printf 'import yaml, os\ndef load_yaml(name):\n    p = name if os.path.isabs(name) else os.path.join(os.path.dirname(__file__), name)\n    with open(p) as f:\n        return yaml.safe_load(f)\n' > config/__init__.py
echo "from modules.personality.personality_filter import PersonalityFilter" > modules/personality/__init__.py
python3 -c "
p='core/bus.py'; s=open(p).read()
s=s.replace('    async def subscribe(self, topic: str, handler: callable):\n','    def subscribe(self, topic: str, handler: callable):\n        asyncio.ensure_future(self._subscribe(topic, handler))\n\n    async def _subscribe(self, topic: str, handler: callable):\n',1); open(p,'w').write(s)
p='main.py'; s=open(p).read()
s=s.replace('dialogue = DialogueManager(bus, None,','from modules.memory import MemorySystem\n    dialogue = DialogueManager(bus, MemorySystem(bus, cfg),',1); open(p,'w').write(s)
"
