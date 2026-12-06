"""Nyxel brand mark: a face-on spiral galaxy whose core is a black hole.
Two bright arms (plus two faint ones) wind into a pure-black shadow with a thin photon ring; 180-degree rotational symmetry.
All geometry is centre-relative and fits inside r<=33 (adaptive-icon safe zone) at scale 1."""
import math, random, re, sys

HOLE=8.4
SP="M0-12L2.6-2.6 12 0 2.6 2.6 0 12-2.6 2.6-12 0-2.6-2.6Z"
def sp(x,y,s,fill,op=1): return f'<path transform="translate({x:.1f} {y:.1f}) scale({s})" d="{SP}" fill="{fill}" fill-opacity="{op}"/>'
def _stops(*s): return "".join(f'<stop offset="{o}" stop-color="{c}"'+(f' stop-opacity="{a[0]}"' if a else "")+'/>' for o,c,*a in s)
_U='gradientUnits="userSpaceOnUse"'
FAR=[0.0]  # farthest radius any generated geometry reaches; checked against the safe zone in the self-check

def _cr(pts):
  """Catmull-Rom through pts as cubic Bezier segments (continues from the current point = pts[0])."""
  out=""
  for i in range(len(pts)-1):
    p0,p1,p2,p3=pts[max(i-1,0)],pts[i],pts[i+1],pts[min(i+2,len(pts)-1)]
    out+="C{:.2f} {:.2f} {:.2f} {:.2f} {:.2f} {:.2f}".format(p1[0]+(p2[0]-p0[0])/6,p1[1]+(p2[1]-p0[1])/6,p2[0]-(p3[0]-p1[0])/6,p2[1]-(p3[1]-p1[1])/6,*p2)
  return out
def _width(t,lead=.5,start=.42,power=1.15):
  """Arm half-width profile, 0..1 along the arm: swells out of the core, then tapers to a point."""
  return start+(1-start)*math.sin(t/lead*math.pi/2) if t<lead else math.cos((t-lead)/(1-lead)*math.pi/2)**power
def _band(r0,k,theta,hmax,shift=0.0,frac=1.0,rot=0.0,n=26,t0=0.0,t1=1.0,**w):
  """Closed path of a tapered band riding a logarithmic spiral r=r0*e^(k*a).
  shift moves the band sideways (in units of the local half-width), frac scales its width."""
  o,i=[],[]
  for j in range(n+1):
    t=t0+(t1-t0)*j/n; a=theta*t; h=hmax*_width(t,**w); r=r0*math.exp(k*a)+shift*h
    hw=0 if j==n else frac*h  # every band ends in a point
    c,s=math.cos(a+rot),math.sin(a+rot)
    o.append(((r+hw)*c,(r+hw)*s)); i.append(((r-hw)*c,(r-hw)*s)); FAR[0]=max(FAR[0],r+hw)
  return "M{:.2f} {:.2f}".format(*o[0])+_cr(o)+_cr(i[::-1])+"Z"
def _dots(rnd,r0,k,theta,hmax,n,centre,spread,sizes,rot=0.0,tmin=.06):
  """Star clusters / dust specks as round-capped hairline stubs, bucketed by size so each bucket is one path."""
  d={s:"" for s in sizes}
  for _ in range(n):
    t=rnd.uniform(tmin,.98); a=theta*t+rnd.gauss(0,.02); h=hmax*_width(t)
    r=r0*math.exp(k*a)+max(-2.2,min(2.2,rnd.gauss(centre,spread)))*h
    if r<HOLE+1.6 or r>32.4: continue
    FAR[0]=max(FAR[0],r+.3)
    d[rnd.choice(sizes)]+="M{:.2f} {:.2f}h.01".format(r*math.cos(a+rot),r*math.sin(a+rot))
  return d
def _dot_paths(d,colour,op): return "".join(f'<path d="{p}" stroke="{colour}" stroke-opacity="{op}" stroke-width="{s}"/>' for s,p in d.items() if p)

