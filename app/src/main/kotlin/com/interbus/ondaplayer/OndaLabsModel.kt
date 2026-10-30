package com.interbus.ondaplayer

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*

/*
 * Onda Labs em Kotlin — o mesmo modelo que a WebView usava (audio-lab-pro-config.js, android-labs-audio.js),
 * para a tela nativa falar com o mesmo DspConfigStore/PlaybackService sem mudar nada no áudio.
 */

internal data class LabFilter(val type:String="peak",val frequency:Double=1000.0,val gain:Double=0.0,val q:Double=1.0,val enabled:Boolean=true){
    fun json():JSONObject=JSONObject().put("type",type).put("frequency",frequency).put("gain",gain).put("q",q).put("enabled",enabled)
}

/** Lab (10 bandas, pro=false) ou Pro (gráfico 10/16/31/64 ou paramétrico). Valores sempre dentro dos limites do DspConfig. */
internal data class LabConfig(
    val enabled:Boolean=false,val pro:Boolean=false,val mode:String="graphic",val bandCount:Int=10,
    val gains:List<Double> = List(10){0.0},val filters:List<LabFilter> = emptyList(),val bassDb:Double=0.0,val preampDb:Double=0.0,
    val experimental64:Boolean=false,val preset:String="custom",val reverb:Double=0.0,val crossfeed:Double=0.0
){
    val parametric get()=pro&&mode=="parametric"
    /** O que a WebView mandava em {action:'audioLab',settings}. */
    fun json():JSONObject{
        val out=JSONObject().put("enabled",enabled).put("gains",JSONArray(gains)).put("bassDb",bassDb)
        if(!pro)return out.put("pro",false).put("preset",preset)
        return out.put("version",3).put("pro",true).put("mode",mode).put("bandCount",bandCount).put("filters",JSONArray(filters.map{it.json()}))
            .put("preampDb",preampDb).put("experimental64",experimental64).put("preset","custom")
            .put("effects",JSONObject().put("reverb",reverb).put("crossfeed",crossfeed))
    }
    /** Pontos editáveis da curva: bandas do gráfico ou filtros do paramétrico. */
    fun handles():List<LabFilter> =if(parametric)filters else gains.mapIndexed{i,g->LabFilter("peak",LabMath.graphicFrequency(bandCount,i),g,LabMath.graphicQ(bandCount),true)}
    fun withHandle(index:Int,gain:Double,frequency:Double?=null):LabConfig=if(parametric){
        if(index !in filters.indices)this else copy(filters=filters.toMutableList().also{val f=it[index];it[index]=f.copy(gain=LabMath.clamp(gain,-24.0,24.0),frequency=frequency?.let{v->LabMath.clamp(v,20.0,20000.0)}?:f.frequency)})
    }else if(index !in gains.indices)this else copy(gains=gains.toMutableList().also{it[index]=LabMath.clamp(gain,-12.0,12.0)},preset="custom")
    /** Gráfico → paramétrico mantém a curva; voltar ao gráfico ou trocar a resolução começa neutro (como antes). */
    fun asParametric()=copy(mode="parametric",filters=gains.mapIndexed{i,g->LabFilter("peak",LabMath.graphicFrequency(bandCount,i),g,LabMath.graphicQ(bandCount),true)})
    fun asGraphic(count:Int)=copy(mode="graphic",bandCount=count,gains=List(count){0.0})

    companion object{
        val COUNTS=listOf(10,16,31,64)
        private fun d(o:JSONObject?,key:String,min:Double,max:Double,fallback:Double=0.0)=LabMath.clamp(o?.optDouble(key,fallback)?:fallback,min,max,fallback)
        /** Equalizador básico (10 bandas) a partir do retrato do serviço. */
        fun basic(s:JSONObject?):LabConfig{
            val g=s?.optJSONArray("gains")
            val gains=List(10){i->if(s?.optBoolean("pro")==true)0.0 else LabMath.clamp(g?.optDouble(i,0.0)?:0.0,-12.0,12.0)}
            return LabConfig(enabled=s?.optBoolean("enabled")==true&&s.optBoolean("pro")!=true,gains=gains,bassDb=if(s?.optBoolean("pro")==true)0.0 else d(s,"bassDb",0.0,6.0),preset=s?.optString("preset","custom")?:"custom")
        }
        /** Igual a proConfig() da WebView: sem Pro ativo, começa com 16 bandas neutras. */
        fun pro(s:JSONObject?):LabConfig{
            val pro=s?.optBoolean("pro")==true
            val count=if(pro)s!!.optInt("bandCount",16).takeIf{it in COUNTS}?:16 else 16
            val g=if(pro)s!!.optJSONArray("gains") else null
            val list=if(pro)s!!.optJSONArray("filters") else null
            val filters=list?.let{a->(0 until minOf(64,a.length())).mapNotNull{a.optJSONObject(it)}.map{b->LabFilter(
                b.optString("type").takeIf{it in listOf("peak","lowShelf","highShelf")}?:"peak",d(b,"frequency",20.0,20000.0,1000.0),d(b,"gain",-24.0,24.0),d(b,"q",.2,10.0,1.0),b.optBoolean("enabled",true))}}.orEmpty()
            val fx=if(pro)s!!.optJSONObject("effects") else null
            return LabConfig(enabled=pro&&s!!.optBoolean("enabled"),pro=true,mode=if(pro&&s!!.optString("mode")=="parametric")"parametric" else "graphic",bandCount=count,
                gains=List(count){i->LabMath.clamp(g?.optDouble(i,0.0)?:0.0,-12.0,12.0)},filters=filters,bassDb=if(pro)d(s,"bassDb",0.0,6.0) else 0.0,preampDb=if(pro)d(s,"preampDb",-24.0,12.0) else 0.0,
                experimental64=pro&&s!!.optBoolean("experimental64"),reverb=d(fx,"reverb",0.0,.5),crossfeed=d(fx,"crossfeed",0.0,.6))
        }
        /** Perfis do equalizador básico (os mesmos da WebView). */
        val PROFILES=listOf(
            Triple("flat","Neutro",List(10){0.0}),
            Triple("warm","Graves suaves",listOf(4.0,3.0,2.0,1.0,0.0,-1.0,-1.0,0.0,1.0,1.0)),
            Triple("voice","Voz",listOf(-3.0,-2.0,-1.0,0.0,2.0,3.0,3.0,1.0,0.0,-1.0)))
    }
}

