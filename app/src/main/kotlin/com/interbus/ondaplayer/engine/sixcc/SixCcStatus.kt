package com.interbus.ondaplayer.engine.sixcc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object SixCcStatus {
    @Volatile internal var nativeLoaded=false
    private val state=MutableStateFlow("AAudio aguardando reprodução · DSP desativado")
    val description:StateFlow<String> = state
    internal fun report(s:LongArray) {
        state.value="AAudio ${s[0]} Hz · ${s[1]} canais · ${if(s[2]==2L) "float 32" else "PCM 16"} · ${if(s[3]==0L) "EXCLUSIVE" else "SHARED"}\n"+
            "Burst ${s[5]} · buffer ${s[6]} · xruns ${s[7]} · faltas PCM ${s[8]}\n"+
            "Pico ${s[11]/1000000.0} · anomalias ${s[10]} · saídas ${s[12]} (máx. ${s[13]}) · erro ${s[15]}"
    }
    internal fun closed(){state.value="AAudio encerrado · nenhuma saída ativa · DSP desativado"}
}
