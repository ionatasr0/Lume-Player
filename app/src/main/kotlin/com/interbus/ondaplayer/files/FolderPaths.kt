package com.interbus.ondaplayer.files

/** Paths from ExternalStorageProvider document ids, never raw prefix comparisons. */
internal object FolderPaths {
    fun validName(name: String): Boolean = name.isNotBlank() && name == name.trim() && name !in listOf(".","..") && name.none { it == '/' || it == '\\' || it == '\u0000' }
    fun contains(parent: String, child: String): Boolean = child == parent || child.startsWith(parent.trimEnd('/') + "/")
    fun movedPath(oldRoot: String, newRoot: String, path: String): String {
        require(contains(oldRoot,path)) { "Arquivo fora da pasta selecionada" }
        return newRoot.trimEnd('/') + path.removePrefix(oldRoot.trimEnd('/'))
    }
    fun documentPath(id: String): String {
        val volume=id.substringBefore(':'); val relative=id.substringAfter(':',"").trim('/')
        require(volume.isNotBlank() && relative.split('/').none { it in listOf(".","..") }) { "Pasta inválida" }
        val root=if(volume.equals("primary",true)) "/storage/emulated/0" else "/storage/$volume"
        return if(relative.isEmpty()) root else "$root/$relative"
    }
    fun display(path: String): String = path.removePrefix("/storage/emulated/0").ifEmpty { "/" }
}
