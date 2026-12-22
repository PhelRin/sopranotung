#!/usr/bin/env python3
"""putback.py: in every recording, each time the server put the player back: what they had just stood on and for how long,
and whether the same kind of block at that height or lower (or that very block) was fine another time in the same recording"""
import sys, math, glob, os
sys.path.insert(0,'/home/claude/work/rec')
from seg import load, index
for f in sorted(glob.glob('/mnt/user-data/uploads/baritone/recordings/*.zip')):
    n=os.path.basename(f)[:-4]
    try: tr,bl=load(n)
    except Exception as e: print(n,'?',e); continue
    idx=index(bl); prev=None; ground=None; gt=0; fine={}; backs=[]
    seq=[]
    for r in tr:
        x,y,z=float(r['x']),float(r['y']),float(r['z']); t=int(r['tick']); g=r['onGround']=='1'
        if prev:
            d=math.dist((x,z),(prev[0],prev[2])); up=y-prev[1]
            if d>3 or up>2.5: seq.append(('back',t,prev,(x,y,z),ground,gt,t))
        if g:
            c=(math.floor(x),math.floor(y-0.01),math.floor(z)); b=idx.get(c,'-').split('[')[0]
            if ground and ground[0]==c: gt+=1
            else: ground=(c,b,t); gt=1; seq.append(('on',t,c,b))
        prev=(x,y,z)
    on=[s for s in seq if s[0]=='on']
    print('==',n,'ticks',len(tr),'put backs',sum(s[0]=='back' for s in seq))
    for s in seq:
        if s[0]!='back' or not s[4]: continue
        _,t,p,q,gr,k,_=s; c,b,t0=gr
        last_ground_ago=t-t0-k
        after=[o for o in on if o[2]==c and not(o[1]==t0)]
        same=[o for o in on if o[3]==b and o[2][1]<=c[1] and o[2]!=c]
        print('  t%5d stood %s %s for %d ticks, then %d in the air to y %.1f; back to %.0f %.0f %.0f | that block other times: %d | same kind, that low, elsewhere: %d'%(t,b,c,k,last_ground_ago,p[1],*q,len(after),len(same)))
