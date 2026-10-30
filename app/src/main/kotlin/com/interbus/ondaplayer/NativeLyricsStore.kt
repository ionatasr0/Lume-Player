package com.interbus.ondaplayer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/** Native lyric discovery/import/persistence. The old Java adapter remains as a rollback reference. */
internal class NativeLyricsStore(context:Context,private val listener:(JSONObject)->Unit):AutoCloseable {
    private val context=context.applicationContext
    private val repository=LyricsRepository(this.context)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val userIo=Mutex()
    private var reading:Job?=null
    @Volatile private var generation=0L
    private fun file(id:String):AtomicFile {
        require(MainActivity.validId(id))
        return AtomicFile(File(File(context.filesDir,"lyrics"),"$id.json"))
    }
    private fun emit(request:String,id:String,type:String,data:JSONObject=JSONObject()) {
        listener(data.put("requestId",request).put("id",id).put("type",type))
    }
    private fun readUser(id:String):JSONObject=try {
        file(id).openRead().use{JSONObject(String(LyricsMetadata.limitedText(it),Charsets.UTF_8))}
    }catch(_:Exception){JSONObject()}
    fun read(request:String,id:String,force:Boolean=false) {
        val mine=++generation;reading?.cancel()
        reading=repository.read(id,force){value->scope.launch{
            val user=userIo.withLock{readUser(id)}
            if(mine==generation)emit(request,id,"done",value.put("user",user))
        }}
    }
    private fun saveNow(id:String,text:String,name:String) {
        require(text.length<=128000&&!text.contains('\u0000'))
        val data=JSONObject().put("text",LyricsMetadata.clean(text)).put("name",name.take(160)).toString().toByteArray(Charsets.UTF_8)
        require(data.size<=LyricsMetadata.MAX_TEXT)
        val target=file(id);target.baseFile.parentFile!!.let{check(it.isDirectory||it.mkdirs())}
        val stream=target.startWrite()
        try{stream.write(data);target.finishWrite(stream)}catch(e:Exception){target.failWrite(stream);throw e}
    }
    fun save(request:String,id:String,text:String,name:String) {scope.launch{
        try{val user=userIo.withLock{saveNow(id,text,name);readUser(id)};emit(request,id,"saved",JSONObject().put("user",user))}
        catch(e:CancellationException){throw e}
        catch(_:Exception){emit(request,id,"error",JSONObject().put("message","Não foi possível guardar a letra. Use um texto de até 128 mil caracteres e tente novamente."))}
    }}
    fun selected(request:String,id:String,uri:Uri) {scope.launch{
        try{
            require(uri.scheme=="content")
            var name="Letra adicionada"
            context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{cursor->
                if(cursor.moveToFirst()){
                    if(!cursor.isNull(0))name=cursor.getString(0).orEmpty().ifBlank{name}
                    require(cursor.isNull(1)||cursor.getLong(1)<=LyricsMetadata.MAX_TEXT)
                }
            }
            // O seletor mostra todos os arquivos (o Android não tem tipo padrão para .lrc) e vários gerenciadores entregam
            // o nome sem extensão. Por isso vale o conteúdo: texto de letra é aceito; áudio, imagem ou outro binário não.
            val text=context.contentResolver.openInputStream(uri)?.use{LocalLyricsText.decode(LyricsMetadata.limitedText(it))}?:error("Arquivo indisponível")
            require(LyricsFileCheck.looksLikeText(text))
            val user=userIo.withLock{saveNow(id,text,name);readUser(id)}
            emit(request,id,"saved",JSONObject().put("user",user))
        }catch(e:CancellationException){throw e}
        catch(_:Exception){emit(request,id,"error",JSONObject().put("message","Não foi possível ler a letra. Escolha um arquivo .lrc ou .txt de até 512 KB, com até 128 mil caracteres."))}
    }}
    override fun close(){generation++;reading?.cancel();repository.close();scope.cancel()}
}
