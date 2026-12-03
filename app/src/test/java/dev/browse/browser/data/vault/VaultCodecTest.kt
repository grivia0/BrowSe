package dev.browse.browser.data.vault

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The vault's two pure-JVM layers: the export envelope and the import parsers.
 *
 * These are the parts where a mistake is silent — a lost password, a duplicated login, an
 * unreadable export — so they are pinned down here rather than only on a device.
 */
class VaultCodecTest {

    private val entries = listOf(
        Credential(
            id = "one",
            title = "Example",
            username = "ada",
            password = "s3cret, with \"quotes\"",
            url = "https://example.com/login",
            updatedAt = 1_700_000_000_000L,
        ),
        Credential(
            id = "two",
            title = "Mail",
            username = "ada@example.com",
            password = "hunter2",
            notes = "recovery codes in the drawer",
            updatedAt = 1_700_000_001_000L,
        ),
    )

    @Test
    fun exportRoundTripsThroughThePassphrase() {
        val payload = VaultCodec.encodeEntries(entries)
        val envelope = VaultCrypto.encrypt("correct horse battery".toCharArray(), payload)

        assertTrue(VaultCrypto.isEnvelope(envelope))
        // The envelope must not contain the plaintext it protects.
        assertFalse(envelope.contains("hunter2"))
        assertEquals(VaultCrypto.KDF, JSONObject(envelope).optString("kdf"))

        val decrypted = VaultCrypto.decrypt("correct horse battery".toCharArray(), envelope)
        assertEquals(entries, VaultCodec.decodeEntries(decrypted))
    }

    @Test
    fun aWrongPassphraseFailsWithoutDecryptingAnything() {
        val envelope = VaultCrypto.encrypt(
            "right passphrase".toCharArray(),
            VaultCodec.encodeEntries(entries),
            iterations = 10_000,
        )
        val error = assertThrows(VaultCrypto.VaultException::class.java) {
            VaultCrypto.decrypt("wrong passphrase".toCharArray(), envelope)
        }
        assertTrue(error.message!!.contains("Wrong passphrase"))
    }

    @Test
    fun foreignFilesAreRejectedAsExports() {
        assertFalse(VaultCrypto.isEnvelope("[{\"name\":\"Example\"}]"))
        assertThrows(VaultCrypto.VaultException::class.java) {
            VaultCrypto.decrypt("whatever".toCharArray(), "{\"hello\":\"world\"}")
        }
    }


    @Test
    fun parsesChromeCsvWithQuotedCommas() {
        val csv = """
            name,url,username,password,note
            Example,https://example.com,ada,"pa,ss""word",
            Other,https://other.test,bob,hunter2,
        """.trimIndent()

        val parsed = VaultCodec.parseImport(csv)
        assertEquals(2, parsed.size)
        val example = parsed.first { it.title == "Example" }
        assertEquals("ada", example.username)
        assertEquals("pa,ss\"word", example.password)
        assertEquals("https://example.com", example.url)
    }

    @Test
    fun parsesBitwardenCsvColumnsByHeader() {
        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri," +
            "login_username,login_password,login_totp\n" +
            "0,0,1,GitHub,,,0,https://github.com,octocat,t0ken,\n"

        val parsed = VaultCodec.parseImport(csv)
        assertEquals(1, parsed.size)
        with(parsed.first()) {
            assertEquals("GitHub", title)
            assertEquals("octocat", username)
            assertEquals("t0ken", password)
            assertEquals("https://github.com", url)
        }
    }

    @Test
    fun parsesBitwardenJsonAndSkipsNonLogins() {
        val json = """
            {
              "encrypted": false,
              "items": [
                {
                  "type": 1,
                  "name": "Mail",
                  "notes": "personal",
                  "login": {
                    "username": "ada",
                    "password": "pw",
                    "uris": [{"uri": "https://mail.example"}]
                  }
                },
                {"type": 2, "name": "A note", "notes": "nothing secret"}
              ]
            }
        """.trimIndent()

        val parsed = VaultCodec.parseImport(json)
        assertEquals(1, parsed.size)
        with(parsed.first()) {
            assertEquals("Mail", title)
            assertEquals("ada", username)
            assertEquals("pw", password)
            assertEquals("https://mail.example", url)
            assertEquals("personal", notes)
        }
    }

    @Test
    fun titlesFallBackToTheHostWhenTheNameIsBlank() {
        val json =
            """[{"name":"","url":"https://www.news.example/world","username":"r","password":"p"}]"""
        val parsed = VaultCodec.parseImport(json)
        assertEquals("news.example", parsed.single().title)
    }

    @Test
    fun parsesFirefoxJson() {
        val json =
            """{"logins":[{"hostname":"https://site.example","username":"u","password":"p"}]}"""
        val parsed = VaultCodec.parseImport(json)
        assertEquals(1, parsed.size)
        assertEquals("site.example", parsed.single().title)
        assertEquals("u", parsed.single().username)
    }

    @Test
    fun rowsWithoutASecretAreDropped() {
        val csv = "name,url,username,password\n" +
            ",https://empty.example,,\n" +
            "Filled,https://f.example,u,p\n"
        val parsed = VaultCodec.parseImport(csv)
        assertEquals(1, parsed.size)
        assertEquals("Filled", parsed.single().title)
    }

    @Test
    fun aHeaderlessCsvIsReadInChromesColumnOrder() {
        val csv = "Example,https://example.com,ada,hunter2\n"
        val parsed = VaultCodec.parseImport(csv)
        assertEquals("Example", parsed.single().title)
        assertEquals("ada", parsed.single().username)
        assertEquals("hunter2", parsed.single().password)
    }

    @Test
    fun mergeReplacesTheSameLoginAndKeepsTheLocalId() {
        val existing = listOf(
            Credential(id = "local", title = "Example", username = "ada", password = "old")
        )
        val incoming = listOf(
            Credential(id = "imported", title = "example", username = "Ada", password = "new")
        )

        val merged = VaultCodec.merge(existing, incoming)
        assertEquals(1, merged.size)
        assertEquals("local", merged.single().id)
        assertEquals("new", merged.single().password)
    }
}

