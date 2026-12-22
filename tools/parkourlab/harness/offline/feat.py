"""for every level: what the blocks a recorded player stood on look like, against the ones beside the course that put you back"""
import json,glob,collections,sys,re
import numpy as np
from scipy import ndimage as nd
R=json.load(open('/root/harness/pristine/routes.v23.json'))
trails=[[tuple(t[j:j+3]) for j in range(0,len(t),3)] for i,t in enumerate(R['trails']) if i in set(R['learned'])]
SOFT=re.compile(r'(air|water|lava|_sign|torch|carpet|sapling|grass|fern|flower|button|pressure_plate|vine|rail|_banner|coral(_wall)?_fan|coral$|seagrass|kelp|bubble|string|tripwire|mushroom$|roots|dandelion|poppy|tulip|lever|redstone_wire|fire|petals|light$|bush|lichen|sugar_cane|structure_void|ladder)$')
def solid(k): return not SOFT.search(k) or k in('grass_block',)
S26=np.ones((3,3,3),int); S6=nd.generate_binary_structure(3,1)
def load(f):
    d=json.load(open(f)); E=d['blocks']; P=np.array([e[:3] for e in E]); lo=P.min(0)-2; sh=P.max(0)-lo+4
    names=['air']; ix={'air':0}; G=np.zeros(sh,np.int32)
    for e in E:
        k=e[3].split('[')[0].replace('minecraft:','')
        if k not in ix: ix[k]=len(names); names.append(k)
        G[e[0]-lo[0],e[1]-lo[1],e[2]-lo[2]]=ix[k]
    sol=np.array([i>0 and solid(n) for i,n in enumerate(names)])
    return d,G,lo,names,sol
def comps(G,names,sol):
    same=np.zeros(G.shape,np.int32)
    for i in range(1,len(names)):
        if not sol[i]: continue
        l,n=nd.label(G==i,S26)
        if n: same+=np.append(0,np.bincount(l.ravel())[1:])[l]
    l,n=nd.label(sol[G],S6); whole=np.append(0,np.bincount(l.ravel())[1:])[l]
    return same,whole
def level(f):
    d,G,lo,names,sol=load(f); same,whole=comps(G,names,sol)
    M=sol[G]; top=M.copy(); top[:,:-1]&=~M[:,1:]; top[:,:-2]&=~M[:,2:]
    # the standable area each top belongs to (level or a block up or down)
    al,_=nd.label(top,S26); area=np.append(0,np.bincount(al.ravel())[1:])[al]
    cnt=np.bincount(G.ravel(),minlength=len(names))
    x1,y1,z1=lo+np.array(G.shape)
    course=set()
    for t in trails:
        for x,y,z in t:
            if lo[0]<=x<x1 and lo[1]<=y<y1 and lo[2]<=z<z1:
                for yy in (y,y-1):
                    p=(x-lo[0],yy-lo[1],z-lo[2])
                    if yy>=lo[1] and M[p]: course.add(p); break
    return dict(d=d,G=G,lo=lo,names=names,sol=sol,same=same,whole=whole,top=top,area=area,cnt=cnt,course=course)
if __name__=='__main__':
    for f in sorted(glob.glob('/home/claude/work/gen/levels/*.json')):
        n=f.split('/')[-1][:-5]; L=level(f); fail={k.replace('minecraft:','') for k in L['d']['failBlocks']}
        c=np.array(sorted(L['course']))
        near=np.zeros(L['G'].shape,bool); near[tuple(c.T)]=True; near=nd.binary_dilation(near,iterations=6)
        bad=np.isin(L['G'],[i for i,k in enumerate(L['names']) if k in fail])&L['top']&near
        b=np.argwhere(bad); b=b[b[:,1]+L['lo'][1]+1>L['d']['fallY']]
        q=lambda A,P:[int(v) for v in np.percentile(A[tuple(P.T)],[10,50,90])] if len(P) else '-'
        kc=L['cnt'][L['G']]
        print(f"{n:12s} course {len(c):4d} same {q(L['same'],c)} whole {q(L['whole'],c)} area {q(L['area'],c)} kind {q(kc,c)}\n{'':12s} bad   {len(b):5d} same {q(L['same'],b)} whole {q(L['whole'],b)} area {q(L['area'],b)} kind {q(kc,b)}")
