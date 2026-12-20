# SPDX-License-Identifier: GPL-3.0-or-later
# Gera o rascunho da logo em ASCII a partir do PNG da marca.
# Uso: python3 convert.py <ishell_mark_1024.png> <colunas> <erosao> > saida.txt
# small: 32 13 · large: 40 11
import sys
from PIL import Image, ImageFilter
import numpy as np
im=Image.open(sys.argv[1] if len(sys.argv) > 1 else 'ishell_mark_1024.png').convert('RGBA').crop((103,122,921,902))
a=np.array(im).astype(int); A=a[...,3]; B=a[...,2]
cls=np.zeros(A.shape,np.uint8)
cls[(A>20)&(A<180)]=4; cls[(A>=180)&(A<235)]=3; cls[(A>=235)&(B>225)]=2; cls[(A>=235)&(B<=225)]=1
def gen(cols, erode):
    fg=Image.fromarray(((cls>0)*255).astype(np.uint8))
    if erode: fg=fg.filter(ImageFilter.MinFilter(erode))
    F=np.array(fg)>127
    H,W=F.shape; cw=W/cols; ch=cw*2.05; rows=int(np.ceil(H/ch))
    out=[]
    for r in range(rows):
        line=[]
        for c in range(cols):
            y0,y1=int(r*ch),min(H,int((r+1)*ch)); x0,x1=int(c*cw),int((c+1)*cw)
            m=F[y0:y1,x0:x1]
            if m.size==0 or m.mean()<0.12: line.append((' ',0)); continue
            hh=m.shape[0]//2; ww=m.shape[1]//2
            top=m[:hh].mean(); bot=m[hh:].mean(); lef=m[:,:ww].mean(); rig=m[:,ww:].mean(); cov=m.mean()
            if cov>0.72: chr_='l'
            elif top>0.5 and bot<0.2: chr_="'"
            elif bot>0.5 and top<0.2: chr_='.'
            elif cov>0.5: chr_='c' if lef<rig else 'l'
            elif cov>0.3: chr_=';' if lef>=rig else ':'
            else: chr_=':' if top>0.15 and bot>0.15 else ('.' if bot>top else "'")
            k=np.bincount(cls[y0:y1,x0:x1][m].ravel(),minlength=5)[1:].argmax()+1
            line.append((chr_,k))
        out.append(line)
    # trim empty rows
    while out and all(c==' ' for c,_ in out[0]): out.pop(0)
    while out and all(c==' ' for c,_ in out[-1]): out.pop()
    return out
def to_txt(g):
    lines = []
    for l in g:
        s = ''; cur = None
        for c, k in l:
            if c != ' ' and k != cur:
                s += '{%d}' % k; cur = k
            s += c
        lines.append(s.rstrip())
    return '\n'.join(lines) + '\n'

if __name__ == '__main__':
    cols = int(sys.argv[2]) if len(sys.argv) > 2 else 40
    erode = int(sys.argv[3]) if len(sys.argv) > 3 else 11
    sys.stdout.write(to_txt(gen(cols, erode)))
