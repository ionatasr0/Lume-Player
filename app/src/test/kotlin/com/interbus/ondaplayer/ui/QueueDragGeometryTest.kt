package com.interbus.ondaplayer.ui

import org.junit.Assert.*
import org.junit.Test

class QueueDragGeometryTest {
    @Test fun edgeScrollIsZeroInMiddleAndProportionalNearEdges() {
        assertEquals(0f,QueueDragGeometry.edgeVelocity(400f,800f,64f,480f),0f)
        assertEquals(-240f,QueueDragGeometry.edgeVelocity(32f,800f,64f,480f),0f)
        assertEquals(240f,QueueDragGeometry.edgeVelocity(768f,800f,64f,480f),0f)
        assertEquals(-480f,QueueDragGeometry.edgeVelocity(-100f,800f,64f,480f),0f)
        assertEquals(480f,QueueDragGeometry.edgeVelocity(900f,800f,64f,480f),0f)
    }
    @Test fun targetIncludesScrollDistanceAndClampsWithoutChangingFingerScale() {
        assertEquals(3,QueueDragGeometry.target(4,-68f,68f,2000))
        assertEquals(5,QueueDragGeometry.target(4,68f,68f,2000))
        assertEquals(7,QueueDragGeometry.target(4,68f+136f,68f,2000))
        assertEquals(4,QueueDragGeometry.target(4,25f,68f,2000))
        assertEquals(0,QueueDragGeometry.target(4,-100000f,68f,2000))
    }
}
