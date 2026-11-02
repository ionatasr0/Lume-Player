# Synthetic reference audio; ffmpeg and ffprobe required.
from pathlib import Path
import math,random,subprocess,json,struct
root=Path(__file__).resolve().parents[1]/'app/src/test/resources/6cc';root.mkdir(parents=True,exist_ok=True)
for rate,bits,channels in [(44100,16,1),(44100,16,2),(48000,24,1),(48000,24,2),(96000,24,1),(96000,24,2)]:
 name=f'{rate}-{bits}-{channels}';rng=random.Random(143);pcm=bytearray()
 for i in range(10001):
  a=math.sin(i*2*math.pi*431/rate)*.6+rng.uniform(-.05,.05)
  for ch in range(channels):
   v=int((a if ch==0 else a*.8+math.sin(i*.07)*.1)*((1<<(bits-1))-1))
   pcm.extend(v.to_bytes(bits//8,'little',signed=True))
 flac=root/(name+'.flac')
 subprocess.run(['ffmpeg','-v','error','-y','-f',f's{bits}le','-ar',str(rate),'-ac',str(channels),'-i','pipe:0','-c:a','flac','-compression_level','8',str(flac)],input=pcm,check=True)
 packets=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_packets','-show_entries','packet=pos,size','-of','json',str(flac)]))['packets']
 data=flac.read_bytes();framed=bytearray(data[:42]);framed.extend(struct.pack('<I',len(packets)))
 for p in packets:
  size,pos=int(p['size']),int(p['pos']);framed.extend(struct.pack('<I',size));framed.extend(data[pos:pos+size])
 (root/(name+'.frames')).write_bytes(framed);(root/(name+'.pcm')).write_bytes(pcm)

for rate,bits in [(44100,16),(48000,24),(96000,24)]:
 subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i',f'anullsrc=r={rate}:cl=stereo','-t','3','-sample_fmt','s16' if bits==16 else 's32','-c:a','flac',str(root/f'control-{rate}.flac')],check=True)
