package com.example

import com.example.core.PpCategory
import com.example.core.ProfilePicturePool
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePicturePoolTest {

    @Test
    fun categoryLabelsAndPoolCapacityMatchExpectations() {
        assertEquals(1000, ProfilePicturePool.POOL_SIZE)
        assertEquals(listOf("Male", "Female", "Nature"), PpCategory.entries.map { it.label })
    }
}
