package com.interbus.ondaplayer.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object AudioHeaders {
    private fun ByteArray.le() = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    private fun ByteBuffer.u16() = short.toInt() and 65535
    private fun ByteBuffer.u32() = int.toLong() and 0xffffffffL
    private fun ByteBuffer.text(n: Int, encoding: java.nio.charset.Charset = Charsets.UTF_16LE): String? {
        require(n in 0..remaining())
        return String(ByteArray(n).also { get(it) }, encoding).trimEnd('\u0000').trim().ifBlank { null }
    }
    fun read(size: Long, fetch: (Long,Int) -> ByteArray): WmaMeta? = runCatching {
        fun block(offset: Long, length: Int): ByteBuffer {
            require(offset in 0..size && length in 0..1048576 && length <= size-offset)
            val bytes = fetch(offset, length)
            require(bytes.size == length)
            return bytes.le()
        }
        val start = block(0, 30)
        val tags = mutableMapOf<String,String>()
        var duration = 0L
        var lossless = false
        var sampleRate = 0
        var channels = 0
        var bits = 0
        val magic = start.u32()
        if (magic == 0x75b22630L) {
            val end = start.getLong(16)
            require(end in 30..size && end <= 64L*1024*1024)
            var pos = 30L
            repeat(start.getInt(24).also { require(it in 1..4096) }) {
                val header = block(pos,24)
                val length = header.getLong(16)
                require(length in 24..(end-pos))
                val id = header.u32()
                val body = pos + 24
                pos += length
                when (id) {
                    0x8cabdca1L -> if (length>=88) {
                        val file = block(body,64)
                        duration = file.getLong(40)/10000 - file.getLong(56)
                    }
                    0xb7dc0791L -> if (length>=80) {
                        val stream = block(body,56)
                        if (stream.u32()==0xf8699e40L) {
                            lossless = stream.getShort(54).toInt()==0x163
                            if (length >= 94) {
                                val fmt = block(body+54,16)
                                channels = fmt.getShort(2).toInt()
                                sampleRate = fmt.getInt(4)
                                if (lossless) bits = fmt.getShort(14).toInt()
                            }
                        }
                    }
                    0x75b22633L, 0xd2d0a440L -> if (length <= 1048600) {
                        runCatching {
                            val data = block(body,length.toInt()-24)
                            if (id==0x75b22633L) {
                                val lengths = IntArray(5) { data.u16() }
                                data.text(lengths[0])?.let { tags["title"]=it }
                                data.text(lengths[1])?.let { tags["artist"]=it }
                            } else {
                                repeat(data.u16()) {
                                    val name = data.text(data.u16())?.lowercase()
                                    val type = data.u16()
                                    val len = data.u16()
                                    if (type==0 && name in setOf("wm/albumtitle","wm/albumartist","title","author")) {
                                        data.text(len)?.let { tags[name!!]=it }
                                    } else data.position(data.position()+len)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val offset = if (magic and 0xffffffL == 0x334449L) {
                var n=0L
                for (i in 6..9) n=n*128+(start.get(i).toInt() and 127)
                n+10+if (start.get(5).toInt() and 16 != 0) 10 else 0
            } else 0L
            val mac = block(offset,32)
            require(mac.u32()==0x2043414dL)
            val version = mac.u16()
            val rate: Long
            val count: Long
            val normal: Long
            val last: Long
            if (version >= 3980) {
                val info = block(offset+(mac.getInt(8).toLong() and 0xffffffffL),24)
                info.position(4)
                normal=info.u32()
                last=info.u32()
                count=info.u32()
                bits=info.u16()
                channels=info.u16()
                rate=info.getInt(20).toLong()
            } else {
                require(version>=3930)
                val level=mac.u16()
                val flags=mac.u16()
                channels=mac.u16()
                bits=when { (flags and 1)!=0 -> 8; (flags and 8)!=0 -> 24; else -> 16 }
                mac.position(12)
                rate=mac.u32()
                mac.position(24)
                count=mac.u32()
                last=mac.u32()
                normal=if(version>=3950) 294912L else if(version>=3900 || level==4000) 73728L else 9216L
            }
            require(count in 1..16777216L && normal in 1..16777216L && last in 1..normal && rate in 1..768000L)
            sampleRate = rate.toInt()
            duration=((count-1)*normal+last)*1000/rate
            runCatching {
                val end = if(size>=128 && block(size-128,3).text(3,Charsets.US_ASCII)=="TAG") size-128 else size
                val footer = block(end-32,32)
                require(footer.text(8,Charsets.US_ASCII)=="APETAGEX")
                val len = footer.getInt(12)
                require(len in 32..1048576)
                val data=block(end-len,len-32)
                repeat(footer.getInt(16).also { require(it in 0..4096) }) {
                    val bytes=data.int
                    val flags=data.int
                    val key=StringBuilder()
                    while(true) {
                        val ch=data.get().toInt()
                        if(ch==0) break
                        require(key.length<256)
                        key.append(ch.toChar())
                    }
                    val k=key.toString().lowercase()
                    require(bytes in 0..data.remaining())
                    if(k in setOf("artist","album","title") && flags and 6 == 0)
                        data.text(bytes,Charsets.UTF_8)?.let { tags[k]=it }
                    else data.position(data.position()+bytes)
                }
            }
        }
        require(duration>0)
        WmaMeta(duration,tags["title"],tags["artist"] ?: tags["author"] ?: tags["wm/albumartist"],
            tags["album"] ?: tags["wm/albumtitle"],lossless,sampleRate,channels,bits)
    }.getOrNull()
}
