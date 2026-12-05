import sys,re
want=sys.argv[1]; xml=sys.argv[2]
for m in re.finditer(r'<node [^>]*>', xml):
    n=m.group(0)
    t=re.search(r' text="([^"]*)"',n).group(1); d=re.search(r'content-desc="([^"]*)"',n).group(1)
    w=want.lower(); t=t.lower(); d=d.lower()
    if t==w or d==w or (w.endswith('*') and (t.startswith(w[:-1]) or d.startswith(w[:-1]))):
        b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
        x1,y1,x2,y2=map(int,b.groups()); print((x1+x2)//2,(y1+y2)//2); break
