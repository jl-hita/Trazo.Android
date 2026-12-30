package com.trazo.android.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import javax.crypto.AEADBadTagException

class SecureTokenStoreTest {
    @Test fun aSessionThatCannotBeOpenedIsDiscarded() {
        var discarded = 0
        assertNull(readOrDiscard({ throw AEADBadTagException() }, { discarded++ }))
        assertNull(readOrDiscard({ throw IllegalArgumentException() }, { discarded++ }))
        assertEquals(2, discarded)
    }

    @Test fun aReadableSessionIsKept() {
        var discarded = 0
        assertEquals("token", readOrDiscard({ "token" }, { discarded++ }))
        assertEquals(0, discarded)
    }
}
