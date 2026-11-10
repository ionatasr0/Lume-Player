package com.interbus.ondaplayer.flow

import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh
import kotlin.random.Random

/** Uma recomendação escolhida, com a pontuação final e de onde veio (para diagnóstico e interface). */
data class FlowPick(val track: FlowTrack, val score: Double, val sources: Set<FlowSource>)

/** O que o motor precisa saber da sessão para pontuar. */
data class FlowContext(
    /** A música que ancora as recomendações (a atual, ou a última manual pendente). */
    val seed: FlowTrack?,
    /** mediaIds já presentes na fila: nunca repetem. */
    val queuedIds: Set<String>,
    /** Gravações já presentes na fila (título|artista normalizados). */
    val queuedRecordings: Set<String>,
    /** Artistas das últimas músicas tocadas/enfileiradas, do mais recente ao mais antigo. */
    val recentArtists: List<String>,
    /** mediaIds favoritos (locais e online). */
    val favorites: Set<String>,
    val profile: FlowProfile,
    val now: Long,
)

/**
 * Pontua e ordena candidatos. Só usa sinais que existem de fato: sem BPM, tom ou gênero inventados.
 * Quando um sinal falta para todos os candidatos, o peso dele é redistribuído entre os presentes.
 * Determinístico para a mesma semente: os empates são desfeitos por [Random].
 */
class FlowRecommendationEngine(private val weights: FlowWeights = FlowWeights.DEFAULT) {

    private data class Scored(val candidate: FlowCandidate, val similarity: Double?, val relationship: Double, val preference: Double?, val discovery: Double, val penalty: Double)

    fun rank(candidates: List<FlowCandidate>, context: FlowContext, count: Int, random: Random = Random(0)): List<FlowPick> {
        if (count <= 0 || candidates.isEmpty()) return emptyList()
        val unique = dedupe(candidates, context)
        if (unique.isEmpty()) return emptyList()

        val maxRank = unique.mapNotNull { it.relatedRank }.maxOrNull()
        val hasPreference = context.profile.events > 0 || context.favorites.isNotEmpty()
        val scored = unique.map { c ->
            Scored(
                candidate = c,
                similarity = c.relatedRank?.let { r -> if (maxRank == null || maxRank == 0) 1.0 else 1.0 - r.toDouble() / (maxRank + 1) },
                relationship = relationship(c, context),
                preference = if (hasPreference) preference(c, context) else null,
                discovery = discovery(c, context),
                penalty = penalty(c, context),
            )
        }
        val present = Presence(
            similarity = scored.any { it.similarity != null },
            preference = scored.any { it.preference != null },
        )
        val w = effectiveWeights(present)

        // Base sem diversidade, normalizada em [0,1] antes de classificar.
        val base = scored.associateWith { s ->
            (s.similarity ?: 0.0) * w.similarity + s.relationship * w.relationship + (s.preference ?: 0.0) * w.preference + s.discovery * w.discovery
        }
        val lo = base.values.minOrNull() ?: 0.0
        val hi = base.values.maxOrNull() ?: 0.0
        val normalized = base.mapValues { (_, v) -> if (hi - lo < 1e-9) 0.5 else (v - lo) / (hi - lo) }

        // Escolha gulosa: a diversidade depende do que já foi escolhido, então é recalculada a cada passo.
        val artistCounts = HashMap<String, Int>()
        context.recentArtists.take(RECENT_ARTIST_WINDOW).forEach { artistCounts[it] = (artistCounts[it] ?: 0) + 1 }
        val remaining = scored.shuffled(random).toMutableList()
        val picks = ArrayList<FlowPick>(count)
        while (picks.size < count && remaining.isNotEmpty()) {
            var best: Scored? = null
            var bestScore = Double.NEGATIVE_INFINITY
            for (s in remaining) {
                val repeats = artistCounts[s.candidate.track.artistKey] ?: 0
                val diversity = 1.0 / (1 + repeats)
                val score = normalized.getValue(s) + diversity * w.diversity - s.penalty - artistRepeatPenalty(repeats)
                if (score > bestScore) { bestScore = score; best = s }
            }
            val chosen = best ?: break
            remaining.remove(chosen)
            val key = chosen.candidate.track.artistKey
            if (key.isNotBlank()) artistCounts[key] = (artistCounts[key] ?: 0) + 1
            picks += FlowPick(chosen.candidate.track, bestScore, chosen.candidate.sources)
        }
        return picks
    }