def galaxy(arms=2,turns=1.05,minor=True,seed=3):
  """The disk without its centre. One arm is generated and then rotated, so the symmetry is exact."""
  theta=math.tau*turns; r0=8.0; k=math.log(32.3/r0)/theta; rnd=random.Random(seed)
  B=lambda **kw: _band(r0,k,theta,3.0,**kw)
  arm=(f'<path d="{B(frac=1.65)}" fill="url(#nxArm)" fill-opacity=".26"/>'                 # outer haze
       f'<path d="{B()}" fill="url(#nxArm)" fill-opacity=".92"/>'                           # body
       f'<path d="{B(shift=.42,frac=.2)}" fill="url(#nxRidge)"/>'                           # bright leading ridge
       f'<path d="{B(shift=1.2,frac=.04)}" fill="#A86BFF" fill-opacity=".55"/><path d="{B(shift=-.2,frac=.045)}" fill="#E4DEF7" fill-opacity=".32"/>'  # fine streamers
       f'<path d="{B(shift=-.76,frac=.25,t0=.03)}" fill="#07050D" fill-opacity=".66"/>'     # dust lane on the trailing edge
       f'<path d="{B(shift=-.38,frac=.06,t0=.05)}" fill="#07050D" fill-opacity=".38"/>'
       '<g fill="none" stroke-linecap="round">'
       +_dot_paths(_dots(rnd,r0,k,theta,3.0,70,-.74,.24,(.2,.28,.36,.46)),"#07050D",.5)             # dust mottling
       +_dot_paths(_dots(rnd,r0,k,theta,3.0,180,.5,.8,(.14,.14,.2,.2,.28,.36)),"#E4DEF7",.95)      # star clusters
       +_dot_paths(_dots(rnd,r0,k,theta,3.0,90,.9,.9,(.16,.22,.34)),"#C4B2FF",.85)
       +_dot_paths(_dots(rnd,r0,k,theta,3.0,52,1.45,.5,(.2,.3,.42,.52),tmin=.3),"#6A4BFF",.95)  # blue-violet clusters on the rim
       +'</g>')
  if minor:
    q=math.pi/arms; M=lambda **kw: _band(r0,k,theta*.88,1.25,rot=q,**kw)
    arm+=(f'<path d="{M(frac=1.5)}" fill="url(#nxArm)" fill-opacity=".2"/><path d="{M()}" fill="url(#nxArm)" fill-opacity=".5"/>'
          '<g fill="none" stroke-linecap="round">'+_dot_paths(_dots(rnd,r0,k,theta*.88,1.25,64,.2,1.0,(.14,.18,.24),rot=q),"#E4DEF7",.8)+'</g>')
  return "".join(f'<g transform="rotate({360/arms*j:g})">{arm}</g>' for j in range(arms))
def _bold(fill):
  """Small-size / alpha geometry: two fat comma arms hanging off a ring; shared by launcher_small() and mono()."""
  theta=math.tau*.72; k=math.log(29.5/10)/theta
  one=f'<path d="{_band(10,k,theta,3.7,lead=.35,start=.7,power=1.1,n=18)}"/>'
  return f'<g fill="{fill}">{one}<g transform="rotate(180)">{one}</g></g>'

