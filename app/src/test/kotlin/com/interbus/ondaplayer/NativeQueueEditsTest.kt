package com.interbus.ondaplayer
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class NativeQueueEditsTest {
    @Test fun editsKeepIdsMetadataAndOrderWithoutMutatingTheInput(){
        val queue=listOf("current","one","two","three").map{JSONObject().put("id",it).put("title","Real $it")}
        val moved=NativeQueueEdits.move(queue,"three","one")
        assertEquals(listOf("current","three","one","two"),moved.map{it.optString("id")});assertEquals("Real three",moved[1].optString("title"));assertEquals("one",queue[1].optString("id"))
        assertEquals(3,NativeQueueEdits.remove(moved,"two").size)
        assertEquals(4,NativeQueueEdits.add(moved,queue[2]).size)
        assertEquals(5,NativeQueueEdits.add(moved,JSONObject().put("id","new")).size)
    }
}