    /** Remove duplicatas por mediaId e por gravação equivalente, e o que já está na fila. */
    fun dedupe(candidates: List<FlowCandidate>, context: FlowContext): List<FlowCandidate> {
        val seenIds = HashSet(context.queuedIds)
        val seenRecordings = HashSet(context.queuedRecordings)
        context.seed?.let { seenIds += it.mediaId; seenRecordings += it.recordingKey }
        val merged = LinkedHashMap<String, FlowCandidate>()
        for (c in candidates) {
            val id = c.track.mediaId
            // Mesma música vinda de outra fonte: junta as fontes e fica com a melhor posição.
            val existing = merged[id]
            if (existing != null) {
                merged[id] = existing.copy(
                    sources = existing.sources + c.sources,
                    relatedRank = listOfNotNull(existing.relatedRank, c.relatedRank).minOrNull(),
                )
                continue
            }
            if (id in seenIds) continue
            val recording = c.track.recordingKey
            if (recording.isNotBlank() && recording != "|" && recording in seenRecordings) continue
            merged[id] = c
            seenIds += id
            if (recording.isNotBlank()) seenRecordings += recording
        }
        return merged.values.toList()
    }

    private data class Presence(val similarity: Boolean, val preference: Boolean)

    /** Pesos efetivos: os ausentes somem e os presentes crescem na proporção. */
    private fun effectiveWeights(p: Presence): FlowWeights {
        val sim = if (p.similarity) weights.similarity else 0.0
        val pref = if (p.preference) weights.preference else 0.0
        val sum = sim + weights.relationship + pref + weights.diversity + weights.discovery
        if (sum <= 0.0) return FlowWeights(0.0, 1.0, 0.0, 0.0, 0.0)
        return FlowWeights(sim / sum, weights.relationship / sum, pref / sum, weights.diversity / sum, weights.discovery / sum)
    }

    private fun relationship(c: FlowCandidate, ctx: FlowContext): Double {
        val seed = ctx.seed
        var score = 0.0
        if (seed != null) {
            val sameArtist = seed.artistKey.isNotBlank() && seed.artistKey == c.track.artistKey
            val sameAlbum = seed.album.isNotBlank() && FlowText.normalize(seed.album) == FlowText.normalize(c.track.album) && sameArtist
            if (sameAlbum) score = max(score, 1.0) else if (sameArtist) score = max(score, 0.85)
        }
        if (FlowSource.RELATED in c.sources) score = max(score, 0.7)
        if (FlowSource.ARTIST in c.sources || FlowSource.ALBUM in c.sources) score = max(score, 0.6)
        if (FlowSource.HOME_CACHE in c.sources) score = max(score, 0.2)
        return score
    }

    private fun preference(c: FlowCandidate, ctx: FlowContext): Double {
        val track = c.track
        val favorite = if (track.mediaId in ctx.favorites) 1.0 else 0.0
        val artist = tanh(ctx.profile.artistAffinity(track.artistKey) / 6.0).coerceAtLeast(0.0)
        val own = tanh(ctx.profile.trackAffinity(track.mediaId) / 3.0)
        // Favorito e artista frequente empurram para cima; o gosto negativo pela faixa puxa para baixo.
        val positive = (0.45 * favorite + 0.35 * artist + 0.20 * max(own, 0.0)).coerceIn(0.0, 1.0)
        return if (own < 0) positive * (1 + own.coerceAtLeast(-0.8)) else positive
    }

    private fun discovery(c: FlowCandidate, ctx: FlowContext): Double {
        val id = c.track.mediaId
        val unknown = ctx.profile.lastPlayedAt(id) == null && ctx.profile.trackAffinity(id) == 0.0 && id !in ctx.favorites
        return if (!unknown) 0.0 else if (FlowSource.RELATED in c.sources || FlowSource.ARTIST in c.sources) 1.0 else 0.5
    }

    private fun penalty(c: FlowCandidate, ctx: FlowContext): Double {
        var p = 0.0
        val id = c.track.mediaId
        ctx.profile.lastPlayedAt(id)?.let { at ->
            val age = ctx.now - at
            // Penalidades passam de 1,0 de propósito: música de dez minutos atrás vai para o fim.
            p += when {
                age < 2 * HOUR -> 1.2
                age < 12 * HOUR -> 0.6
                age < 2 * DAY -> 0.25
                else -> 0.0
            }
        }
        val skips = ctx.profile.skipCount(id)
        if (skips > 0) p += min(skips, 4) * 0.3
        return p
    }

    private fun artistRepeatPenalty(repeats: Int): Double = when {
        repeats >= 3 -> 0.45
        repeats == 2 -> 0.25
        else -> 0.0
    }

    companion object {
        const val RECENT_ARTIST_WINDOW = 4
        private const val HOUR = 60 * 60 * 1000L
        private const val DAY = 24 * HOUR
    }
}
