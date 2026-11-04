"""Generate numeric oracles from the original Java room, outside the Android source tree.
Requires git and a JDK. No playback or sound output.
"""
from pathlib import Path
import hashlib, json, os, subprocess, tempfile
root=Path(__file__).resolve().parents[1]
source=subprocess.check_output(['git','show','f4716858cec5c03ec9bb9b7f66b709cfa4648815:app/src/main/java/com/interbus/ondaplayer/RoomEffects.java'],cwd=root)
assert hashlib.sha256(source).hexdigest()=='e4b3bf966607bba27341543922781c6bd8c21e8add24a1bd079282421485e292'
out=root/'app/src/test/resources/reverb'
out.mkdir(parents=True,exist_ok=True)
with tempfile.TemporaryDirectory(prefix='onda-reverb-reference-') as temporary:
    package=Path(temporary)/'com/interbus/ondaplayer'
    package.mkdir(parents=True)
    (package/'RoomEffects.java').write_bytes(source)
    (package/'DspConfig.java').write_text('package com.interbus.ondaplayer; final class DspConfig { boolean enabled=true,pro=true; double reverb=.5,crossfeed=0; }')
    (package/'Generate.java').write_text('package com.interbus.ondaplayer;\nimport java.io.*;\npublic class Generate {\n static float input(int i,int rate,int ch){if(i==0)return ch==0?.1f:-.05f;if(i>=rate/2&&i<rate)return ((i*(ch+1)%257)-128)/128f*.01f;if(i>=rate)return ch==0?.001f:-.002f;return 0f;}\n public static void main(String[] args)throws Exception{for(int rate:new int[]{44100,48000}){\n RoomEffects room=new RoomEffects(rate);room.target(new DspConfig());\n try(PrintWriter out=new PrintWriter(args[0]+"/historical-room-"+rate+".csv")) {\n out.println("# f4716858cec5c03ec9bb9b7f66b709cfa4648815 RoomEffects.java; reverb=.5; crossfeed=0; decay=.8; damping=.35; predelay=0; before old limiter");\n for(int i=0;i<rate*2;i++){room.process(input(i,rate,0),input(i,rate,1),true);if(i%113==0 || i<64 || i==rate*2-1)out.println(i+","+Double.toString(room.left)+","+Double.toString(room.right));}\n }} }\n}\n')
    (package/'GenerateCombined.java').write_text('package com.interbus.ondaplayer;\nimport java.io.*;\npublic class GenerateCombined {\n static float input(int i,int rate,int ch){if(i==0)return ch==0?.1f:-.05f;if(i>=rate/2&&i<rate)return ((i*(ch+1)%257)-128)/128f*.01f;if(i>=rate)return ch==0?.001f:-.002f;return 0f;}\n public static void main(String[] args)throws Exception{for(int rate:new int[]{44100,48000})for(boolean combined:new boolean[]{false,true}){\n RoomEffects room=new RoomEffects(rate);DspConfig cfg=new DspConfig();cfg.reverb=combined?.5:0;cfg.crossfeed=.5;room.target(cfg);\n try(PrintWriter out=new PrintWriter(args[0]+"/historical-"+(combined?"combined":"crossfeed")+"-"+rate+".csv")) {\n out.println("# f4716858cec5c03ec9bb9b7f66b709cfa4648815 RoomEffects.java; crossfeed=.5; reverb="+cfg.reverb+"; before old limiter");\n for(int i=0;i<rate*2;i++){room.process(input(i,rate,0),input(i,rate,1),true);if(i%113==0 || i<64 || i==rate*2-1)out.println(i+","+Double.toString(room.left)+","+Double.toString(room.right));}\n }} }\n}\n')
    java_bin=Path(os.environ['JAVA_HOME'])/'bin' if 'JAVA_HOME' in os.environ else Path('/usr/bin')
    subprocess.run([str(java_bin/'javac'),*[str(f) for f in package.glob('*.java')]],check=True)
    subprocess.run([str(java_bin/'java'),'-cp',temporary,'com.interbus.ondaplayer.Generate',str(out)],check=True)
    subprocess.run([str(java_bin/'java'),'-cp',temporary,'com.interbus.ondaplayer.GenerateCombined',str(out)],check=True)
manifest={'source_commit':subprocess.check_output(['git','rev-parse','f4716858cec5c03ec9bb9b7f66b709cfa4648815'],cwd=root,text=True).strip(),
          'source_sha256':hashlib.sha256(source).hexdigest(),
          'position':'RoomEffects output before historical SamplePeakLimiter',
          'fixture_sha256':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(out.glob('*.csv'))}}
(out/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