DEFS=f'''<radialGradient id="nxFog" cx="54" cy="-8" r="80" {_U}>{_stops((0,"#34196A",.9),(1,"#34196A",0))}</radialGradient>
<radialGradient id="nxAtmo" cx="0" cy="0" r="33" {_U}>{_stops((.25,"#A86BFF",.42),(.5,"#7E3FEF",.2),(.8,"#4A2BD8",.07),(1,"#4A2BD8",0))}</radialGradient>
<radialGradient id="nxArm" cx="0" cy="0" r="33" {_U}>{_stops((.26,"#E8B4FF"),(.34,"#C4B2FF"),(.46,"#A86BFF"),(.68,"#7E3FEF"),(1,"#4A2BD8"))}</radialGradient>
<radialGradient id="nxRidge" cx="0" cy="0" r="33" {_U}>{_stops((.27,"#E4DEF7"),(.55,"#E8B4FF",.9),(1,"#C4B2FF",.55))}</radialGradient>
<radialGradient id="nxCore" cx="0" cy="0" r="14" {_U}>{_stops((.6,"#E8B4FF",.75),(.72,"#A86BFF",.4),(.9,"#7E3FEF",.12),(1,"#7E3FEF",0))}</radialGradient>
<linearGradient id="nxStroke" x1="0" y1="0" x2="1" y2="0">{_stops((0,"#6A4BFF"),(.5,"#A86BFF"),(1,"#E58BFF"))}</linearGradient>
<filter id="nxBloom" x="-54" y="-54" width="108" height="108" filterUnits="userSpaceOnUse" color-interpolation-filters="sRGB"><feColorMatrix in="SourceGraphic" type="matrix" values="1 0 0 0 0 0 1 0 0 0 0 0 1 0 0 .9 .9 .9 1 -2.7" result="hi"/><feGaussianBlur in="hi" stdDeviation="1.1" result="b1"/><feGaussianBlur in="hi" stdDeviation="3.6" result="b2"/><feComposite in="b1" in2="b2" operator="arithmetic" k2=".3" k3=".3" result="bb"/><feComposite in="SourceGraphic" in2="bb" operator="arithmetic" k2="1" k3="1"/></filter>
<g id="nxGalaxy">{galaxy()}</g>'''
# nxBloom = threshold -> blur -> add: only pixels brighter than mid-violet spill light, so nothing smears.
# nxGalaxy holds the heavy geometry once; every variant references it with <use>.

def centre():
  # hot inner zone where the arms pour in, the thin photon ring, then (after the bloom) the pure black shadow
  return ('<circle r="14" fill="url(#nxCore)"/><circle r="8.95" fill="none" stroke="#E4DEF7" stroke-width=".4"/>',
          f'<circle r="9.85" fill="none" stroke="#34196A" stroke-opacity=".6" stroke-width=".8"/><circle r="{HOLE}" fill="#000"/>')
def emblem(scale=1,extra=""):
  glow,shadow=centre()
  return (f'<g transform="translate(54 54) scale({scale})"><g filter="url(#nxBloom)"><circle r="33" fill="url(#nxAtmo)"/>'
          f'<use href="#nxGalaxy"/>{glow}{extra}</g>{shadow}</g>')
def night(): return '<rect width="108" height="108" fill="#07050D"/><rect width="108" height="108" fill="url(#nxFog)" opacity=".5"/>'
def dial():
  """Instrument ring for the full emblem (canvas scale): 60 ticks hanging from the outer hairline,
  every 5th long; the four cardinal slots hold a gold crescent (12 o'clock) and three small stars."""
  minor=major=""
  for i in range(60):
    if i%15 in (0,1,14): continue
    a=math.radians(i*6-90); c,s=math.cos(a),math.sin(a)
    if i%5==0: major+=f"M{45.3*c:.2f} {45.3*s:.2f}L{48*c:.2f} {48*s:.2f}"
    else: minor+=f"M{46.7*c:.2f} {46.7*s:.2f}L{48*c:.2f} {48*s:.2f}"
  return ('<g fill="none" stroke="#A86BFF"><circle r="48" stroke-width=".4" stroke-opacity=".8"/><circle r="43.8" stroke-width=".25" stroke-opacity=".45"/>'
          f'<path d="{minor}" stroke-width=".28" stroke-opacity=".7"/><path d="{major}" stroke-width=".42" stroke-opacity=".95"/></g>'
          '<path transform="translate(0 -45.9) rotate(-35) scale(.72)" d="M-1.2-2.6A2.9 2.9 0 1 0 2.6 1.2 2.3 2.3 0 1 1-1.2-2.6Z" fill="#E9D9A6"/>'
          +"".join(sp(45.9*math.cos(a),45.9*math.sin(a),.17,"#E4DEF7") for a in (0,math.pi/2,math.pi)))
def dust(n=26):
  """Sparse star dust in the four corners outside the dial."""
  rnd=random.Random(11); out=""
  while n>0:
    x,y=rnd.uniform(0,54),rnd.uniform(0,108)
    if math.hypot(x-54,y-54)<50.5: continue
    r,o=rnd.uniform(.14,.32),rnd.uniform(.25,.7); n-=1
    out+=f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r:.2f}" fill-opacity="{o:.2f}"/><circle cx="{108-x:.1f}" cy="{108-y:.1f}" r="{r:.2f}" fill-opacity="{o:.2f}"/>'
  return f'<g fill="#E4DEF7">{out}</g>'

