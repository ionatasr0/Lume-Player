# Synthetic audio only; requires Python 3 and ffmpeg on PATH.
from pathlib import Path
import random,math,struct,subprocess,gzip
out=Path(__file__).resolve().parents[1]/'app/src/test/resources/flac'
out.mkdir(parents=True,exist_ok=True)
for bits in (16,24):
 rng=random.Random(1837)
 pcm=bytearray()
 for i in range(10001):
  # Correlated channels exercise stereo decorrelation, LPC and Rice coding.
  left=int((math.sin(i*2*math.pi*431/48000)*.6+rng.uniform(-.07,.07))*((1<<(bits-1))-1))
  right=int(left*.8+math.sin(i*2*math.pi*173/48000)*.1*((1<<(bits-1))-1))
  for value in (left,right):pcm.extend(value.to_bytes(bits//8,'little',signed=True))
 name=f'stereo-{bits}'
 subprocess.run(['ffmpeg','-v','error','-y','-f',f's{bits}le','-ar','48000','-ac','2','-i','pipe:0','-c:a','flac','-compression_level','8',str(out/(name+'.flac'))],input=pcm,check=True)
 (out/(name+'.pcm.gz')).write_bytes(gzip.compress(bytes(pcm),mtime=0))
subprocess.run(['ffmpeg','-v','error','-y','-f','lavfi','-i','anullsrc=r=8000:cl=mono','-t','21.123','-c:a','flac',str(out/'mono-long.flac')],check=True)
