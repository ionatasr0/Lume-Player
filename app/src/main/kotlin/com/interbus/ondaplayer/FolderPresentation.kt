package com.interbus.ondaplayer

import android.content.Context
import org.json.JSONObject

internal object FolderPresentation {
    @JvmStatic fun name(context: Context,item: JSONObject): String {
        val location=item.optJSONObject("location") ?: return item.optString("name","Pasta")
        return context.getSharedPreferences("onda_folder_labels",Context.MODE_PRIVATE).getString(ExplorerRepository.key(location),item.optString("name","Pasta")) ?: "Pasta"
    }
    @JvmStatic fun label(context: Context,item: JSONObject): JSONObject {
        if(item.has("location") && (item.optBoolean("directory") || !item.has("audio")))item.put("name",name(context,item))
        return item
    }
    fun rename(context: Context,item: JSONObject,value: String) {
        val clean=value.trim().filter { it>=' ' && it!='\u007f' }.take(80);require(clean.isNotEmpty())
        check(context.getSharedPreferences("onda_folder_labels",Context.MODE_PRIVATE).edit().putString(ExplorerRepository.key(item.getJSONObject("location")),clean).commit())
    }
}

/** SQLiteOpenHelper implements AutoCloseable only on newer Android runtimes. */
internal fun <T> withExplorerRepository(context: Context,block: (ExplorerRepository)->T): T {
    val repository=ExplorerRepository(context)
    return try{block(repository)}finally{repository.close()}
}