def ornate(): return night()+dust()+emblem(1.28,f'<g transform="scale({1/1.28:.4f})">{dial()}</g>')
def launcher(bg=None): return (night() if bg is None else bg)+emblem(1)
def launcher_small(bg=None):
  """<=48px: two fat arms and a ringed shadow, no filters, no texture."""
  return ((night() if bg is None else bg)+'<g transform="translate(54 54)"><circle r="33" fill="url(#nxAtmo)"/>'
          +_bold("url(#nxArm)")+f'<circle r="{HOLE+.6}" fill="#000" stroke="#E4DEF7" stroke-width="1.6"/></g>')
def mono(fill="#fff"):
  # alpha-only: two fat arms hanging off a ring; the shadow is the empty middle
  return f'<g transform="translate(54 54)">{_bold(fill)}<circle r="9.25" fill="none" stroke="{fill}" stroke-width="4.5"/></g>'
def standalone(body,size=108):
  defs=f'<defs>{DEFS}</defs>' if "#nx" in body else ""  # mono references nothing: keep that file tiny
  return f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 108 108">{defs}{body}</svg>\n'
def wordmark(bg=True,height=112):
  """Lockup: emblem + 夜影 (Noto Serif TC) + hand-drawn straight-stroke NYXEL caps (no font needed)."""
  caps=("m0 16v-16l12 16v-16","l6 8.5 6-8.5m-6 8.5v7.5","l12 16m0-16l-12 16","m12 0h-12v16h12m-12-8h9","v16h12")
  nyx='<path d="'+"".join(f"M{124+i*25.5} 78{d}" for i,d in enumerate(caps))+'"/>'  # one path so the gradient spans the word
  panel='<rect width="264" height="112" rx="20" fill="#07050D"/><rect width="264" height="112" rx="20" fill="url(#nxFog)" opacity=".5"/>' if bg else ""
  return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{height*264/112:.0f}" height="{height}" viewBox="0 0 264 112" role="img" aria-label="夜影 Nyxel"><defs>{DEFS}</defs>{panel}'
          f'<g transform="translate(60 56) scale(1.5) translate(-54 -54)">{emblem(1)}</g>'
          '<text x="124" y="62" font-family="\'Noto Serif TC\',\'Noto Serif CJK TC\',serif" font-weight="700" font-size="50" textLength="114" fill="#E4DEF7">夜影</text>'
          f'<g fill="none" stroke="url(#nxStroke)" stroke-width="1.7" stroke-linejoin="miter" stroke-miterlimit="8" stroke-linecap="butt">{nyx}</g></svg>\n')

if __name__=="__main__":
  mono(); launcher_small()  # make sure the bold geometry has been generated before reading FAR
  assert FAR[0]<=33, f"subject reaches r={FAR[0]:.2f}, outside the r=33 safe zone"
  used=set(re.findall(r"url\(#(\w+)\)|href=\"#(\w+)\"",ornate()+launcher()+launcher_small()+wordmark()+DEFS)); used={a or b for a,b in used}
  ids=re.findall(r'id="(\w+)"',DEFS)
  assert set(ids)>=used, f"undefined reference {used-set(ids)}"
  assert all(i.startswith("nx") for i in ids)
  assert not re.search(r"url\(|filter|opacity",mono()), "mono must be flat alpha"
  print("emblem self-check ok, farthest r =",round(FAR[0],2))
  if len(sys.argv)>1:  # python3 scripts/brand_emblem.py assets/brand  -> regenerate every exported file
    out=sys.argv[1].rstrip("/")+"/"
    for name,body in (("nyxel-emblem",ornate()),("nyxel-launcher",launcher()),("nyxel-launcher-small",launcher_small()),("nyxel-mono",mono())):
      open(out+name+".svg","w").write(standalone(body,108))
    open(out+"nyxel-wordmark.svg","w").write(wordmark())
    print("exported to",out)
