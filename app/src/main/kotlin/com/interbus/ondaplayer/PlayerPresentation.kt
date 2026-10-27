package com.interbus.ondaplayer

import org.json.JSONArray
import org.json.JSONObject

/** Resolves presentation identity atomically. Never restores playback or changes the service. */
internal object PlayerPresentation {
    data class Value(val snapshot:JSONObject,val track:JSONObject,val queue:JSONArray)

    fun read(live:JSONObject,queue:JSONArray,savedTrack:JSONObject?,savedQueue:JSONArray,
             savedPosition:Long,savedDuration:Long):Value {
        val liveId=live.optString("id")
        val id=liveId.ifBlank{savedTrack?.optString("id").orEmpty()}
        val hasLive=liveId.isNotBlank()
        val resolvedQueue=if(hasLive)queue else savedQueue
        val track=(0 until resolvedQueue.length()).mapNotNull{resolvedQueue.optJSONObject(it)}
            .firstOrNull{it.optString("id")==id}
            ?: savedTrack?.takeIf{it.optString("id")==id} ?: JSONObject().put("id",id)
        val state=JSONObject(live.toString()).put("id",id)
        if(!hasLive){
            // A persisted bookmark is paused presentation, never evidence of live playback.
            state.put("playing",false).put("buffering",false)
                .put("position",savedPosition.coerceAtLeast(0)/1000.0)
                .put("duration",savedDuration.coerceAtLeast(0)/1000.0)
        }
        if(state.optDouble("duration",0.0)<=0.0){
            val duration=track.optDouble("duration",0.0)
            if(duration.isFinite()&&duration>0)state.put("duration",duration)
        }
        return Value(state,track,resolvedQueue)
    }
}
