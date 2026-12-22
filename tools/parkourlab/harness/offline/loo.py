"""leave one level out: the patch size that best tells course from what puts you back on the other levels, tried on that one"""
from surf import *
D={}
for f in sorted(glob.glob('/home/claude/work/gen/levels/*.json')):
    n=f.split('/')[-1][:-5]; L=level(f); s=surf(L); fail={k.replace('minecraft:','') for k in L['d']['failBlocks']}; leaf=lambda p:'leaves' in L['names'][L['G'][p]] or L['names'][L['G'][p]]=='barrier'
    c=[p for p in L['course'] if L['top'][p]]
    near=np.zeros(L['G'].shape,bool)
    for p in L['course']: near[p]=True
    near=nd.binary_dilation(near,iterations=6)
    bad=[tuple(p) for p in np.argwhere(np.isin(L['G'],[i for i,k in enumerate(L['names']) if k in fail])&L['top']&near) if p[1]+L['lo'][1]+1>L['d']['fallY']]
    v=lambda P:np.array([10**6 if leaf(p) else int(s[p]) for p in P])
    D[n]=(v(c),v(bad))
def err(ns,t): # each level counts the same
    a=np.mean([np.mean(D[n][0]>t) for n in ns]); m=[n for n in ns if len(D[n][1])]; b=np.mean([np.mean(D[n][1]<=t) for n in m]); return a+b
T=[4,6,8,10,12,16,20,22,24,30,40,50,60,80,120]
print('all', [(t,round(err(D,t),3)) for t in T])
for n in D:
    o=[m for m in D if m!=n]; e=[(round(err(o,t),4),t) for t in T]; b=min(e)[0]; ok=[t for x,t in e if x==b]
    t=24; c,bad=D[n]
    print(f"{n:12s} best on the others {ok}  | at 24 here: course taken for scenery {np.mean(c>t):.0%} of {len(c)}, scenery taken for course {'-' if not len(bad) else f'{np.mean(bad<=t):.0%} of {len(bad)}'}")
