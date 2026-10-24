package com.interbus.ondaplayer;

/**
 * 0.14.2.3 — Normalização de volume (regras puras, sem Android; testadas no JVM).
 *
 * Com ReplayGain no arquivo (REPLAYGAIN_TRACK_GAIN), usa o ganho exato dele.
 * Sem tag, mede a energia (RMS) do áudio que está tocando e aproxima cada música de um mesmo nível,
 * devagar o bastante para não "bombear": desce rápido (música alta) e sobe devagar (música baixa).
 * Silêncio não conta. Um limitador suave impede que o ganho estoure o sinal.
 */
final class OndaLoudnessOriginal {
  static final double TARGET_DB=-16;   // nível médio (RMS dBFS) de referência
  static final double MAX_BOOST_DB=8, MAX_CUT_DB=-12;
  static final double GATE_DB=-50;     // abaixo disso é silêncio/fade: não mede
  static final double RISE_DB_PER_S=2.5, FALL_DB_PER_S=8;
  private boolean enabled=true;
  private double ema=-1,voiced,gainDb;
  private Double fixedDb;
  // 0.200: "Forçar volume" — ganho extra de 1× a 3× (100% a 300%). Acima de 100% pode distorcer.
  static final float MAX_BOOST=3f;
  private float boost=1f;
  synchronized void setBoost(float value){boost=clampBoost(value);}
  synchronized float boost(){return boost;}
  static float clampBoost(float value){return Float.isNaN(value)?1f:Math.max(1f,Math.min(MAX_BOOST,Math.round(value*100)/100f));}

  synchronized void setEnabled(boolean value){enabled=value;}
  synchronized boolean enabled(){return enabled;}
  /** Nova faixa: recomeça a medição; mantém o ganho atual como ponto de partida (sem salto). */
  synchronized void reset(){ema=-1;voiced=0;fixedDb=null;}
  /** Ganho de ReplayGain da faixa (dB) ou null para medir. */
  synchronized void setFixedGain(Double db){fixedDb=db==null?null:clamp(db,MAX_CUT_DB,MAX_BOOST_DB);}
  synchronized double gainDb(){return gainDb;}

  /** Recebe a energia média (média dos quadrados, 0..1) de um bloco de `seconds` e devolve o ganho linear do fim do bloco. */
  synchronized float update(double meanSquare,double seconds){
    double desired;
    if(!enabled)desired=0;
    else if(fixedDb!=null)desired=fixedDb;
    else{
      double levelDb=10*Math.log10(Math.max(meanSquare,1e-12));
      if(levelDb>GATE_DB){
        // Primeiros segundos com som: média rápida; depois, média longa (o nível da música, não do compasso).
        double tau=voiced<2?.6:4;double alpha=1-Math.exp(-seconds/tau);
        ema=ema<0?meanSquare:ema+(meanSquare-ema)*alpha;voiced+=seconds;
      }
      desired=ema<0?gainDb:clamp(TARGET_DB-10*Math.log10(Math.max(ema,1e-12)),MAX_CUT_DB,MAX_BOOST_DB);
    }
    double step=(desired>gainDb?RISE_DB_PER_S:FALL_DB_PER_S)*seconds;
    gainDb=desired>gainDb?Math.min(desired,gainDb+step):Math.max(desired,gainDb-step);
    return (float)Math.pow(10,gainDb/20)*boost;
  }

  /** Limitador suave: transparente até 0,89 (−1 dBFS), depois curva até no máximo 1,0. */
  static float softLimit(float x){
    float a=Math.abs(x);if(a<=.89f)return x;
    float y=.89f+.11f*(float)Math.tanh((a-.89f)/.11f);
    return Math.copySign(Math.min(y,1f),x);
  }
  /** "−6.52 dB", "+1,2 dB", "-3" → dB; inválido → null. */
  static Double parseReplayGain(String value){
    if(value==null)return null;
    java.util.regex.Matcher m=java.util.regex.Pattern.compile("^\\s*([+-]?\\d+(?:[.,]\\d+)?)\\s*(?:dB)?\\s*$",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(value);
    if(!m.matches())return null;
    double db=Double.parseDouble(m.group(1).replace(',','.'));
    return Double.isFinite(db)&&Math.abs(db)<=30?db:null;
  }
  private static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
}
