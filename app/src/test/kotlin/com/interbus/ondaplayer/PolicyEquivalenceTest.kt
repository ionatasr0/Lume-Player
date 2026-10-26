package com.interbus.ondaplayer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Random

/**
 * Objetivo 2 — as regras migradas para Kotlin respondem igual à versão Java original (oráculos *Original,
 * congelados em app/src/test/java) para entradas aleatórias e de borda. Tudo na JVM, sem Android.
 */
class PolicyEquivalenceTest {
    @Test fun musicScanPolicy() {
        val paths = listOf<String?>(null, "", "Music/Álbum/a.flac", "Download/a.mp3", "Music/../x", "Android/media/a.opus", "Music/.hidden/a.flac", "primary:Music", "Music/Telegram/a.mp3", "Music/a.flac.part", "Music/", "faixa.FLAC", "Music/a\\b.mp3")
        val generated = (0..1000).map { "${listOf("Music", "Download", "Música", "Recordings")[it % 4]}/${listOf("Álbum", ".hidden", "WhatsApp Audio", "Forró")[it % 4]}/$it.${listOf("flac", "mp3", "part")[it % 3]}" }
        for (p in paths + generated) {
            assertEquals(MusicScanPolicyOriginal.allowedPath(p), MusicScanPolicy.allowedPath(p))
            assertEquals(MusicScanPolicyOriginal.devicePath(p), MusicScanPolicy.devicePath(p))
            assertEquals(MusicScanPolicyOriginal.documentPath(p), MusicScanPolicy.documentPath(p))
            for (scope in listOf(false, true)) {
                assertEquals(MusicScanPolicyOriginal.allowed(p, scope), MusicScanPolicy.allowed(p, scope))
                assertEquals(MusicScanPolicyOriginal.relativePath(p, listOf("/storage/sd", "/storage/emulated/0"), scope), MusicScanPolicy.relativePath(p, listOf("/storage/sd", "/storage/emulated/0"), scope))
                for (mime in listOf<String?>(null, "audio/flac", "audio/mpeg", "video/mp4")) assertEquals(MusicScanPolicyOriginal.audio(p, mime, scope), MusicScanPolicy.audio(p, mime, scope))
            }
            for (tree in listOf<String?>(null, "primary:Music", "sd:Download")) assertEquals(MusicScanPolicyOriginal.withinTree(tree, p), MusicScanPolicy.withinTree(tree, p))
        }
    }
    private val random = Random(2026)
    private val longs = longArrayOf(Long.MIN_VALUE, -1, 0, 1, 499, 500, 501, 2999, 3000, 3001, 12_000, 15_000, 240_000, 1L shl 40, Long.MAX_VALUE)
    private fun anyLong(): Long = if (random.nextInt(4) == 0) longs[random.nextInt(longs.size)] else random.nextInt(600_000).toLong() - 10_000
    private fun anyInt(): Int = if (random.nextInt(5) == 0) intArrayOf(Int.MIN_VALUE, -1, 0, 1, 119, 120, Int.MAX_VALUE)[random.nextInt(7)] else random.nextInt(2000) - 100
    private fun bits(a: Float, b: Float, what: String) = assertEquals(what, java.lang.Float.floatToIntBits(a), java.lang.Float.floatToIntBits(b))

