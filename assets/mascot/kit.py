"""Tiny drawing kit: one node tree, exported to Lottie (for the app) and SVG (to look at)."""
import math,re,json
INK='#10201A';CREAM='#FFF8EA';CSH='#E6D9BC';BILL='#FFB31A';BMID='#F59A12';BSH='#E07F00';BLT='#FFDC85'
JK='#076643';JSH='#044A30';JLT='#0E8258';SL='#21C063';SSH='#159A4B';SLT='#5FE08F';BLU='#37AEE2';BLS='#1E88BE';BLL='#9ADBF6';BLD='#14618A';RED='#E5383B';WHITE='#FFFFFF';PINK='#F6B08E'
def n(v): return round(v,2)
def parse(d):
    """SVG path (M L H V C Q Z, absolute or relative) to subpaths of cubic vertices."""
    tk=re.findall(r'[MLHVCQZmlhvcqz]|-?\d*\.?\d+',d); i=0; out=[]; cur=None; x=y=0; cmd=None
    def num():
        nonlocal i; v=float(tk[i]); i+=1; return v
    while i<len(tk):
        if tk[i].isalpha(): cmd=tk[i]; i+=1
        r=cmd.islower(); c=cmd.upper(); ox,oy=(x,y) if r else (0,0)
        if c=='M':
            x,y=ox+num(),oy+num(); cur={'v':[[x,y]],'i':[[0,0]],'o':[[0,0]],'c':False}; out.append(cur); cmd='l' if r else 'L'
        elif c in 'LHV':
            if c=='L': x,y=ox+num(),oy+num()
            elif c=='H': x=ox+num()
            else: y=oy+num()
            cur['v'].append([x,y]); cur['i'].append([0,0]); cur['o'].append([0,0])
        elif c in 'CQ':
            if c=='C': a,b,p,q,ex,ey=[num()+(ox if k%2==0 else oy) for k in range(6)]
            else:
                a,b,ex,ey=[num()+(ox if k%2==0 else oy) for k in range(4)]; p,q=ex+(a-ex)*2/3,ey+(b-ey)*2/3; a,b=x+(a-x)*2/3,y+(b-y)*2/3
            cur['o'][-1]=[a-x,b-y]; x,y=ex,ey; cur['v'].append([x,y]); cur['i'].append([p-x,q-y]); cur['o'].append([0,0])
        elif c=='Z':
            v=cur['v']
            if len(v)>1 and abs(v[0][0]-v[-1][0])<.01 and abs(v[0][1]-v[-1][1])<.01: cur['i'][0]=cur['i'][-1]; [cur[k].pop() for k in 'vio']
            cur['c']=True; x,y=cur['v'][0]
    return out
class P:
    def __init__(s,d,f=None,st=INK,w=5,dash=None): s.d,s.f,s.st,s.w,s.dash=d,f,st if w else None,w,dash
class T:  # text: becomes a Lottie text layer
    def __init__(s,x,y,t,size,col,k=None): s.x,s.y,s.t,s.size,s.col,s.k=x,y,t,size,col,k
class G:
    def __init__(s,kids,x=0,y=0,r=0,s_=1,a=(0,0),k=None,hold=False,lin=False): s.lin=lin; s.kids=kids if isinstance(kids,list) else [kids]; s.x,s.y,s.r=x,y,r; s.s=s_ if isinstance(s_,tuple) else (s_,s_); s.a=a; s.k=dict(k or {}); s.hold=hold
def F(d,f): return P(d,f,None,0)
def L(d,c=INK,w=5,dash=None): return P(d,None,c,w,dash)
K=.5523
def E(cx,cy,rx,ry,f,st=INK,w=5): 
    a,b=rx*K,ry*K
    return P(f'M{n(cx-rx)} {n(cy)}C{n(cx-rx)} {n(cy-b)} {n(cx-a)} {n(cy-ry)} {n(cx)} {n(cy-ry)}C{n(cx+a)} {n(cy-ry)} {n(cx+rx)} {n(cy-b)} {n(cx+rx)} {n(cy)}C{n(cx+rx)} {n(cy+b)} {n(cx+a)} {n(cy+ry)} {n(cx)} {n(cy+ry)}C{n(cx-a)} {n(cy+ry)} {n(cx-rx)} {n(cy+b)} {n(cx-rx)} {n(cy)}Z',f,st if w else None,w)
