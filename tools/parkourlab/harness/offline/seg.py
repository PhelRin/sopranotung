#!/usr/bin/env python3
"""seg.py <recording> t0 t1 [every]: the recorded player between two ticks (where, on what, which keys)"""
import zipfile, csv, io, json, math, sys
R='/mnt/user-data/uploads/baritone/recordings/'
def load(n):
    z=zipfile.ZipFile(R+n+'.zip'); names=z.namelist()
    tr=list(csv.DictReader(io.TextIOWrapper(z.open([x for x in names if x.endswith('trace.csv')][0]))))
    bl=json.load(z.open([x for x in names if x.endswith('blocks.json')][0]))
    return tr, bl
def index(bl):
    blocks=bl['blocks'] if isinstance(bl,dict) else bl
    pal=bl.get('palette') if isinstance(bl,dict) else None
    idx={}
    for b in blocks:
        idx[(b[0],b[1],b[2])]=(pal[b[3]] if pal else b[3]).replace('minecraft:','')
    return idx
if __name__=='__main__':
    n,t0,t1=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); ev=int(sys.argv[4]) if len(sys.argv)>4 else 1
    tr,bl=load(n); idx=index(bl); f=lambda r,k: float(r[k])
    prev=None
    for r in tr:
        t=int(r['tick'])
        if t<t0 or t>t1: continue
        x,y,z=f(r,'x'),f(r,'y'),f(r,'z')
        keys=''.join(c if r.get(k)=='1' else '.' for k,c in (('forward','W'),('back','S'),('left','A'),('right','D'),('jump','J'),('shift','s'),('sprintKey','R')))
        g=r['onGround']=='1'
        under=idx.get((math.floor(x),math.floor(y-0.01),math.floor(z)),'-') if g else ''
        inb=idx.get((math.floor(x),math.floor(y),math.floor(z)),'')
        flags=('g' if g else 'a')+(' W' if r.get('inWater')=='1' else '')+(' C' if r.get('climbing')=='1' else '')+(' H' if r.get('hCollision')=='1' else '')
        state=(g,keys,under[:22],inb[:14])
        if (t-t0)%ev==0 or state!=prev:
            print('%5d %9.3f %7.3f %9.3f yaw %6.1f %-5s %s %s %s'%(t,x,y,z,f(r,'yaw'),flags,keys,under[:26],('in '+inb[:20]) if inb else ''))
        prev=state
