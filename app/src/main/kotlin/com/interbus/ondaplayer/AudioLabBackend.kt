package com.interbus.ondaplayer

/** Control/audio boundary: configuration allocates banks; queueInput reads one volatile reference. */
internal class AudioLabBackend(@Volatile private var config: DspConfig, private val changed: Runnable) {
    @JvmField val spectrum = SpectrumTap()
    @Volatile private var requested: BiquadCascade? = null
    private var revision = 0L
    private var rate = 0
    private var channels = 0
    @Volatile @JvmField var status = if (config.enabled) "PENDING" else "OFF"
    @Volatile @JvmField var appliedRevision = 0L
    @Volatile @JvmField var processedFrames = 0L
    @Volatile @JvmField var appliedBands = 0
    @Volatile @JvmField var appliedFilters = 0
    @Volatile @JvmField var sampleRate = 0
    @Volatile @JvmField var headroomDb = 0.0
    @Volatile @JvmField var processing = false

    fun config(): DspConfig = config
    fun requested(): BiquadCascade? = requested
    @Synchronized fun configure(value: DspConfig) { config = value; publish() }
    @Synchronized fun prepare(rate: Int, channels: Int) {
        this.rate = rate; this.channels = channels; sampleRate = rate; publish()
    }
    private fun publish() {
        revision++
        status = if (config.enabled || processing) "PENDING" else "OFF"
        if (rate > 0) requested = BiquadCascade(config, revision, rate, channels)
        changed.run()
    }
    fun applied(bank: BiquadCascade, supported: Boolean) {
        processing = bank.config.enabled && supported
        appliedRevision = bank.revision
        appliedBands = if (processing) bank.bands else 0
        appliedFilters = if (processing) bank.activeFilters else 0
        headroomDb = if (processing) bank.headroomDb else 0.0
        if (bank === requested) status = if (bank.config.enabled) {
            if (supported) "ACTIVE" else "BYPASSED_UNSUPPORTED"
        } else "OFF"
        changed.run()
    }
    fun flushed() {
        processing = false; appliedBands = 0; appliedFilters = 0
        status = if (config.enabled) "PENDING" else "OFF"
        changed.run()
    }
}
