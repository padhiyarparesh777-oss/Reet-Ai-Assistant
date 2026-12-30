package com.reet.reetu2

import com.reet.reetu2.cloud.ProfileIdentity
import com.reet.reetu2.core.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ProfileIdentityTests {

    private fun fakeJwt(payloadJson: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".toByteArray(Charsets.UTF_8))
        val payload = encoder.encodeToString(payloadJson.toByteArray(Charsets.UTF_8))
        return "$header.$payload.signature"
    }

    @Test
    fun signInConfigRequiresGoogleWebClientId() {
        assertFalse(ProfileIdentity.googleSignInConfig("").ready)
        assertFalse(ProfileIdentity.googleSignInConfig("   ").ready)
        assertFalse(ProfileIdentity.googleSignInConfig("12345-abc.apps.googleusercontent.com extra").ready)
        assertFalse(ProfileIdentity.googleSignInConfig("not-a-client-id").ready)
        val ready = ProfileIdentity.googleSignInConfig(" 12345-abc.apps.googleusercontent.com ")
        assertTrue(ready.ready)
        assertEquals("12345-abc.apps.googleusercontent.com", ready.webClientId)
    }

    @Test
    fun parsesGoogleIdTokenClaimsAndUnescapes() {
        val token = fakeJwt(
            """{"sub":"109876","email":"parsh@example.com","name":"Parsh \"Rocky\" \u00e9","picture":"https://lh3.googleusercontent.com/a/photo"}""",
        )
        val profile = ProfileIdentity.parseGoogleIdToken(token)
        assertNotNull(profile)
        assertEquals("109876", profile!!.subject)
        assertEquals("parsh@example.com", profile.email)
        assertEquals("Parsh \"Rocky\" é", profile.name)
        assertEquals("https://lh3.googleusercontent.com/a/photo", profile.pictureUrl)
    }

    @Test
    fun fallsBackToGivenNameAndRejectsIncompleteTokens() {
        val givenOnly = fakeJwt("""{"sub":"42","email":"a@b.com","given_name":"Aarav"}""")
        assertEquals("Aarav", ProfileIdentity.parseGoogleIdToken(givenOnly)?.name)
        assertNull(ProfileIdentity.parseGoogleIdToken(""))
        assertNull(ProfileIdentity.parseGoogleIdToken("only-one-part"))
        assertNull(ProfileIdentity.parseGoogleIdToken(fakeJwt("""{"sub":"42"}""")))
        assertNull(ProfileIdentity.parseGoogleIdToken(fakeJwt("""{"email":"a@b.com"}""")))
        assertNull(ProfileIdentity.parseGoogleIdToken("a.!!!not-base64!!!.c"))
    }

    @Test
    fun applyGoogleProfileSavesDetailsButKeepsExistingNameWhenBlank() {
        val base = AppSettings(userName = "Old", userEmail = "old@example.com")
        val saved = ProfileIdentity.applyGoogleProfile(
            base,
            com.reet.reetu2.cloud.GoogleProfile(
                subject = "sub-1",
                email = "new@example.com",
                name = "New Name",
                pictureUrl = "https://example.com/p.png",
            ),
            nowMs = 1234L,
        )
        assertEquals("New Name", saved.userName)
        assertEquals("new@example.com", saved.userEmail)
        assertEquals("https://example.com/p.png", saved.userAvatarUri)
        assertEquals("sub-1", saved.googleAccountId)
        assertEquals(1234L, saved.googleSignedInAt)

        val blankName = ProfileIdentity.applyGoogleProfile(
            saved,
            com.reet.reetu2.cloud.GoogleProfile("sub-2", "second@example.com", "  ", ""),
            nowMs = 5678L,
        )
        assertEquals("New Name", blankName.userName)
        assertEquals("second@example.com", blankName.userEmail)
        assertEquals("https://example.com/p.png", blankName.userAvatarUri)
        assertEquals("sub-2", blankName.googleAccountId)
        assertEquals(5678L, blankName.googleSignedInAt)
    }

    @Test
    fun localProfileNeverPretendsToBeGoogleConnected() {
        val local = ProfileIdentity.applyLocalProfile(
            AppSettings(userName = "Old", googleAccountId = "sub-1", googleSignedInAt = 99L),
            "  Loca User  ",
            " local@example.com ",
        )
        assertEquals("Loca User", local.userName)
        assertEquals("local@example.com", local.userEmail)
        assertEquals("sub-1", local.googleAccountId)

        val fresh = ProfileIdentity.applyLocalProfile(AppSettings(), "Local User", "local@example.com")
        assertEquals("", fresh.googleAccountId)
        assertEquals(0L, fresh.googleSignedInAt)
    }

    @Test
    fun signOutClearsGoogleLinkAndRemotePhotoButKeepsLocalProfile() {
        val signedIn = AppSettings(
            userName = "Parsh",
            userEmail = "parsh@example.com",
            userAvatarUri = "https://lh3.googleusercontent.com/a/photo",
            googleAccountId = "sub-1",
            googleSignedInAt = 99L,
        )
        val out = ProfileIdentity.signOutGoogle(signedIn)
        assertEquals("Parsh", out.userName)
        assertEquals("parsh@example.com", out.userEmail)
        assertEquals("", out.googleAccountId)
        assertEquals(0L, out.googleSignedInAt)
        assertEquals("", out.userAvatarUri)

        val customAvatar = signedIn.copy(userAvatarUri = "content://local/avatar/1")
        assertEquals("content://local/avatar/1", ProfileIdentity.signOutGoogle(customAvatar).userAvatarUri)
    }

    @Test
    fun firebaseIdpPayloadAndResponseAreBuiltWithoutLeakingAcrossFields() {
        val body = ProfileIdentity.buildFirebaseIdpRequestJson("header.payload.sig")
        assertTrue(body.contains("\"postBody\":\"id_token=header.payload.sig&providerId=google.com\""))
        assertTrue(body.contains("\"requestUri\":\"http://localhost\""))
        assertTrue(body.contains("\"returnIdToken\":true"))
        assertTrue(body.contains("\"returnSecureToken\":true"))

        val parsed = ProfileIdentity.parseFirebaseIdpResponse(
            """{"idToken":"fb-id","refreshToken":"fb-refresh","localId":"uid-9","email":"parsh@example.com","expiresIn":"3600"}""",
        )
        assertNotNull(parsed)
        assertEquals("fb-id", parsed!!.idToken)
        assertEquals("fb-refresh", parsed.refreshToken)
        assertEquals("uid-9", parsed.userId)
        assertEquals("parsh@example.com", parsed.email)

        assertNull(ProfileIdentity.parseFirebaseIdpResponse("""{"refreshToken":"only-refresh"}"""))
        assertEquals(
            "INVALID_IDP_RESPONSE",
            ProfileIdentity.parseFirebaseError("""{"error":{"code":400,"message":"INVALID_IDP_RESPONSE"}}"""),
        )
    }
}
