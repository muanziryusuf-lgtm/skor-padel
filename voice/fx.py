import numpy as np, wave, subprocess
SR=44100
rng=np.random.default_rng(7)
def save(name,x):
    x=x/np.max(np.abs(x))*0.89
    d=(x*32767).astype(np.int16)
    w=wave.open(f'/tmp/claude-0/{name}.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(d.tobytes()); w.close()
    subprocess.run(['ffmpeg','-nostdin','-loglevel','error','-y','-i',f'/tmp/claude-0/{name}.wav','-c:a','libvorbis','-q:a','4',f'/root/padel/res/raw/{name}.ogg'],check=True)
def lp(x,a):  # one-pole lowpass
    y=np.empty_like(x); s=0.0
    for i in range(len(x)): s+=a*(x[i]-s); y[i]=s
    return y
def bandnoise(n,lo,hi):
    X=np.fft.rfft(rng.standard_normal(n)); f=np.fft.rfftfreq(n,1/SR)
    X[(f<lo)|(f>hi)]=0; return np.fft.irfft(X,n)
def env(n,att,rel,total):
    t=np.arange(n)/SR; e=np.minimum(1,t/att)*np.clip((total-t)/rel,0,1); return e
def cheer(dur,claps_rate):
    n=int(dur*SR); t=np.arange(n)/SR
    # crowd roar: several band-noise layers with slow random modulation
    roar=np.zeros(n)
    for lo,hi,g in ((250,900,1.0),(700,2200,0.7),(1800,4000,0.3)):
        mod=np.interp(t,np.linspace(0,dur,12),1+0.35*rng.standard_normal(12)).clip(0.3,1.8)
        roar+=g*bandnoise(n,lo,hi)*mod
    # "woo" voices: noise through formant-ish band sweeping
    for _ in range(6):
        st=rng.uniform(0,dur*0.5); ln=rng.uniform(0.4,1.0); i0=int(st*SR); m=int(ln*SR)
        if i0+m>n: continue
        f0=rng.uniform(300,600); tt=np.arange(m)/SR
        freq=f0*(1+0.6*np.sin(np.pi*tt/ln))
        ph=2*np.pi*np.cumsum(freq)/SR
        v=(np.sin(ph)+0.4*np.sin(2*ph)+0.2*np.sin(3*ph))*np.sin(np.pi*tt/ln)**2
        roar[i0:i0+m]+=0.08*v*np.std(roar)*8
    roar/=np.std(roar)
    # claps
    claps=np.zeros(n)
    k=int(claps_rate*dur)
    burst=bandnoise(int(0.012*SR),800,6000)
    burst*=np.exp(-np.arange(len(burst))/(0.0025*SR))
    for _ in range(k):
        i=rng.integers(0,n-len(burst)); claps[i:i+len(burst)]+=burst*rng.uniform(0.3,1.0)
    claps/=np.std(claps)+1e-9
    x=0.55*roar+0.9*claps
    return x*env(n,0.25,dur*0.55,dur)
def tone(freq,dur,bright=1.0):
    n=int(dur*SR); t=np.arange(n)/SR
    x=np.zeros(n)
    for h in range(1,9):
        x+=np.sin(2*np.pi*freq*h*t+0.3*h)/h**(1.2/bright)
    vib=1+0.004*np.sin(2*np.pi*5.5*t)
    a=np.minimum(1,t/0.03)*np.clip((dur-t)/0.08,0,1)*(0.8+0.2*np.exp(-t*6))
    return x*a
def fanfare():
    notes=[(523.25,0.14),(523.25,0.14),(523.25,0.14),(659.25,0.42),(523.25,0.14),(659.25,0.14),(783.99,0.9)]
    out=[]
    for f,d in notes:
        out.append(tone(f,d)+0.6*tone(f/2,d)+0.2*np.zeros(int(d*SR))); out.append(np.zeros(int(0.02*SR)))
    x=np.concatenate(out)
    chord=sum(tone(f,0.9) for f in (523.25,659.25,783.99))*0.6
    x[-len(chord):]+=chord
    # reverb-ish tail
    tail=np.zeros(len(x)+int(0.6*SR)); tail[:len(x)]=x
    for d,g in ((0.05,0.4),(0.11,0.3),(0.17,0.2),(0.25,0.12)):
        k=int(d*SR); tail[k:k+len(x)]+=g*x
    return tail
def ding():
    dur=0.5; n=int(dur*SR); t=np.arange(n)/SR
    x=np.sin(2*np.pi*1318.5*t)*np.exp(-t*7)+0.5*np.sin(2*np.pi*1975.5*t)*np.exp(-t*9)+0.3*np.sin(2*np.pi*2637*t)*np.exp(-t*14)
    return x*np.minimum(1,t/0.003)
save('fx_cheer',cheer(3.0,90))
save('fx_cheer_big',cheer(5.5,160))
save('fx_fanfare',fanfare())
save('fx_ding',ding())
