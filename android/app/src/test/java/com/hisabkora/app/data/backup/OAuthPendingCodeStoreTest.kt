package com.hisabkora.app.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OAuthPendingCodeStoreTest {

    @Test
    fun `pkce request persists inside singleton store until cleared`() {
        val store = OAuthPendingCodeStore()
        val pkce = GoogleDriveOAuthHelper.PkceRequest(
            authUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=test",
            codeVerifier = "verifier-123",
            redirectUri = "com.hisabkora.app:/oauth2redirect",
        )
        store.setPendingPkce(pkce)
        assertEquals(pkce, store.getPendingPkce())
        assertEquals(pkce, store.pendingPkce.value)

        store.clearPendingPkce()
        assertNull(store.getPendingPkce())
        assertNull(store.pendingPkce.value)
    }
}