    @Test fun equalizerCurve() {
        assertArrayEquals(EqualizerCurveOriginal.FREQUENCIES, EqualizerCurve.FREQUENCIES)
        val specials = doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -12.0, 12.0, -12.0001, 12.0001, 0.0, -0.0)
        repeat(3000) {
            val v = if (it < specials.size) specials[it] else random.nextGaussian() * 20
            bits(EqualizerCurveOriginal.clean(v), EqualizerCurve.clean(v), "clean $v")
            val gains = FloatArray(10) { (random.nextGaussian() * 10).toFloat() }
            bits(EqualizerCurveOriginal.headroom(gains), EqualizerCurve.headroom(gains), "headroom")
            val f = if (random.nextBoolean()) random.nextFloat() * 30000 else EqualizerCurve.FREQUENCIES[random.nextInt(10)].toFloat()
            bits(EqualizerCurveOriginal.at(gains, f), EqualizerCurve.at(gains, f), "at $f")
            bits(EqualizerCurveOriginal.linear(v.toFloat()), EqualizerCurve.linear(v.toFloat()), "linear $v")
        }
        for (band in 0..9) bits(EqualizerCurveOriginal.cutoff(band), EqualizerCurve.cutoff(band), "cutoff $band")
    }

    @Test fun fadePolicy() {
        assertEquals(FadePolicyOriginal.MIN_MS, FadePolicy.MIN_MS); assertEquals(FadePolicyOriginal.MAX_MS, FadePolicy.MAX_MS); assertEquals(FadePolicyOriginal.DEFAULT_MS, FadePolicy.DEFAULT_MS)
        repeat(5000) {
            val ms = anyLong(); assertEquals(FadePolicyOriginal.clamp(ms), FadePolicy.clamp(ms))
            val x = if (it % 50 == 0) Float.NaN else random.nextFloat() * 3 - 1
            bits(FadePolicyOriginal.curve(x), FadePolicy.curve(x), "curve $x")
            val p = anyLong(); val d = anyLong(); val fade = anyInt()
            bits(FadePolicyOriginal.gain(p, d, fade), FadePolicy.gain(p, d, fade), "gain $p $d $fade")
        }
    }

    @Test fun listenPolicy() {
        repeat(5000) {
            val playing = random.nextBoolean(); val a = anyLong(); val b = anyLong()
            assertEquals(ListenPolicyOriginal.heardDelta(playing, a, b), ListenPolicy.heardDelta(playing, a, b))
            assertEquals(ListenPolicyOriginal.validPlay(a, b), ListenPolicy.validPlay(a, b))
            assertEquals(ListenPolicyOriginal.shouldFlush(a), ListenPolicy.shouldFlush(a))
            val y = anyInt(); val m = anyInt(); val d = anyInt()
            assertEquals(ListenPolicyOriginal.dayKey(y, m, d), ListenPolicy.dayKey(y, m, d))
        }
    }

    @Test fun widgetPlaybackPolicy() {
        val requests = arrayOf(null, "", "toggle", "next", "previous", "open", "TOGGLE", "play")
        repeat(5000) {
            val force = random.nextBoolean(); val a = anyLong(); val b = anyLong()
            assertEquals(WidgetPlaybackPolicyOriginal.updateDue(force, a, b), WidgetPlaybackPolicy.updateDue(force, a, b))
            val r = requests[random.nextInt(requests.size)]; val p = random.nextBoolean(); val buf = random.nextBoolean(); val av = random.nextBoolean()
            assertEquals(WidgetPlaybackPolicyOriginal.action(r, p, buf, av), WidgetPlaybackPolicy.action(r, p, buf, av))
            assertEquals(WidgetPlaybackPolicyOriginal.progress(a, b), WidgetPlaybackPolicy.progress(a, b))
            assertEquals(WidgetPlaybackPolicyOriginal.resumePosition(a, b), WidgetPlaybackPolicy.resumePosition(a, b))
            val h = anyInt(); assertEquals(WidgetPlaybackPolicyOriginal.compact(force, h), WidgetPlaybackPolicy.compact(force, h))
        }
    }

    @Test fun vaultPolicy() {
        val hashes = arrayOf(null, "", "0".repeat(64), "a".repeat(64), "A".repeat(64), "g".repeat(64), "0".repeat(63), "0".repeat(65))
        for (h in hashes) {
            val original = try { VaultPolicyOriginal.blobName(h) } catch (e: IllegalArgumentException) { "IAE:" + e.message }
            val kotlin = try { VaultPolicy.blobName(h) } catch (e: IllegalArgumentException) { "IAE:" + e.message }
            assertEquals(original, kotlin)
            assertEquals(VaultPolicyOriginal.validBlobName(h), VaultPolicy.validBlobName(h))
            assertEquals(VaultPolicyOriginal.validBlobName(h + ".audio"), VaultPolicy.validBlobName(h + ".audio"))
        }
        repeat(3000) {
            val bytes = ByteArray(random.nextInt(40)).also(random::nextBytes)
            assertEquals(VaultPolicyOriginal.hex(bytes), VaultPolicy.hex(bytes))
            val a = anyLong() * 1024; val b = anyLong() * 1024
            assertEquals(VaultPolicyOriginal.hasRoom(a, b), VaultPolicy.hasRoom(a, b))
            assertEquals(VaultPolicyOriginal.completeCopy(a, b), VaultPolicy.completeCopy(a, b))
            val n = anyInt(); assertEquals(VaultPolicyOriginal.deleteBlob(n), VaultPolicy.deleteBlob(n))
        }
    }

    @Test fun playerModesPolicy() {
        repeat(2000) {
            val ids = MutableList(random.nextInt(12)) { "t" + random.nextInt(8) }
            val current = if (random.nextInt(4) == 0) null else "t" + random.nextInt(9)
            val seed = random.nextLong()
            assertEquals(PlayerModesPolicyOriginal.shuffle(ids, current, Random(seed)), PlayerModesPolicy.shuffle(ids, current, Random(seed)))
            val order = MutableList(random.nextInt(12)) { "t" + random.nextInt(10) }
            assertEquals(PlayerModesPolicyOriginal.restore(ids, order), PlayerModesPolicy.restore(ids, order))
            val now = anyLong(); val minutes = if (random.nextBoolean()) anyLong() else random.nextInt(800).toLong()
            assertEquals(PlayerModesPolicyOriginal.validMinutes(minutes), PlayerModesPolicy.validMinutes(minutes))
            assertEquals(PlayerModesPolicyOriginal.deadline(now, minutes), PlayerModesPolicy.deadline(now, minutes))
            val deadline = anyLong()
            assertEquals(PlayerModesPolicyOriginal.expired(now, deadline), PlayerModesPolicy.expired(now, deadline))
            bits(PlayerModesPolicyOriginal.sleepGain(now, deadline), PlayerModesPolicy.sleepGain(now, deadline), "sleepGain")
            assertEquals(PlayerModesPolicyOriginal.remainingSeconds(now, deadline), PlayerModesPolicy.remainingSeconds(now, deadline), 0.0)
        }
    }

    @Test fun libraryScanPolicy() {
        val names = arrayOf(null, "", ".hidden.mp3", "Song.FLAC", "a.mp3", "a.tmp", "b.part", "WhatsApp", "voice notes", "Gravações", "x.opus", "ÁUDIO.M4A", "noext", "c.download", "cache")
        val mimes = arrayOf(null, "", "audio/flac", "AUDIO/MPEG", "video/mp4", "application/ogg")
        for (n in names) {
            assertEquals(LibraryScanPolicyOriginal.unwanted(n), LibraryScanPolicy.unwanted(n))
            for (m in mimes) assertEquals("$n $m", LibraryScanPolicyOriginal.audio(n, m), LibraryScanPolicy.audio(n, m))
            for (d in names) {
                val original = try { LibraryScanPolicyOriginal.identity(n, d) } catch (e: IllegalArgumentException) { "IAE" }
                val kotlin = try { LibraryScanPolicy.identity(n, d) } catch (e: IllegalArgumentException) { "IAE" }
                assertEquals(original, kotlin)
            }
        }
        repeat(3000) {
            val a = anyLong(); val b = anyLong(); val c = if (random.nextBoolean()) a else anyLong(); val d = if (random.nextBoolean()) b else anyLong(); val v = random.nextInt(3)
            assertEquals(LibraryScanPolicyOriginal.unchanged(a, b, c, d, v), LibraryScanPolicy.unchanged(a, b, c, d, v))
            val auto = random.nextBoolean(); val launch = random.nextBoolean()
            assertEquals(LibraryScanPolicyOriginal.due(auto, a, b, launch), LibraryScanPolicy.due(auto, a, b, launch))
            assertEquals(LibraryScanPolicyOriginal.due(auto, a, 0, launch), LibraryScanPolicy.due(auto, a, 0, launch))
            val e = anyInt(); assertEquals(LibraryScanPolicyOriginal.missingAllowed(auto, launch, e), LibraryScanPolicy.missingAllowed(auto, launch, e))
        }
        assertEquals(LibraryScanPolicyOriginal.RESUME_INTERVAL, LibraryScanPolicy.RESUME_INTERVAL)
    }

    @Test fun legacyCopyPolicy() {
        repeat(5000) {
            val f = BooleanArray(4) { random.nextBoolean() }
            val s = anyLong(); val m = anyLong(); val vs = if (random.nextBoolean()) s else anyLong(); val vm = if (random.nextBoolean()) m else anyLong()
            assertEquals(LegacyCopyPolicyOriginal.retire(f[0], f[1], f[2], f[3], s, m, vs, vm), LegacyCopyPolicy.retire(f[0], f[1], f[2], f[3], s, m, vs, vm))
        }
    }

    @Test fun shareImagePolicy() {
        assertEquals(ShareImagePolicyOriginal.MAX_BYTES, ShareImagePolicy.MAX_BYTES); assertEquals(ShareImagePolicyOriginal.MAX_BASE64, ShareImagePolicy.MAX_BASE64)
        assertEquals(ShareImagePolicyOriginal.SIZE, ShareImagePolicy.SIZE); assertEquals(ShareImagePolicyOriginal.STORY_HEIGHT, ShareImagePolicy.STORY_HEIGHT)
        val root: File = Files.createTempDirectory("onda-share-eq").toFile()
        val names = arrayOf(null, "", "12345678-1234-1234-1234-123456789abc.png", "12345678-1234-1234-1234-123456789abc.jpg", "12345678-1234-1234-1234-123456789ABC.png",
            "../x.png", "a.png", "12345678-1234-1234-1234-123456789abc.gif", "12345678-1234-1234-1234-123456789abc.png/x")
        try {
            for (n in names) {
                assertEquals(ShareImagePolicyOriginal.validName(n), ShareImagePolicy.validName(n))
                assertEquals(ShareImagePolicyOriginal.mime(n), ShareImagePolicy.mime(n))
                val original = try { ShareImagePolicyOriginal.resolve(root, n).path } catch (e: IOException) { "IOE:" + e.message }
                val kotlin = try { ShareImagePolicy.resolve(root, n).path } catch (e: IOException) { "IOE:" + e.message }
                assertEquals(original, kotlin)
            }
        } finally { root.delete() }
        assertTrue(ShareImagePolicy.validName("12345678-1234-1234-1234-123456789abc.png"))
        try { ShareImagePolicy.resolve(root, null); fail("null name accepted") } catch (expected: IOException) { }
    }
}
