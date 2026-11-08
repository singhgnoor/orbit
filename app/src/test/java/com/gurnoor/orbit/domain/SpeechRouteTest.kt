package com.gurnoor.orbit.domain

import com.gurnoor.orbit.domain.SpeechRoute.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechRouteTest {
    @Test fun `online goes to the server first`() = assertEquals(Engine.ONLINE, SpeechRoute.first(online = true))
    @Test fun `no connection goes straight offline`() = assertEquals(Engine.OFFLINE, SpeechRoute.first(online = false))

    @Test fun `network failure while holding falls back offline`() {
        listOf(1, 2, 4, 10, 11, 12, 13).forEach {
            assertEquals("error $it", Engine.OFFLINE, SpeechRoute.afterError(Engine.ONLINE, it, holding = true))
        }
    }

    @Test fun `network failure after release just ends`() = assertNull(SpeechRoute.afterError(Engine.ONLINE, 2, holding = false))

    @Test fun `heard nothing does not fall back`() {
        // 6 = speech timeout, 7 = no match, 5 = client, 9 = no permission
        listOf(5, 6, 7, 9).forEach { assertNull("error $it", SpeechRoute.afterError(Engine.ONLINE, it, holding = true)) }
    }

    @Test fun `offline never loops`() = assertNull(SpeechRoute.afterError(Engine.OFFLINE, 2, holding = true))
}
