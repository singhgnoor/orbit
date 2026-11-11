package com.gurnoor.orbit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BlockLengthTest {
    @Test fun `clamp snaps to 15 minute steps`() {
        assertEquals(45, BlockLength.clamp(44))
        assertEquals(45, BlockLength.clamp(52))
        assertEquals(60, BlockLength.clamp(53))
    }

    @Test fun `clamp keeps within 15 min and 8 h`() {
        assertEquals(15, BlockLength.clamp(0))
        assertEquals(15, BlockLength.clamp(-30))
        assertEquals(480, BlockLength.clamp(600))
    }

    @Test fun `shorter and longer step by 15 and stop at the edges`() {
        assertEquals(75, BlockLength.longer(60))
        assertEquals(45, BlockLength.shorter(60))
        assertEquals(15, BlockLength.shorter(15))
        assertEquals(480, BlockLength.longer(480))
    }

    @Test fun `between handles a normal range`() = assertEquals(90, BlockLength.between(17 * 60, 18 * 60 + 30))

    @Test fun `between runs past midnight`() = assertEquals(120, BlockLength.between(22 * 60 + 30, 30))

    @Test fun `an end equal to the start is capped not zero`() = assertEquals(480, BlockLength.between(600, 600))

    @Test fun `endOf wraps past midnight`() {
        assertEquals(18 * 60 + 30, BlockLength.endOf(17 * 60, 90))
        assertEquals(30, BlockLength.endOf(23 * 60, 90))
    }

    @Test fun `the chips are all valid lengths`() = BlockLength.CHIPS.forEach { assertEquals(it, BlockLength.clamp(it)) }
}
