"""Run actual build 42 Java DSP as an independent numeric oracle; never plays sound."""
from pathlib import Path
import hashlib
import json
import os
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
DONOR = 'f4716858cec5c03ec9bb9b7f66b709cfa4648815'
OUT = ROOT / 'app/src/test/resources/build42'
FILES = ['app/src/main/java/com/interbus/ondaplayer/RoomEffects.java',
         'app/src/main/java/com/interbus/ondaplayer/SamplePeakLimiter.java',
         'app/src/main/kotlin/com/interbus/ondaplayer/OndaDspAudioProcessor.kt']
sources = {name: subprocess.check_output(['git', 'show', f'{DONOR}:{name}'], cwd=ROOT)
           for name in FILES}
OUT.mkdir(parents=True, exist_ok=True)
HARNESS = r'''
package com.interbus.ondaplayer;
import java.io.*;
public class Quality {
  static float signal(int i,int rate,int ch){
    if(i<rate/4)return i==0?(ch==0?.1f:-.05f):0f;
    if(i<rate/2)return (float)(.1*Math.sin(2*Math.PI*(ch==0?1000:10000)*i/rate));
    if(i<rate)return ch==0?1f:-1f;
    if(i<rate*3/2)return (float)(1.0*Math.sin(2*Math.PI*80*i/rate));
    return 0f;
  }
  public static void main(String[] args)throws Exception{
    for(int rate:new int[]{44100,48000})for(int mode=0;mode<3;mode++){
      DspConfig cfg=new DspConfig();cfg.reverb=mode==1?0:.5;cfg.crossfeed=mode==0?0:.5;
      RoomEffects room=new RoomEffects(rate);room.target(cfg);
      SamplePeakLimiter limiter=new SamplePeakLimiter();limiter.prepare(rate);
      try(PrintWriter out=new PrintWriter(args[0]+"/chain-"+rate+"-"+mode+".csv")){
        out.println("# exact build42 room -> crossfeed -> SamplePeakLimiter; float input; no PCM quantization");
        for(int i=0;i<rate*2;i++){
          room.process(signal(i,rate,0),signal(i,rate,1),true);
          double gain=limiter.gainFor(Math.max(Math.abs(room.left),Math.abs(room.right)));
          if(i%97==0||i<64||i==rate*2-1)out.println(i+","+room.left*gain+","+room.right*gain+","+gain);
        }
      }
    }
    try(PrintWriter out=new PrintWriter(args[0]+"/frequency.csv")){
      out.println("# rate,mode,Hz,rmsL,rmsR,peak,minSafetyGain,saturatedSamples");
      for(int rate:new int[]{44100,48000})for(int mode=0;mode<3;mode++)for(int hz:new int[]{100,1000,10000}){
        DspConfig cfg=new DspConfig();cfg.reverb=mode==1?0:.5;cfg.crossfeed=mode==0?0:.5;
        RoomEffects room=new RoomEffects(rate);room.target(cfg);
        SamplePeakLimiter limiter=new SamplePeakLimiter();limiter.prepare(rate);
        double l2=0,r2=0,peak=0,min=1;int saturated=0;
        for(int i=0;i<rate*2;i++){
          float l=(float)(.1*Math.sin(2*Math.PI*hz*i/rate));
          float r=(float)(.05*Math.cos(2*Math.PI*hz*i/rate));
          room.process(l,r,true);double gain=limiter.gainFor(Math.max(Math.abs(room.left),Math.abs(room.right)));
          double a=room.left*gain,b=room.right*gain;
          if(i>=rate){l2+=a*a;r2+=b*b;peak=Math.max(peak,Math.max(Math.abs(a),Math.abs(b)));min=Math.min(min,gain);if(Math.abs(a)>=1||Math.abs(b)>=1)saturated++;}
        }
        out.println(rate+","+mode+","+hz+","+Math.sqrt(l2/rate)+","+Math.sqrt(r2/rate)+","+peak+","+min+","+saturated);
      }
    }
  }
}
'''
with tempfile.TemporaryDirectory(prefix='onda-build42-') as temp:
    package = Path(temp) / 'com/interbus/ondaplayer'
    package.mkdir(parents=True)
    for name, source in sources.items():
        if name.endswith('.java'):
            (package / Path(name).name).write_bytes(source)
    (package / 'DspConfig.java').write_text('package com.interbus.ondaplayer; final class DspConfig { boolean enabled=true,pro=true; double reverb,crossfeed; }')
    (package / 'Quality.java').write_text(HARNESS)
    java = Path(os.environ.get('JAVA_HOME', '/usr')) / 'bin'
    subprocess.run([str(java / 'javac'), *map(str, package.glob('*.java'))], check=True)
    subprocess.run([str(java / 'java'), '-cp', temp, 'com.interbus.ondaplayer.Quality', str(OUT)], check=True)
manifest = {'donor_commit': DONOR, 'donor_run': 40749614224, 'version_code': 42,
            'donor_apk_sha256': 'f8ab3e033bdf04178b6ed6afdd4d1a3772b009397a6298ff9405c9437ee59c2a',
            'sources': {p: hashlib.sha256(s).hexdigest() for p, s in sources.items()},
            'fixtures': {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(OUT.glob('*.csv'))}}
(OUT / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
