"""Generate HikaQ's original jet sound bank (NumPy, FFmpeg with libvorbis).

Noise is shaped on a periodic Fourier grid. All rotating components close on
whole cycles, including their slow phase modulation. No third-party samples.
"""
import json
import subprocess
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]/'src/main/resources/assets/j35a'
RATE = 48000
OUT = ROOT/'sounds/aircraft'
rng = np.random.default_rng(350144)
events = {}


def setup(seconds):
    global t, f, period
    period = seconds
    t = np.arange(round(seconds*RATE))/RATE
    f = np.fft.rfftfreq(len(t), 1/RATE)


def rms(x):
    return x / np.sqrt(np.mean(x*x))


def noise(lo, hi, tilt=0.):
    a = rng.standard_normal(len(f))+1j*rng.standard_normal(len(f))
    roll = (1+(lo/np.maximum(1, f))**6)*(1+(f/hi)**6)
    a *= (1+f/lo)**(-tilt) / np.sqrt(roll)
    a[0] = 0
    return rms(np.fft.irfft(a, n=len(t)))


def tone(hz, drift=0., phase=0.):
    cycles = round(hz*period)
    return np.sin(2*np.pi*cycles*t/period+drift+phase)


def pressure_harmonics(low):
    # Asymmetric compression of the same pressure fluctuations, with the
    # fundamental removed. This keeps the growl audible on small speakers.
    x = rms(low)
    y = np.tanh(1.18*x+.38)
    y -= y.mean()+x*np.mean(x*y)
    return rms(y)


def envelope(start, length, attack=.012, decay=.06):
    return np.clip((t-start)/attack,0,1)*np.clip((start+length-t)/decay,0,1)


def strike(at, hz, weight=1., decay=.09):
    dt = np.maximum(0, t-at)
    bell = sum(a*np.sin(2*np.pi*h*hz*dt)*np.exp(-dt*(h**.55)/decay)
               for a,h in [(1.,1),(.58,1.77),(.37,3.26),(.17,6.07)])
    return weight*(bell+noise(280,6000)*np.exp(-dt/.016))*(t>=at)*np.minimum(dt/.002,1)


def write(name, samples, gain=.182, one=False):
    a = samples-np.mean(samples)
    amp = np.quantile(abs(a),.993) if one else np.std(a)
    x = np.tanh(a*(gain/amp))
    if one:
        x *= envelope(0,period,.004,.036)
    target = OUT/(name+'.ogg')
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f','f32le','-ar',str(RATE),
                    '-ac','1','-i','-','-map_metadata','-1','-c:a','libvorbis',
                    '-q:a','6',str(target)],input=x.astype('<f4').tobytes(),check=True)
    key='aircraft.'+name
    events[key]={'sounds':[{'name':'j35a:aircraft/'+name,'attenuation_distance':224}]}
    print(name, len(x), 'peak %.2f RMS %.3f'%(abs(x).max(),np.std(x)))


def bay_sounds():
    # Independent seed keeps the existing engine bank byte-for-byte intact
    # when only the bay effects are regenerated.
    global rng
    rng = np.random.default_rng(350152)
    setup(.46)
    stop = strike(.007, 124, .86, .073) + strike(.033, 241, .67, .062)
    catch = strike(.092, 370, .36, .048) + strike(.127, 169, .21, .071)
    write('bay_lock', stop+catch+.28*noise(66, 346)*envelope(.005, .37, .006, .30), .54, True)

    # A short detent, then a pneumatic stroke. Clear the sound before
    # ignition at the end of the six-tick release animation.
    setup(.285)
    latch = strike(.005, 307, .84, .052) + strike(.024, 152, 1.14, .074)
    hiss = (.58*noise(260, 2300, .4)+.23*noise(1480, 6180))*envelope(.02, .21, .016, .15)
    write('rack', latch+hiss+strike(.175, 92, .33, .065), .55, True)

    # A broad pressure front and fast, receding rush with a darker tail.
    setup(.96)
    front = noise(42, 169)+.54*noise(108, 487)
    body = front+.62*pressure_harmonics(front)
    crack = noise(300, 5600, .28)*envelope(.005, .156, .006, .128)
    rush = noise(120, 1860, .34)*(1+.14*noise(10, 32))
    write('ignition', .78*crack+body*envelope(.002, .56, .016, .477)
          +rush*envelope(.02, .65, .057, .56)*.89
          +noise(49, 545, .54)*envelope(.09, .846, .14, .68)*.47, .63, True)


