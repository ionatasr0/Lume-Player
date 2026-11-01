package com.interbus.ondaplayer.data

import org.json.JSONObject

internal object SpatialPresetCodec {
    fun encode(value:SpatialPreset)=JSONObject().put("reverb",JSONObject()
        .put("enabled",value.reverb.enabled).put("preset",value.reverb.preset).put("mix",value.reverb.mix)
        .put("decay",value.reverb.decaySeconds).put("damping",value.reverb.damping).put("predelay",value.reverb.preDelayMs))
        .put("crossfeed",JSONObject().put("enabled",value.crossfeed.enabled).put("preset",value.crossfeed.preset)
            .put("amount",value.crossfeed.amount).put("cutoff",value.crossfeed.cutoffHz).put("delay",value.crossfeed.delayMs))
    fun decode(value:JSONObject):SpatialPreset {
        val r=value.optJSONObject("reverb") ?: JSONObject();val c=value.optJSONObject("crossfeed") ?: JSONObject()
        return SpatialPreset(ReverbSettings(r.optBoolean("enabled",false),r.optString("preset","Sala"),r.optDouble("mix",0.18).toFloat(),
            r.optDouble("decay",1.2).toFloat(),r.optDouble("damping",0.45).toFloat(),r.optDouble("predelay",12.0).toFloat()).normalized(),
            CrossfeedSettings(c.optBoolean("enabled",false),c.optString("preset","Natural"),c.optDouble("amount",0.25).toFloat(),
                c.optDouble("cutoff",700.0).toFloat(),c.optDouble("delay",0.25).toFloat()).normalized())
    }
}
