import sys,re,collections
# tt.py LOG MARKS-less: splits on "> goto" and sums where the ticks go
f=open(sys.argv[1],errors='replace').read().replace('\r','\n').split('\n')
runs=[];cur=None
for l in f:
    if '> goto' in l and 'CHAT' in l: cur=[];runs.append(cur)
    elif '[time] ' in l and cur is not None:
        t=l.split('[time] ')[1].split(' ',5)
        cur.append((int(t[0]),t[1],int(t[2]),int(t[3]),t[4],t[5]))
    elif 'Section done' in l or 'finish' in l.lower() and 'CHAT' in l and 'done' in l.lower(): cur=None if cur else cur
names=open(sys.argv[2]).read().replace('==','').split() if len(sys.argv)>2 else []
tot=collections.Counter()
for i,r in enumerate(runs):
    c=collections.Counter(); stands=[]; k=0
    # trailing 'no path' at the end is after the finish
    while r and r[-1][5] in('no path',): r.pop()
    n=len(r)
    j=0
    while j<n:
        t,g,v,vy,on,w=r[j]
        still=g=='G' and v<30
        cls=w.split(' ')[0] if w not in('no path','searching') else w
        c[('STILL ' if still else 'go ')+cls]+=1
        if still:
            a=j
            while j+1<n and r[j+1][1]=='G' and r[j+1][2]<30 and r[j+1][5]==w: j+=1; c['STILL '+cls]+=1
            if j-a+1>=15: stands.append((j-a+1,w[:110]))
        j+=1
    s=sum(x for k2,x in c.items() if k2.startswith('STILL'))
    print(names[i] if i<len(names) else i, 'total %.0fs still %.0fs'%(n/20,s/20), ' '.join('%s %.1f'%(a,b/20) for a,b in c.most_common(7)))
    if '-v' in sys.argv:
        for a,b in sorted(stands,reverse=True)[:8]: print('     ',a/20,b)
    tot+=c
print('ALL', ' | '.join('%s %.0f'%(a,b/20) for a,b in tot.most_common(16)))
