package com.interbus.ondaplayer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject

internal class LibrarySelectionStore(private val context: Context) {
    private val prefs=context.getSharedPreferences("onda_library_selections",Context.MODE_PRIVATE)
    fun revision(): Long=prefs.getLong("revision",0)
    private fun nextRevision(): Long=maxOf(System.currentTimeMillis(),revision()+1)
    fun select(item: JSONObject) {
        val location=item.getJSONObject("location");ExplorerFolderAccess.validate(context,location)
        val list=JSONArray(prefs.getString("folders","[]"));val key=ExplorerRepository.key(location)
        if(list.objects().none { ExplorerRepository.key(it)==key })list.put(location)
        check(prefs.edit().putString("folders",list.toString()).putLong("revision",nextRevision()).commit())
    }
    fun locations(): List<JSONObject> = JSONArray(prefs.getString("folders","[]")).objects()
    fun remove(location: JSONObject) {
        val key=ExplorerRepository.key(location)
        check(prefs.edit().putString("folders",JSONArray(locations().filter { ExplorerRepository.key(it)!=key }).toString()).putLong("revision",nextRevision()).commit())
    }
    fun matcher(): (String,String)->Boolean { val selected=locations();return { volume,path-> selected.any {it.optString("kind")=="media"&&it.optString("volume")==volume&&path.startsWith(it.optString("path"))} } }
    fun accepts(volume: String,path: String): Boolean=locations().any { it.optString("kind")=="media"&&it.optString("volume")==volume&&path.startsWith(it.optString("path")) }
    companion object {
        @JvmStatic fun tree(descriptor: Uri): Uri=DocumentsContract.buildTreeDocumentUri(descriptor.authority,DocumentsContract.getTreeDocumentId(descriptor))
        @JvmStatic fun root(descriptor: Uri): String=if(descriptor.pathSegments.contains("document"))DocumentsContract.getDocumentId(descriptor) else DocumentsContract.getTreeDocumentId(descriptor)
        @JvmStatic fun descriptor(location: JSONObject): Uri=DocumentsContract.buildDocumentUriUsingTree(Uri.parse(location.getString("treeUri")),location.getString("documentId"))
    }
}