def generate():
    OUT.mkdir(parents=True,exist_ok=True)
    # Core rumble: two independent, slowly wandering rotor families.
    setup(9)
    pulse = np.exp(.085*noise(.3,3)+.053*noise(4,17))
    hot = noise(43,265,.22)*pulse
    jet = noise(184,1860,.78)
    left = .78*tone(.44)+.38*tone(1.27)
    right = .71*tone(.69)+.39*tone(1.65)
    shudder = tone(71,left)+.85*tone(72.6,right)+.28*tone(142,2*left)
    growl = tone(173,.7*left)+.88*tone(175,.8*right)+.46*tone(346,1.4*left)
    hiss = noise(440,6200,.46)
    rumble = hot+.55*noise(73,147)*pulse+.23*shudder
    write('core',rumble+.40*pressure_harmonics(rumble)+.60*jet+
          .22*hiss+.24*growl+.14*np.tanh(hot*jet),.232)
    setup(7)
    # Narrow resonances interspersed with filtered compressor hiss.
    a = .78*tone(.71)+.4*tone(1.43)+.18*noise(.5,7)
    b = .73*tone(.43)+.22*noise(.4,5)
    inlet = (.81*noise(380,4100,.68)+.51*noise(1220,1820)+.31*noise(2350,7350)+
             .33*noise(229,570)+.65*tone(421,a)+.46*tone(426,b)+
             .43*tone(842,2*a)+.27*tone(852,2*b)+.22*tone(1684,3*a)+
             .18*tone(2611,b)+.13*tone(2883,4*b))
    write('inlet',inlet*(1+.052*noise(.3,6)),.143)
    setup(8)
    # Turbulent reheat: a separate bass bed and short, irregular shock transients.
    bass = noise(34,105)+.87*noise(93,338)
    jet = noise(176,2930,.38)
    burst = noise(10,64)
    swell = 1+.113*noise(.35,5)+.09*burst
    # The crackle rides the sustained jet, with quieter gaps between bursts.
    cracks = np.tanh(jet*(.55+np.maximum(0,burst+.28)**2))
    write('reheat',swell*(bass+.51*pressure_harmonics(bass)+.65*noise(220,1530,.44))+
          .55*cracks+.16*noise(830,4800),.296)
    setup(8)
    shell = (.72*noise(47,236,.51)+.34*noise(67,117)+.16*noise(295,550)
             +.20*tone(112,.46*tone(.51))+.16*tone(113.5)+.086*tone(332)+.056*tone(668))
    write('cabin',shell+.16*pressure_harmonics(shell)+.11*noise(530,2110,.8),.174)
    setup(9)
    write('wind',(noise(172,1820,.72)+.46*noise(460,4920,.8)+.91*noise(36,165))*
          (1+.118*noise(.18,1.9)+.047*noise(1.8,10))+.15*noise(83,117),.154)
    setup(5)
    roll = noise(37,217)+.62*noise(190,1140,.79)+.23*noise(853,3250,.44)
    write('runway',roll*(1+.12*noise(.3,6)+.21*np.maximum(tone(7.6),0)**6)
          +.19*tone(76,.43*tone(3.6)),.157)
    # Drops hitting the canopy excite the same damped shell. A pitched sine
    # per drop sounds like water hitting a pool instead of closed glazing.
    setup(9)
    drops = .34*noise(180,2900,.57)+.16*noise(850,5400,.17)
    for rate,lo,hi,tail,amp in [(275,850,5100,.0024,.53),
                                (76,370,2900,.004,1.1),
                                (19,185,1430,.007,1.68)]:
        surface = noise(lo,hi,.34)
        for _ in range(round(period*rate)):
            life = tail*rng.uniform(.68,1.26)
            dt = t[:round(life*6*RATE)]
            idx = (rng.integers(len(t))+np.arange(len(dt)))%len(t)
            tap = np.minimum(dt/.00042,1)*np.exp(-dt/life)
            drops[idx] += amp*rng.uniform(.25,1.35)*surface[idx]*tap
    write('rain',drops*(1+.086*noise(.24,1.6)),.088)
    setup(2)
    write('hydraulic',.66*noise(180,1540,.43)+.66*tone(412,.63*tone(3))+
          .43*tone(827)+.26*noise(64,194)+.12*noise(1550,4700),.132)
    setup(.83)
    write('lock', strike(.01,137,.71)+strike(.12,75,1.25,.135)+strike(.153,238,.41)+
          strike(.28,383,.12)+.26*noise(85,1250)*envelope(.013,.227,.03,.18),.52,True)
    setup(.56)
    write('latch',strike(.018,235,.77,.043)+strike(.092,122,1.1,.073)+
          noise(540,4600)*envelope(.07,.39,.04,.30)*.135,.42,True)
    setup(1.18)
    write('lightoff',noise(28,96)*envelope(.005,1.15,.085,.97)+
          .61*noise(57,890,.79)*envelope(.007,.67,.032,.49)+
          .47*np.sin(2*np.pi*(43*t-18*np.exp(-4*t)))*envelope(0,.8,.067,.68),.51,True)
    setup(1.27)
    impact = strike(.065,58,.35,.11)+strike(.138,82,.17,.135)
    scrub = (.43*noise(230,3100,.5)+.22*noise(1080,1670)+.5*np.sin(2*np.pi*(510*t+455*t*t)))
    write('touchdown',impact+.78*noise(38,182)*envelope(.018,1.12,.09,.945)
          +scrub*envelope(.013,.45,.041,.35)*.65,.44,True)
    bay_sounds()
    for name in ('bay_lock', 'rack', 'ignition'):
        events['aircraft.'+name]['subtitle']='subtitles.j35a.'+name
    (ROOT/'sounds.json').write_text(json.dumps(events,indent=2)+'\n',encoding='utf8')


if __name__ == '__main__':
    generate()