def R(x,y,w,h,r,f,st=INK,sw=5):
    k=r*(1-K); X,Y=x+w,y+h
    return P(f'M{n(x+r)} {n(y)}L{n(X-r)} {n(y)}C{n(X-k)} {n(y)} {n(X)} {n(y+k)} {n(X)} {n(y+r)}L{n(X)} {n(Y-r)}C{n(X)} {n(Y-k)} {n(X-k)} {n(Y)} {n(X-r)} {n(Y)}L{n(x+r)} {n(Y)}C{n(x+k)} {n(Y)} {n(x)} {n(Y-k)} {n(x)} {n(Y-r)}L{n(x)} {n(y+r)}C{n(x)} {n(y+k)} {n(x+k)} {n(y)} {n(x+r)} {n(y)}Z',f,st if sw else None,sw)
def white(nd,e,col=WHITE):
    """Same shapes, all white and fatter: the die-cut border of a sticker. Moves with the original."""
    if isinstance(nd,list): return [white(q,e,col) for q in nd]
    if isinstance(nd,T): return G([])
    if isinstance(nd,P): return P(nd.d,col if nd.f else None,col,(nd.w or 0)+2*e)
    m=(abs(nd.s[0])*abs(nd.s[1]))**.5 or 1
    g=G([white(q,e/m,col) for q in nd.kids],nd.x,nd.y,nd.r,nd.s,nd.a,nd.k,nd.hold); return g
def cut(nd,e=7): nd=nd if isinstance(nd,list) else [nd]; return [G(white(nd,e)),*nd]
def osc(N,per,lo,hi,ph=0):
    """Smooth back-and-forth between lo and hi that loops cleanly over N frames."""
    h=per/2; ks=[]; t=-ph*per
    while t<=N+per: ks.append((t,lo if round((t+ph*per)/h)%2==0 else hi)); t+=h
    def at(f):
        for (a,va),(b,vb) in zip(ks,ks[1:]):
            if a<=f<=b: u=(f-a)/(b-a); u=u*u*(3-2*u); return mix(va,vb,u)
    out=[(0,at(0))]+[(round(t),v) for t,v in ks if 0<t<N]+[(N,at(0))]
    return out
def mix(a,b,u): return tuple(x+(y-x)*u for x,y in zip(a,b)) if isinstance(a,tuple) else a+(b-a)*u
def val(ks,f,hold=False):
    if f<=ks[0][0]: return ks[0][1]
    for (a,va),(b,vb) in zip(ks,ks[1:]):
        if a<=f<b: 
            if hold: return va
            u=(f-a)/(b-a); return mix(va,vb,u*u*(3-2*u))
    return ks[-1][1]
# ---------- SVG at one frame
def svg(nd,f):
    if isinstance(nd,list): return ''.join(svg(q,f) for q in nd)
    if isinstance(nd,T):
        o=val(nd.k,f) if nd.k else 100
        return f'<text x="{nd.x}" y="{nd.y}" font-size="{nd.size}" font-weight="700" font-family="Manrope" fill="{nd.col}" opacity="{o/100}">{nd.t}</text>'
    if isinstance(nd,P): return f'<path d="{nd.d}" fill="{nd.f or "none"}"'+(f' stroke="{nd.st}" stroke-width="{nd.w}" stroke-linecap="round" stroke-linejoin="round"' if nd.st else '')+(f' stroke-dasharray="{nd.dash[0]} {nd.dash[1]}"' if nd.dash else '')+'/>'
    k=nd.k; dx,dy=val(k['p'],f) if 'p' in k else (0,0); r=nd.r+(val(k['r'],f) if 'r' in k else 0); m=val(k['s'],f,nd.hold) if 's' in k else (1,1); o=val(k['o'],f,nd.hold) if 'o' in k else 100
    ax,ay=nd.a
    return f'<g transform="translate({n(nd.x+ax+dx)} {n(nd.y+ay+dy)}) rotate({n(r)}) scale({n(nd.s[0]*m[0])} {n(nd.s[1]*m[1])}) translate({-ax} {-ay})" opacity="{n(o/100)}">'+svg(nd.kids,f)+'</g>'
# ---------- Lottie
def rgb(h): return [round(int(h[i:i+2],16)/255,3) for i in (1,3,5)]+[1]
def st(v): return {'a':0,'k':v}
def an(ks,fn,hold=False,lin=False):
    out=[]
    for j,(t,v) in enumerate(ks):
        e={'t':t,'s':fn(v)}
        if j<len(ks)-1:
            if hold: e['h']=1
            elif lin: e['i']={'x':1,'y':1}; e['o']={'x':0,'y':0}
            else: e['i']={'x':.58,'y':1}; e['o']={'x':.42,'y':0}
        out.append(e)
    return {'a':1,'k':out}
