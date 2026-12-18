#!/usr/bin/env python3
"""slice.py <recording> dx dz x0 x1 z0 z1 y0 y1: layers of a recording's blocks in Lab coordinates (top first)"""
import sys, math
sys.path.insert(0,'/home/claude/work/rec')
from seg import load, index
n,dx,dz,x0,x1,z0,z1,y0,y1=sys.argv[1],*map(int,sys.argv[2:10])
tr,bl=load(n); idx=index(bl)
def ch(b):
    if b is None: return ' '
    b=b.split('[')[0]
    if b=='air': return '.'
    if 'water' in b or b in('seagrass','tall_seagrass','kelp','kelp_plant','bubble_column'): return '~' if b=='water' else ','
    if 'glass' in b: return 'G'
    if 'slime' in b: return 'S'
    if 'ladder' in b or 'vine' in b: return 'H'
    if 'slab' in b: return '_'
    if 'fence' in b or 'wall' in b or 'pane' in b or 'bars' in b: return '|'
    if 'plate' in b: return 'p'
    if 'trapdoor' in b: return 't'
    if 'magma' in b: return 'M'
    if 'soul_sand' in b: return 'U'
    return '#'
for y in range(y1,y0-1,-1):
    print('y',y,'  x',x0,'..',x1,' (rows z',z0,'..',z1,')')
    for z in range(z0,z1+1):
        print('%5d '%z+''.join(ch(idx.get((x-dx,y,z-dz))) for x in range(x0,x1+1)))
