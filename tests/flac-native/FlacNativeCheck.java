package com.interbus.ondaplayer;

import androidx.media3.common.audio.AudioProcessor;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/**
 * Operação FLAC nativo — verificação na JVM com arquivos reais (tests/fixtures/flac).
 *
 * <p>O que roda aqui é o código do próprio app (AudioFileProbe, OndaDspAudioProcessor, OndaLoudness,
 * HiResPolicy). O decodificador do Android não roda na JVM: o ffmpeg decodifica os mesmos arquivos e
 * os dois modos de saída do decodificador FLAC do Android são reproduzidos (float, e 16 bits por
 * descarte dos 8 bits de baixo). Não é evidência de aparelho; é evidência do que cada caminho faz
 * com as amostras.
 */
public final class FlacNativeCheck {
  static int failures=0;
  static void check(boolean ok,String what){System.out.println((ok?"  ok   ":"  FALHA ")+what);if(!ok)failures++;}

  public static void main(String[] args)throws Exception{
    Path dir=Paths.get(args.length>0?args[0]:"tests/fixtures/flac");
    System.out.println("1. Leitura do formato real (AudioFileProbe do app)");
    Object[][] expected={{"flac-16-44100.flac","FLAC",44100,16},{"flac-24-48000.flac","FLAC",48000,24},{"flac-24-96000.flac","FLAC",96000,24},{"mp3-44100.mp3","MP3",44100,0},{"aac-44100.m4a",null,44100,0}};
    for(Object[] e:expected){
      AudioFileProbe.Result r;try(InputStream in=new BufferedInputStream(Files.newInputStream(dir.resolve((String)e[0])))){r=AudioFileProbe.inspect(in);}
      String got=r==null?"(sem leitura)":r.format+" "+r.sampleRate+" Hz "+r.bitDepth+" bits "+r.channels+" canais";
      System.out.println("     "+e[0]+" → "+got);
      if("FLAC".equals(e[1]))check(r!=null&&e[1].equals(r.format)&&r.sampleRate==(int)e[2]&&r.bitDepth==(int)e[3],e[0]+": formato, taxa e bits corretos");
      else if(e[1]!=null)check(r!=null&&e[1].equals(r.format),e[0]+": formato reconhecido (taxa e canais vêm do MediaExtractor na importação)");
      else System.out.println("     (MP4/AAC: o leitor de assinatura não lê; o formato vem do MediaExtractor na importação)");
    }

    System.out.println("2. Float x 16 bits na saída do decodificador (mesmos arquivos, decodificados pelo ffmpeg)");
    for(String name:new String[]{"flac-16-44100.flac","flac-24-48000.flac","flac-24-96000.flac"}){
      int rate=Integer.parseInt(name.replaceAll(".*-(\\d+)\\.flac","$1")),bits=name.contains("-24-")?24:16;
      int[] s32=asInts(decode(dir.resolve(name),"s32le"));float[] f32=asFloats(decode(dir.resolve(name),"f32le"));
      check(s32.length==f32.length&&s32.length>0,name+": "+s32.length/2+" quadros decodificados");
      // Float 32: cada amostra de 24 bits volta exatamente ao inteiro original.
      long floatErrors=0;for(int i=0;i<s32.length;i++){long back=Math.round((double)f32[i]*2147483648.0);if(back!=s32[i])floatErrors++;}
      check(floatErrors==0,name+": saída float preserva todas as amostras ("+floatErrors+" diferentes)");
      // 16 bits como o decodificador do Android faz em modo 16 bits: descarta os bits de baixo.
      long changed=0;double err=0;for(int v:s32){int s16=(v>>16)<<16;if(s16!=v)changed++;double d=(v-s16)/2147483648.0;err+=d*d;}
      double errDb=changed==0?Double.NEGATIVE_INFINITY:10*Math.log10(err/s32.length);
      if(bits==16)check(changed==0,name+": fonte de 16 bits passa inteira em 16 bits");
      else check(changed>s32.length/2,name+": em 16 bits "+pct(changed,s32.length)+" das amostras mudam; erro RMS "+String.format(Locale.ROOT,"%.1f",errDb)+" dBFS");
      // Último segundo: só a cauda de 3 kHz a -110 dBFS. Em 24 bits ela existe; em 16 bits o truncamento a destrói.
      int tail=s32.length-2*rate;int[] end=Arrays.copyOfRange(s32,tail,s32.length);
      double src=tone(end,rate,3000,false),trunc=tone(end,rate,3000,true);long silent=0;for(int v:end)if((v>>16)==0||(v>>16)==-1)silent++;
      if(bits==16)System.out.println("     cauda de 3 kHz: não existe numa fonte de 16 bits (abaixo de 1 degrau já na gravação)");
      else System.out.println(String.format(Locale.ROOT,"     cauda de 3 kHz: fonte %.1f dBFS · após 16 bits %.1f dBFS (o tom vira um degrau de 1 bit: distorção, não o original)",src,trunc));
      if(bits==24)check(src>-112&&src<-108&&(trunc<-140||Math.abs(trunc-src)>6),name+": cauda de -110 dBFS só sobrevive no caminho float");
    }

    System.out.println("3. Processador do Onda (OndaDspAudioProcessor) com PCM 16 bits real");
    short[] pcm=asShorts(decode(dir.resolve("flac-16-44100.flac"),"s16le"));
    OndaLoudness loudness=new OndaLoudness();AudioLabBackend lab=new AudioLabBackend(DspConfig.preset("flat",false),()->{});
    loudness.setEnabled(false);short[] off=run(new OndaDspAudioProcessor(loudness,lab),pcm,44100);
    check(Arrays.equals(off,pcm),"normalização, volume e Audio Lab desligados: saída idêntica à entrada (bit a bit)");
    OndaLoudness on=new OndaLoudness();short[] normalized=run(new OndaDspAudioProcessor(on,new AudioLabBackend(DspConfig.preset("flat",false),()->{})),pcm,44100);
    long diff=0;for(int i=0;i<pcm.length;i++)if(pcm[i]!=normalized[i])diff++;
    check(diff>0,"normalização ligada (padrão do app): "+pct(diff,pcm.length)+" das amostras alteradas, ganho final "+String.format(Locale.ROOT,"%+.2f dB",on.gainDb()));
    OndaLoudness boosted=new OndaLoudness();boosted.setEnabled(false);boosted.setBoost(1.5f);short[] b=run(new OndaDspAudioProcessor(boosted,new AudioLabBackend(DspConfig.preset("flat",false),()->{})),pcm,44100);
    check(!Arrays.equals(b,pcm),"Forçar volume 150%: amostras alteradas (como esperado)");
    boolean rejects24=false;try{new OndaDspAudioProcessor(loudness,lab).configure(new AudioProcessor.AudioFormat(48000,2,androidx.media3.common.C.ENCODING_PCM_FLOAT));}catch(AudioProcessor.UnhandledAudioFormatException e){rejects24=true;}
    check(rejects24,"o processador só aceita PCM 16 bits (por isso o Media3 converte tudo para 16 bits antes dele)");

    System.out.println("3b. Conferência de float (FloatPcmCheck): o bug do aparelho, 16 bits lidos como float");
    for(String name:new String[]{"flac-16-44100.flac","flac-24-48000.flac","flac-24-96000.flac","mp3-44100.mp3","aac-44100.m4a"}){
      byte[] f32=decode(dir.resolve(name),"f32le"),s16=decode(dir.resolve(name),"s16le");
      check(verdictOf(f32)==FloatPcmCheck.VALID,name+": float de verdade é aceito");
      check(verdictOf(s16)==FloatPcmCheck.INVALID,name+": 16 bits anunciados como float são recusados (antes de tocar)");
    }
    check(verdictOf(new byte[64*1024])==FloatPcmCheck.UNKNOWN,"silêncio não decide (espera o som começar)");
    { // Trecho baixinho em 16 bits (fade): também é recusado, pelos valores subnormais.
      ByteBuffer quiet=ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN);Random r=new Random(5);
      while(quiet.remaining()>=2)quiet.putShort((short)(r.nextInt(400)-200));
      check(verdictOf(quiet.array())==FloatPcmCheck.INVALID,"16 bits baixinho lido como float é recusado");
    }
    System.out.println("4. Regra do caminho fiel (HiResPolicy)");
    check(HiResPolicy.faithful(true,false,false,1f,1f),"alta resolução ligada e nada processando → caminho fiel");
    check(!HiResPolicy.faithful(false,false,false,1f,1f),"alta resolução desligada → processado");
    check(HiResPolicy.blocker(true,true,false,1f,1f).contains("Normalização"),"normalização ligada bloqueia o caminho fiel");
    check(HiResPolicy.blocker(true,false,true,1f,1f).contains("Audio Lab"),"Audio Lab ligado bloqueia");
    check(HiResPolicy.blocker(true,false,false,1.2f,1f).contains("Forçar volume"),"Forçar volume bloqueia");
    check(HiResPolicy.blocker(true,false,false,1f,1.25f).contains("Velocidade"),"velocidade ≠ 1× bloqueia");
    check(HiResPolicy.effectiveBits(androidx.media3.common.C.ENCODING_PCM_FLOAT)==24&&HiResPolicy.effectiveBits(2)==16,"float conta como 24 bits úteis; PCM 16 como 16");
    check(HiResPolicy.verdict(24,16,false).contains("Reduzido de 24 para 16"),"veredito avisa a redução de 24 para 16 bits");
    check(HiResPolicy.verdict(24,24,false).startsWith("Entregue ao Android sem reduzir"),"veredito do caminho fiel não fala em bit-perfect");

