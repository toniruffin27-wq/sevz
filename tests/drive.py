#!/usr/bin/env python3
"""Drives Sevz gate dialogs on emulator-5556 from a plan: [(log_regex, [actions...]), ...]. Actions:
code:XXXX  type into the 'Approval code' field and tap Approve
tap:TEXT   tap a button by text (case-insensitive, '*' suffix = prefix)
shot:NAME  screenshot to test-shots/NAME.png
sleep:N
"""
import subprocess, sys, time, re, json, functools
print=functools.partial(print,flush=True)
ADB=["/workspace/tools/android-sdk/platform-tools/adb","-s","emulator-5556"]
SH="/workspace/sevz/test-shots/"
def adb(*a, out=False):
    r=subprocess.run(ADB+list(a),capture_output=True); return r.stdout if out else None
def log(): return adb("logcat","-d","-s","SEVZ-TEST:I","SEVZ-SAMPLE:I",out=True).decode(errors="ignore")
def dump():
    for _ in range(4):
        adb("shell","uiautomator","dump","/sdcard/ui.xml")
        x=adb("shell","cat","/sdcard/ui.xml",out=True).decode(errors="ignore")
        if "<node" in x: return x
        time.sleep(2)
    return ""
def find(want):
    x=dump(); w=want.lower()
    for m in re.finditer(r'<node [^>]*>',x):
        n=m.group(0)
        t=(re.search(r' text="([^"]*)"',n) or re.search(r'()',n)).group(1).lower()
        d=(re.search(r'content-desc="([^"]*)"',n) or re.search(r'()',n)).group(1).lower()
        if t==w or d==w or (w.endswith('*') and (t.startswith(w[:-1]) or d.startswith(w[:-1]))):
            b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n); x1,y1,x2,y2=map(int,b.groups()); return (x1+x2)//2,(y1+y2)//2
    return None
def tap(want):
    for _ in range(3):
        p=find(want)
        if p: adb("shell","input","tap",str(p[0]),str(p[1])); print("  tapped",want,p); return True
        time.sleep(2)
    print("  NOT FOUND",want); return False
def sfind(want, tries=10):
    for _ in range(tries):
        if find(want): print("  visible",want); return True
        adb("shell","input","swipe","540","1400","540","900","400"); time.sleep(2)
    print("  NOT FOUND",want); return False
def stap(want, tries=10):
    """scroll down until the element is visible, then tap it"""
    for _ in range(tries):
        p=find(want)
        if p: adb("shell","input","tap",str(p[0]),str(p[1])); print("  tapped",want,p); return True
        adb("shell","input","swipe","540","1400","540","900","400"); time.sleep(2)
    print("  NOT FOUND",want); return False
def gate_ui(timeout=40):
    t0=time.time()
    while time.time()-t0<timeout:
        L=log()
        shown=len(re.findall(r"gate shown:",L)); uis=re.findall(r"gate ui:(.*)",L)
        if uis and len(uis)>=shown:
            return {m.group(1).lower():(int(m.group(2)),int(m.group(3))) for m in re.finditer(r"\[([^@\]]+)@(\d+),(\d+)\]",uis[-1])}
        time.sleep(1.5)
    return {}
def gtap(name):
    u=gate_ui(); p=u.get(name.lower())
    if p: adb("shell","input","tap",str(p[0]),str(p[1])); print("  gate-tapped",name,p); return True
    print("  GATE BUTTON NOT FOUND",name,u); return False
def act(a):
    k,_,v=a.partition(":")
    if k=="code":
        gtap("Approval code"); time.sleep(2.5); adb("shell","input","text",v); time.sleep(1.5); adb("shell","input","keyevent","66"); print("  code entered (Done key)")
    elif k=="tap": gtap(v)
    elif k=="uitap": tap(v)
    elif k=="shot": open(SH+v+".png","wb").write(adb("exec-out","screencap","-p",out=True)); print("  shot",v)
    elif k=="sleep": time.sleep(float(v))
if __name__=="__main__":
    plan=json.load(open(sys.argv[1])); timeout=int(sys.argv[2]) if len(sys.argv)>2 else 240
    seen=0
    for pat,actions in plan:
        t0=time.time(); ok=False
        while time.time()-t0<timeout:
            L=log(); hits=[m for m in re.finditer(pat,L)]
            if len(hits)>0:
                # count occurrences: plan entries with the same pattern consume successive hits
                need=sum(1 for p,_ in plan[:plan.index([pat,actions])+1] if p==pat) if False else None
            cnt=len(re.findall(pat,L))
            used=sum(1 for p,_ in plan[:seen] if p==pat)
            if cnt>used: ok=True; break
            time.sleep(0.5)
        print(("OK   " if ok else "TIMEOUT ")+pat)
        if actions and actions[0]=="now": actions=actions[1:]
        else: time.sleep(2.5)
        for a in actions: act(a); time.sleep(1.5)
        seen+=1
