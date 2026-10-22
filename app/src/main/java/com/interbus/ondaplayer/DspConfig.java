package com.interbus.ondaplayer;

/** Immutable Lab/Pro configuration. Graphic and parametric modes use the same real filter bank. */
final class DspConfig {
  static final int BAND_COUNT=10,MAX_FILTERS=64;
  private static final int[] HZ={31,63,125,250,500,1000,2000,4000,8000,16000};
  private static final double[] THIRD_OCTAVE={20,25,31.5,40,50,63,80,100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000,20000};
  final boolean enabled,pro,experimental64;
  final double bassDb,preampDb,reverb,crossfeed;
  final String preset,mode;
  private final Band[] bands;
  static final class Band {
    final String type;
    final double frequency,gain,q;
    final boolean enabled;
    Band(String type,double frequency,double gain,double q,boolean enabled){
      this.type="lowShelf".equals(type)||"highShelf".equals(type)?type:"peak";
      this.frequency=clean(frequency,20,20000);this.gain=clean(gain,-24,24);this.q=clean(q,.2,10);this.enabled=enabled;
    }
  }
  DspConfig(boolean enabled,double[] gains,double bassDb,String preset){
    this(enabled,false,"graphic",graphicBands(10,gains),bassDb,0,preset,false,0,0);
  }
  private DspConfig(boolean enabled,boolean pro,String mode,Band[] bands,double bassDb,double preampDb,String preset,boolean experimental64,double reverb,double crossfeed){
    if(bands.length>MAX_FILTERS||bands.length>31&&!experimental64)throw new IllegalArgumentException("Mais de 31 filtros exige ativar o modo experimental.");
    for(Band band:bands)if(band==null)throw new IllegalArgumentException("Filtro inválido.");
    this.reverb=pro?clean(reverb,0,.5):0;this.crossfeed=pro?clean(crossfeed,0,.6):0;
    this.enabled=enabled;this.pro=pro;this.mode=mode;this.bands=bands.clone();this.experimental64=experimental64;
    this.bassDb=clean(bassDb,0,6);this.preampDb=pro?clean(preampDb,-24,12):0;this.preset=knownPreset(preset)?preset:"custom";
  }
  static DspConfig graphic(boolean enabled,int count,double[] gains,double bass,double preamp,boolean experimental){
    if(count!=10&&count!=16&&count!=31&&count!=64)throw new IllegalArgumentException("Resolução de EQ não suportada.");
    return new DspConfig(enabled,true,"graphic",graphicBands(count,gains),bass,preamp,"custom",experimental,0,0);
  }
  static DspConfig parametric(boolean enabled,Band[] bands,double bass,double preamp,boolean experimental){
    return new DspConfig(enabled,true,"parametric",bands==null?new Band[0]:bands,bass,preamp,"custom",experimental,0,0);
  }
  private static Band[] graphicBands(int count,double[] gains){
    Band[] result=new Band[count];
    for(int i=0;i<count;i++)result[i]=new Band("peak",graphicFrequency(count,i),clean(gains!=null&&i<gains.length?gains[i]:0,-12,12),graphicQ(count),true);
    return result;
  }
  static double graphicFrequency(int count,int index){return count==10?HZ[index]:count==31?THIRD_OCTAVE[index]:20*Math.pow(1000,index/(count-1.0));}
  static double graphicQ(int count){return count==10?1.4:1/(2*Math.sinh(Math.log(1000)/(2*(count-1))));}
  static int frequency(int index){return HZ[index];} // Version 1 compatibility.
  int size(){return bands.length;}
  Band band(int index){return bands[index];}
  double gain(int index){return bands[index].gain;}
  double[] gains(){double[] result=new double[bands.length];for(int i=0;i<result.length;i++)result[i]=gain(i);return result;}
  DspConfig withEnabled(boolean enabled){return new DspConfig(enabled,pro,mode,bands,bassDb,preampDb,preset,experimental64,reverb,crossfeed);}
  DspConfig withEffects(double reverb,double crossfeed){return new DspConfig(enabled,pro,mode,bands,bassDb,preampDb,preset,experimental64,reverb,crossfeed);}
  static double clean(double value,double min,double max){return Double.isFinite(value)?Math.max(min,Math.min(max,value)):Math.max(min,Math.min(max,0));}
  static boolean knownPreset(String name){return "flat".equals(name)||"warm".equals(name)||"voice".equals(name);}
  static DspConfig preset(String name,boolean enabled){
    double[] v="warm".equals(name)?new double[]{4,3,2,1,0,-1,-1,0,1,1}:"voice".equals(name)?new double[]{-3,-2,-1,0,2,3,3,1,0,-1}:new double[BAND_COUNT];
    return new DspConfig(enabled,v,0,knownPreset(name)?name:"flat");
  }
}
