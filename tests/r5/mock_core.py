#!/usr/bin/env python3
"""Mock of Kate's Sevz core API (manual section 16, api_server.py): WebSocket /ws on port 8080.
Client sends {"type":"text_input","text":...}; server broadcasts {"type":"transcript","text":...} then {"type":"response","text":...}.
MODE env: normal | slow (response after DELAY s) | silent (transcript only, never a response) | close (closes after transcript)."""
import asyncio, json, os, sys
import websockets
MODE = os.environ.get("MODE", "normal"); DELAY = float(os.environ.get("DELAY", "0.5")); PORT = int(os.environ.get("PORT", "8080"))
async def handler(ws):
    path = getattr(getattr(ws, "request", None), "path", "/ws")
    if path != "/ws":
        await ws.close(1008, "wrong path"); return
    async for raw in ws:
        data = json.loads(raw)
        print("RECV", json.dumps(data)[:300], flush=True)
        if data.get("type") != "text_input": continue
        await ws.send(json.dumps({"type": "transcript", "text": data["text"]}))
        await ws.send("not json, must be ignored")
        if MODE == "close": await ws.close(); return
        if MODE == "silent": continue
        await asyncio.sleep(DELAY)
        t = data["text"]
        await ws.send(json.dumps({"type": "response", "text": "MOCK CORE: got " + str(len(t)) + " chars: " + t[-80:] + (" " + "x" * 70000 if "BIG" in t else "")}))
async def main():
    async with websockets.serve(handler, "127.0.0.1", PORT):
        print("mock core on ws://127.0.0.1:%d/ws mode=%s" % (PORT, MODE), flush=True)
        await asyncio.Future()
asyncio.run(main())
