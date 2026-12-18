#!/usr/bin/env python3
"""ground.py <recording> dx dz [t0 t1]: each stretch the recorded player stood somewhere, in Lab coordinates, with what the flight before it did"""
import sys, math
sys.path.insert(0,'/home/claude/work/rec')
from seg import load, index
n,dx,dz=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); t0=int(sys.argv[4]) if len(sys.argv)>4 else 0; t1=int(sys.argv[5]) if len(sys.argv)>5 else 10**9
tr,bl=load(n); idx=index(bl)
last=None; air=0; lowest=None; start=None
for r in tr:
    t=int(r['tick'])
    if t<t0 or t>t1: continue
    x,y,z=float(r['x']),float(r['y']),float(r['z']); g=r['onGround']=='1'
    if g:
        cell=(math.floor(x),round(y,2),math.floor(z))
        if cell!=last:
            under=idx.get((math.floor(x),math.floor(y-0.01),math.floor(z)),'-')
            print('%5d  lab %5d %6.2f %5d  on %-24s %s'%(t,cell[0]+dx,y,cell[2]+dz,under[:24],('after %d in the air, lowest %.1f'%(air,lowest)) if air>3 else ''))
            last=cell
        air=0; lowest=None
    else:
        air+=1; lowest=y if lowest is None else min(lowest,y)
