from feat import *
def surf(L):
    G,top=L['G'],L['top']; out=np.zeros(G.shape,np.int32)
    T=np.where(top,G,0)
    for i in np.unique(T):
        if i==0: continue
        l,n=nd.label(T==i,S26); out+=np.append(0,np.bincount(l.ravel())[1:])[l]
    return out
if __name__=='__main__':
    for f in sorted(glob.glob('/home/claude/work/gen/levels/*.json')):
        n=f.split('/')[-1][:-5]; L=level(f); s=surf(L); fail={k.replace('minecraft:','') for k in L['d']['failBlocks']}
        c=[p for p in L['course'] if L['top'][p]]
        near=np.zeros(L['G'].shape,bool)
        for p in L['course']: near[p]=True
        near=nd.binary_dilation(near,iterations=6)
        bad=[tuple(p) for p in np.argwhere(np.isin(L['G'],[i for i,k in enumerate(L['names']) if k in fail])&L['top']&near) if p[1]+L['lo'][1]+1>L['d']['fallY']]
        q=lambda P:[int(v) for v in np.percentile([s[p] for p in P],[10,50,75,90,100])] if P else '-'
        big=collections.Counter((L['names'][L['G'][p]],int(s[p])) for p in c if s[p]>=20)
        small=collections.Counter((L['names'][L['G'][p]]) for p in bad if s[p]<20)
        leaf=[L['names'][L['G'][p]] for p in c if 'leaves' in L['names'][L['G'][p]]]
        print(f"{n:12s} course {len(c):4d} {q(c)} big {dict(big)} leaves {len(leaf)}\n{'':12s} bad {len(bad):5d} {q(bad)} small {dict(small.most_common(8))}")
