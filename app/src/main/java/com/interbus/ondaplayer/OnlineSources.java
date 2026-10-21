package com.interbus.ondaplayer;

/** Audited public-domain recordings only. The bridge never supplies a stream URL. */
final class OnlineSources {
  static String url(String id) {
    if ("online-moonlight-adagio".equals(id)) return "https://upload.wikimedia.org/wikipedia/commons/4/48/Ludwig_van_Beethoven_-_sonata_no._14_in_c_sharp_minor_%27moonlight%27%2C_op._27_no._2_-_i._adagio_sostenuto.ogg";
    if ("online-moonlight-presto".equals(id)) return "https://upload.wikimedia.org/wikipedia/commons/1/1d/Moonlight_Sonata_Presto.ogg";
    return null;
  }
  private OnlineSources() {}
}
