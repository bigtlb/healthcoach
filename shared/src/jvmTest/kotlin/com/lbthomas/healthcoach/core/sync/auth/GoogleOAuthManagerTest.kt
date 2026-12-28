package com.lbthomas.healthcoach.core.sync.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.net.URI
import java.net.URLDecoder

class GoogleOAuthManagerTest {

    @Test
    fun testGetResolvedClientIdFromLocalProperties() {
        val resolved = GoogleOAuthManager.getResolvedClientId()
        assertNotNull(resolved)
        assertTrue(resolved.isNotBlank())
        // Should match the desktop client ID set in local.properties or default
        assertTrue(resolved.contains("apps.googleusercontent.com"))
    }

    @Test
    fun testGetResolvedClientSecret() {
        val secret = GoogleOAuthManager.getResolvedClientSecret()
        assertNotNull(secret)
        if (secret.isNotBlank()) {
            assertTrue(secret.startsWith("GOCSPX-"))
        }
    }

    @Test
    fun testDesktopFolderPickerAuthorizationRequestsFolders() {
        val url = GoogleOAuthManager.buildDesktopAuthorizationUrl(
            clientId = "client-id",
            redirectUri = "http://127.0.0.1:1234",
            challenge = "challenge",
            selectFolder = true
        )
        val query = URI(url).rawQuery.split('&').associate { parameter ->
            val (key, value) = parameter.split('=', limit = 2)
            URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }

        assertEquals("true", query["trigger_onepick"])
        assertEquals("true", query["allow_folder_selection"])
        assertEquals("application/vnd.google-apps.folder", query["mimetypes"])
        assertNull(query["picker_allow_folder_selection"])
    }
}
