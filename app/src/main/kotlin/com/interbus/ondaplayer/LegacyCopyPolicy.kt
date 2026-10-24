package com.interbus.ondaplayer

/** Quando uma cópia antiga pode ser aposentada (o original ligado e conferido). Migrado de Java (Objetivo 2). */
internal object LegacyCopyPolicy {
    @JvmStatic fun retire(linked: Boolean, committed: Boolean, readable: Boolean, inUse: Boolean, actualSize: Long, actualModified: Long, verifiedSize: Long, verifiedModified: Long): Boolean =
        linked && committed && readable && !inUse && verifiedSize >= 0 && verifiedModified >= 0 && actualSize == verifiedSize && actualModified == verifiedModified
}