def tr(nd):
    k=nd.k; ax,ay=nd.a; bx,by=nd.x+ax,nd.y+ay
    return {'ty':'tr','p':an(k['p'],lambda v:[n(bx+v[0]),n(by+v[1])],False,nd.lin) if 'p' in k else st([n(bx),n(by)]),'a':st([ax,ay]),
     's':an(k['s'],lambda v:[n(nd.s[0]*v[0]*100),n(nd.s[1]*v[1]*100)],nd.hold) if 's' in k else st([n(nd.s[0]*100),n(nd.s[1]*100)]),
     'r':an(k['r'],lambda v:[n(nd.r+v)]) if 'r' in k else st(n(nd.r)),'o':an(k['o'],lambda v:[v],nd.hold) if 'o' in k else st(100),'sk':st(0),'sa':st(0)}
def lot(nd,texts):
    if isinstance(nd,T): texts.append(nd); return None
    if isinstance(nd,P):
        it=[{'ty':'sh','ks':st({q:[[n(a),n(b)] for a,b in sp[q]] for q in 'vio'}|{'c':sp['c']})} for sp in parse(nd.d)]
        if nd.st:
            s={'ty':'st','c':st(rgb(nd.st)),'o':st(100),'w':st(n(nd.w)),'lc':2,'lj':2}
            if nd.dash: s['d']=[{'n':'d','v':st(nd.dash[0])},{'n':'g','v':st(nd.dash[1])},{'n':'o','v':{'a':1,'k':[{'t':0,'s':[0],'i':{'x':1,'y':1},'o':{'x':0,'y':0}},{'t':nd.dash[2],'s':[-nd.dash[3]*(nd.dash[0]+nd.dash[1])]}]}}]
            it.append(s)
        if nd.f: it.append({'ty':'fl','c':st(rgb(nd.f)),'o':st(100),'r':1})
        return {'ty':'gr','it':it+[{'ty':'tr','p':st([0,0]),'a':st([0,0]),'s':st([100,100]),'r':st(0),'o':st(100),'sk':st(0),'sa':st(0)}]}
    kids=[x for x in (lot(q,texts) for q in reversed(nd.kids)) if x]
    return {'ty':'gr','it':kids+[tr(nd)]}
IDT={'o':st(100),'r':st(0),'p':st([0,0,0]),'a':st([0,0,0]),'s':st([100,100,100])}
def lottie(w,h,N,layers):
    """layers: bottom to top, each (nodes, clip rect or None)."""
    out=[]
    for nodes,clip in layers:
        texts=[]; sh=[x for x in (lot(q,texts) for q in reversed(nodes)) if x]
        ly={'ddd':0,'ty':4,'sr':1,'ks':IDT,'ao':0,'shapes':sh,'ip':0,'op':N,'st':0,'bm':0}
        if clip:
            x,y,X,Y=clip; ly['hasMask']=True; ly['masksProperties']=[{'inv':False,'mode':'a','pt':st({'v':[[x,y],[X,y],[X,Y],[x,Y]],'i':[[0,0]]*4,'o':[[0,0]]*4,'c':True}),'o':st(100),'x':st(0)}]
        out.append(ly)
        for t in texts:
            out.append({'ddd':0,'ty':5,'sr':1,'ks':IDT|{'p':st([t.x,t.y,0]),'o':an(t.k,lambda v:[v]) if t.k else st(100)},'ao':0,'t':{'d':{'k':[{'s':{'s':t.size,'f':'Manrope','t':t.t,'j':0,'tr':0,'lh':t.size*1.2,'ls':0,'fc':rgb(t.col)[:3]},'t':0}]},'p':{},'m':{'g':1,'a':st([0,0])},'a':[]},'ip':0,'op':N,'st':0,'bm':0})
    out.reverse()
    for i,l in enumerate(out): l['ind']=i+1
    d={'v':'5.7.4','fr':30,'ip':0,'op':N,'w':w,'h':h,'nm':'duck','ddd':0,'assets':[],'layers':out}
    if any(l['ty']==5 for l in out): d['fonts']={'list':[{'fName':'Manrope','fFamily':'Manrope','fStyle':'Bold','ascent':75}]}
    return json.dumps(d,separators=(',',':'))
