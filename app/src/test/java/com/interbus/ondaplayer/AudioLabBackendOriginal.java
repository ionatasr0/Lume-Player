package com.interbus.ondaplayer;

/** Control/audio boundary. Only configuration calls allocate banks; queueInput reads one volatile reference. */
final class AudioLabBackendOriginal {
  final SpectrumTap spectrum=new SpectrumTap();
  private volatile DspConfig config;
  private volatile BiquadCascade requested;
  private long revision;
  private int rate,channels;
  private final Runnable changed;
  volatile String status="OFF";
  volatile long appliedRevision,processedFrames;
  volatile int appliedBands,appliedFilters,sampleRate;
  volatile double headroomDb;
  volatile boolean processing;
  AudioLabBackendOriginal(DspConfig config,Runnable changed){this.config=config;this.changed=changed;status=config.enabled?"PENDING":"OFF";}
  DspConfig config(){return config;}
  BiquadCascade requested(){return requested;}
  synchronized void configure(DspConfig value){config=value;publish();}
  synchronized void prepare(int rate,int channels){this.rate=rate;this.channels=channels;sampleRate=rate;publish();}
  private void publish(){
    revision++;status=config.enabled||processing?"PENDING":"OFF";
    if(rate>0)requested=new BiquadCascade(config,revision,rate,channels);
    changed.run();
  }
  void applied(BiquadCascade bank,boolean supported){
    processing=bank.config.enabled&&supported;
    appliedRevision=bank.revision;appliedBands=processing?bank.bands:0;appliedFilters=processing?bank.activeFilters:0;headroomDb=processing?bank.headroomDb:0;
    // Do not acknowledge an obsolete bank as the latest requested configuration.
    if(bank==requested)status=bank.config.enabled?(supported?"ACTIVE":"BYPASSED_UNSUPPORTED"):"OFF";
    changed.run();
  }
  void flushed(){processing=false;appliedBands=0;appliedFilters=0;status=config.enabled?"PENDING":"OFF";changed.run();}
}
