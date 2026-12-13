package com.reet.assistant

import com.reet.assistant.cloud.FirebaseConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FirebaseConfigParserTest {
    @Test
    fun parsesFullGoogleServicesJson() {
        val sample = """
            {
              "project_info": {
                "project_number": "12345",
                "project_id": "my-reet-proj"
              },
              "client": [
                {
                  "client_info": {
                    "mobilesdk_app_id": "1:12345:android:abcdef123456"
                  },
                  "api_key": [
                    { "current_key": "test-api-key-123" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val parsed = FirebaseConfigParser.parseJson(sample)
        assertNotNull(parsed)
        assertEquals("my-reet-proj", parsed?.projectId)
        assertEquals("1:12345:android:abcdef123456", parsed?.appId)
        assertEquals("test-api-key-123", parsed?.apiKey)
    }

    @Test
    fun parsesCompactConfigJsonAndRejectsIncomplete() {
        val compact = """{"projectId":"p1","appId":"a1","apiKey":"k1"}"""
        val parsed = FirebaseConfigParser.parseJson(compact)
        assertNotNull(parsed)
        assertEquals("p1", parsed?.projectId)
        assertEquals("a1", parsed?.appId)
        assertEquals("k1", parsed?.apiKey)

        assertNull(FirebaseConfigParser.parseJson("""{"projectId":"p1"}"""))
    }

    @Test
    fun buildsDeterministicCaseInsensitiveDocIds() {
        val id1 = FirebaseConfigParser.stableDocId("mem", "  Mera naam Paresh hai ")
        val id2 = FirebaseConfigParser.stableDocId("mem", "mera naam paresh hai")
        val id3 = FirebaseConfigParser.stableDocId("mem", "something else")
        assertEquals(id1, id2)
        assertNotEquals(id1, id3)
    }
}