internal object LabMath{
    private val BASIC=listOf(31.0,63.0,125.0,250.0,500.0,1000.0,2000.0,4000.0,8000.0,16000.0)
    private val THIRDS=listOf(20.0,25.0,31.5,40.0,50.0,63.0,80.0,100.0,125.0,160.0,200.0,250.0,315.0,400.0,500.0,630.0,800.0,1000.0,1250.0,1600.0,2000.0,2500.0,3150.0,4000.0,5000.0,6300.0,8000.0,10000.0,12500.0,16000.0,20000.0)
    fun clamp(v:Double,min:Double,max:Double,fallback:Double=0.0)=if(v.isFinite())v.coerceIn(min,max) else fallback.coerceIn(min,max)
    fun graphicFrequency(count:Int,i:Int)=when(count){10->BASIC[i];31->THIRDS[i];else->20*1000.0.pow(i/(count-1.0))}
    fun graphicQ(count:Int)=if(count==10)1.4 else 1/(2*sinh(ln(1000.0)/(2*(count-1))))
    fun top(rate:Int)=min(20000.0,.45*(if(rate>0)rate else 48000))
    /** Magnitude (dB) das mesmas seções RBJ do banco nativo, só para desenhar. Pré-amplificação fora. */
    fun response(c:LabConfig,rate:Int=48000,points:Int=96):List<Double>{
        val r=(if(rate>0)rate else 48000).toDouble();val sections=mutableListOf<DoubleArray>()
        fun peak(f:Double,g:Double,q:Double):DoubleArray{val w=2*PI*f/r;val a=10.0.pow(g/40);val cs=cos(w);val al=sin(w)/(2*q);return doubleArrayOf(1+al*a,-2*cs,1-al*a,1+al/a,-2*cs,1-al/a)}
        fun shelf(f:Double,g:Double,q:Double,high:Boolean):DoubleArray{val a=10.0.pow(g/40);val w=2*PI*f/r;val cs=cos(w);val rr=sqrt(a)*sin(w)/q
            return if(high)doubleArrayOf(a*((a+1)+(a-1)*cs+rr),-2*a*((a-1)+(a+1)*cs),a*((a+1)+(a-1)*cs-rr),(a+1)-(a-1)*cs+rr,2*((a-1)-(a+1)*cs),(a+1)-(a-1)*cs-rr)
            else doubleArrayOf(a*((a+1)-(a-1)*cs+rr),2*a*((a-1)-(a+1)*cs),a*((a+1)-(a-1)*cs-rr),(a+1)+(a-1)*cs+rr,-2*((a-1)+(a+1)*cs),(a+1)+(a-1)*cs-rr)}
        for(b in c.handles()){if(!b.enabled||b.gain==0.0||b.frequency>.45*r)continue;sections.add(if(b.type=="peak")peak(b.frequency,b.gain,b.q) else shelf(b.frequency,b.gain,b.q,b.type=="highShelf"))}
        if(c.bassDb>0){val a=10.0.pow(c.bassDb/40);val w=2*PI*min(100.0,.2*r)/r;val cs=cos(w);val al=sin(w)/2*sqrt((a+1/a)*(1/.7-1)+2);val rr=2*sqrt(a)*al
            sections.add(doubleArrayOf(a*((a+1)-(a-1)*cs+rr),2*a*((a-1)-(a+1)*cs),a*((a+1)-(a-1)*cs-rr),(a+1)+(a-1)*cs+rr,-2*((a-1)+(a+1)*cs),(a+1)+(a-1)*cs-rr))}
        val top=top(r.toInt())
        return List(points){k->
            val f=20*(top/20).pow(k/(points-1.0));val w=2*PI*f/r;val c1=cos(w);val s1=sin(w);val c2=cos(2*w);val s2=sin(2*w);var db=0.0
            for(s in sections){val nr=s[0]+s[1]*c1+s[2]*c2;val ni=s[1]*s1+s[2]*s2;val dr=s[3]+s[4]*c1+s[5]*c2;val di=s[4]*s1+s[5]*s2;db+=10*log10((nr*nr+ni*ni)/(dr*dr+di*di))}
            db
        }
    }
    /** Eixo curto que nunca quebra: 32, 126, 1,3k, 12,5k. */
    fun shortHz(f:Double)=if(f<1000)f.roundToInt().toString() else ((f/100).roundToInt()/10.0).let{if(it==floor(it))it.toInt().toString() else it.toString().replace('.',',')}+"k"
    fun signed(v:Double):String{val r=(v*10).roundToInt()/10.0;val body=(if(r==floor(r))abs(r).toInt().toString() else abs(r).toString().replace('.',','));return (if(r>0)"+" else if(r<0)"−" else "")+body}
    /** Velocidade 0,50×–2,00× em passos de 0,01. */
    fun speed(v:Double)=if(v.isFinite())(v.coerceIn(.5,2.0)*100).roundToInt()/100.0 else 1.0
    fun speedLabel(v:Double)=String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f×",speed(v))
    val SPEEDS=listOf(.8 to "Slowed",.9 to "Slowed leve",1.0 to "Normal",1.25 to "Speed Up",1.5 to "Speed Up+")
    /** FFT radix-2 do PCM intercalado (estéreo), média de potência dos canais, em dBFS. */
    fun spectrum(samples:ShortArray):DoubleArray{
        val n=samples.size/2;require(n>=2&&(n and (n-1))==0)
        val power=DoubleArray(n/2+1);var windowSum=0.0
        for(channel in 0..1){
            val re=DoubleArray(n);val im=DoubleArray(n)
            for(i in 0 until n){val w=.5-.5*cos(2*PI*i/(n-1));re[i]=samples[2*i+channel]/32768.0*w;if(channel==0)windowSum+=w}
            var j=0
            for(i in 1 until n){var bit=n shr 1;while((j and bit)!=0){j=j xor bit;bit=bit shr 1};j=j xor bit;if(i<j){val t=re[i];re[i]=re[j];re[j]=t}}
            var length=2
            while(length<=n){val angle=-2*PI/length;val cr=cos(angle);val ci=sin(angle)
                var start=0
                while(start<n){var wr=1.0;var wi=0.0
                    for(k in 0 until length/2){val a=start+k;val b=a+length/2;val tr=wr*re[b]-wi*im[b];val ti=wr*im[b]+wi*re[b];re[b]=re[a]-tr;im[b]=im[a]-ti;re[a]+=tr;im[a]+=ti;val t=wr*cr-wi*ci;wi=wr*ci+wi*cr;wr=t}
                    start+=length}
                length*=2}
            for(i in power.indices){val scale=(if(i==0||i==n/2)1.0 else 2.0)/windowSum;power[i]+=(re[i]*re[i]+im[i]*im[i])*scale*scale/2}
        }
        return DoubleArray(power.size){max(-120.0,10*log10(max(1e-12,power[it])))}
    }
}
