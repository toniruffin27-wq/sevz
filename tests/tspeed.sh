# usage: tspeed.sh LABEL   (measures end-of-speech -> first text / first speak request, 2 brain trials + 2 local trials)
. ./lib.sh
L=$1
$A logcat -c
hook; sleep 6; setup "svcstop@@pref:speakReplies=true@@pref:releaseFlags=true@@voice"; sleep 3
$A push speedmock.json /sdcard/Download/sevz-test/speedmock.json >/dev/null
for i in 1 2; do
  hook --es scriptFile /sdcard/Download/sevz-test/speedmock.json; sleep 3
  setup "speechsim:0:ready;;200:begin;;400:partial:what is a good name;;900:end;;1000:result:what is a good name for a cat;0.9;;1400:ready"; sleep 16
  setup "speechsim:0:ready;;200:begin;;400:partial:open the clock;;900:end;;1000:result:open the clock;0.9;;1400:ready"; sleep 12
  $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 4
done
shot speed-$L
setup "pref:releaseFlags=false"; sleep 2
$A logcat -d -s SEVZ-TEST:I | grep -E "speechsim \+[0-9]+ms end|utterance final|timing:|reply:|first sentence released|warm" > /workspace/sevz/test-shots/speed-$L-log.txt
python3 - "$L" <<'PY'
import re,sys,datetime
L=sys.argv[1]; lines=open(f'/workspace/sevz/test-shots/speed-{L}-log.txt').read().splitlines()
def t(l): return datetime.datetime.strptime(l[:18],'%m-%d %H:%M:%S.%f')
res=[];cur=None
for l in lines:
    if 'ms end' in l: cur={'end':t(l)}; res.append(cur)
    elif cur is not None:
        if 'utterance final' in l and 'final' not in cur: cur['final']=t(l); cur['what']=l.split("final: ")[1][:40]
        if 'first text piece' in l and 'text' not in cur: cur['text']=t(l)
        if 'first sentence released' in l and 'early' not in cur: cur['early']=t(l)
        if 'reply:' in l and 'reply' not in cur: cur['reply']=t(l)
        if 'tts speak requested' in l and 'speak' not in cur: cur['speak']=t(l)
out=[]
for r in res:
    f=lambda k: ('%.2f s'%((r[k]-r['end']).total_seconds())) if k in r else '-'
    out.append(f"{r.get('what','?'):42s} end->final {f('final')}  end->first text {f('text')}  end->first sentence released {f('early')}  end->reply {f('reply')}  end->first speak {f('speak')}")
open(f'/workspace/sevz/test-shots/speed-{L}-summary.txt','w').write('\n'.join(out)+'\n'); print('\n'.join(out))
PY
echo SPEEDDONE
