package com.gurnoor.orbit

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmokeTest {
    /** Instrumented tests target Orbit dev (testBuildType = "dev"), never the real app. */
    @Test fun packageName() {
        assertEquals("com.gurnoor.orbit.dev", InstrumentationRegistry.getInstrumentation().targetContext.packageName)
    }
}