    System.out.println(failures==0?"\nFLAC nativo: todas as verificações passaram.":"\nFLAC nativo: "+failures+" falha(s).");
    System.exit(failures==0?0:1);
  }

  /** Passa os bytes em pedaços de 4 KiB, como buffers do decodificador, até decidir. */
  static int verdictOf(byte[] bytes){
    FloatPcmCheck.State state=new FloatPcmCheck.State();
    for(int at=0;at<bytes.length;at+=4096){
      ByteBuffer chunk=ByteBuffer.wrap(bytes,at,Math.min(4096,bytes.length-at)).slice().order(ByteOrder.LITTLE_ENDIAN);
      if(FloatPcmCheck.inspect(chunk,state)!=FloatPcmCheck.UNKNOWN)break;
    }
    return state.verdict;
  }
  static byte[] decode(Path file,String format)throws Exception{
    Process p=new ProcessBuilder("ffmpeg","-hide_banner","-loglevel","error","-i",file.toString(),"-f",format,"-").redirectErrorStream(false).start();
    byte[] out=p.getInputStream().readAllBytes();if(p.waitFor()!=0)throw new IOException("ffmpeg falhou em "+file);return out;
  }
  static int[] asInts(byte[] b){IntBuffer x=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();int[] r=new int[x.remaining()];x.get(r);return r;}
  static float[] asFloats(byte[] b){FloatBuffer x=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();float[] r=new float[x.remaining()];x.get(r);return r;}
  static short[] asShorts(byte[] b){ShortBuffer x=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();short[] r=new short[x.remaining()];x.get(r);return r;}
  static String pct(long n,long total){return String.format(Locale.ROOT,"%.1f%%",100.0*n/total);}
  /** Amplitude (dBFS) do tom no canal esquerdo, por Goertzel; truncate=true aplica o modo 16 bits. */
  static double tone(int[] s32,int rate,double freq,boolean truncate){
    int n=s32.length/2;double w=2*Math.PI*freq/rate,c=2*Math.cos(w),s1=0,s2=0;
    for(int i=0;i<n;i++){int v=s32[2*i];if(truncate)v=(v>>16)<<16;double x=v/2147483648.0;double s=x+c*s1-s2;s2=s1;s1=s;}
    double power=s1*s1+s2*s2-c*s1*s2;return 20*Math.log10(Math.max(1e-30,2*Math.sqrt(Math.max(power,0))/n));
  }
  static short[] run(OndaDspAudioProcessor p,short[] input,int rate)throws Exception{
    p.configure(new AudioProcessor.AudioFormat(rate,2,androidx.media3.common.C.ENCODING_PCM_16BIT));p.flush();
    ShortBuffer out=ShortBuffer.allocate(input.length);int block=1024*2;
    for(int at=0;at<input.length;at+=block){
      int len=Math.min(block,input.length-at);ByteBuffer in=ByteBuffer.allocateDirect(len*2).order(ByteOrder.nativeOrder());
      for(int i=0;i<len;i++)in.putShort(input[at+i]);in.flip();p.queueInput(in);
      ByteBuffer o=p.getOutput().order(ByteOrder.nativeOrder());while(o.remaining()>=2)out.put(o.getShort());
    }
    return Arrays.copyOf(out.array(),out.position());
  }
}
