package app.gameport.core.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReportRedactorTest {
    @Test
    fun `account numbers, addresses and e-mails are removed`() {
        val text = "id 76561198000000001 mail a.b@example.com ip 192.168.1.36 mac c0:dd:8a:b1:3e:1b ok"
        val cleaned = ReportRedactor.clean(text)
        assertEquals("id [steamid] mail [email] ip [ip] mac [mac] ok", cleaned)
    }

    @Test
    fun `the display name is hidden wherever it appears as a word`() {
        val cleaned = ReportRedactor.clean("Hello Charly, welcome back CHARLY, path /home/charly/data, charly-pc", listOf("Charly"))
        assertFalse(cleaned.contains("harly", ignoreCase = true))
    }

    @Test
    fun `a name inside another word is left alone, as rue in true`() {
        val text = "headset=true seated=false has Internet: true, Maximum 5"
        assertEquals(text, ReportRedactor.clean(text, listOf("rue", "Max")))
        assertEquals("hello [name], true", ReportRedactor.clean("hello rue, true", listOf("rue")))
    }

    @Test
    fun `a name that is a word of the system is not hidden`() {
        assertEquals("a true b", ReportRedactor.clean("a true b", listOf("True")))
    }

    @Test
    fun `short names and version numbers are left alone`() {
        assertEquals("version 1.0.944126 of ab", ReportRedactor.clean("version 1.0.944126 of ab", listOf("ab")))
    }

    @Test
    fun `a build number that happens to look like an address is left alone, only a real network range is hidden`() {
        val fingerprint = "fingerprint=Pico/A7H10/PICOA7H10:10/1.2.3.4/smartcm.1788350128:user/test-keys"
        assertEquals(fingerprint, ReportRedactor.clean(fingerprint))
        assertEquals("display=1.2.3.4", ReportRedactor.clean("display=1.2.3.4"))
        assertEquals("ip [ip] and [ip] and [ip] and [ip]", ReportRedactor.clean("ip 10.0.0.5 and 192.168.1.36 and 172.16.0.1 and 169.254.1.1"))
        assertEquals("not private 8.8.8.8", ReportRedactor.clean("not private 8.8.8.8"))
        assertEquals("not a valid address 10.999.1.1", ReportRedactor.clean("not a valid address 10.999.1.1"))
    }

    @Test
    fun `the libraries and files of the system are not taken for addresses`() {
        val text = "/apex/com.android.vndk.v34/lib64/android.hardware.graphics.common@1.2.so\n/data/resource-cache/product@com.oculus.vrshell.overlay@idmap"
        assertEquals(text, ReportRedactor.clean(text))
        assertEquals("mail [email] and /x/lib@1.0.so", ReportRedactor.clean("mail a@b.example.com and /x/lib@1.0.so"))
    }

    @Test
    fun `the version of GamePort in an event line is kept`() {
        val line = "2026-10-02 17:45:12 app=846470 gp=0.7.3 installed com.polyarc.MossGame"
        assertEquals(line, ReportRedactor.clean(line, emptyList()))
    }

    @Test
    fun `a steam ticket in hexadecimal and the keys that hold secrets are removed`() {
        val ticket = "14000000" + "28A47224".repeat(40)
        val text = """{"SteamTicket":"$ticket","DeviceKey":"389cfd44-1111-2222-3333-444455556666","name":"ok"} password=hunter2hunter2 token=abcdef123456"""
        val cleaned = ReportRedactor.clean(text)
        assertFalse(cleaned, cleaned.contains(ticket))
        assertFalse(cleaned, cleaned.contains("389cfd44"))
        assertFalse(cleaned, cleaned.contains("hunter2"))
        assertFalse(cleaned, cleaned.contains("abcdef123456"))
        assertEquals(true, cleaned.contains(""""name":"ok""""))
    }

    @Test
    fun `an account number in the bracket and hexadecimal forms is removed, a build id is left`() {
        val cleaned = ReportRedactor.clean("user [U:1:123456789] id 0x0110000100000001 build ba5db481ae7bbc4739784f466e7130a6e6d66215")
        assertEquals("user [steamid] id [steamid] build ba5db481ae7bbc4739784f466e7130a6e6d66215", cleaned)
    }
}

class ReportRedactorStrictTest {
    private fun strict(text: String, names: List<String> = emptyList()) = ReportRedactor.clean(text, names, strict = true)

    @org.junit.Test
    fun `addresses of the internet go, in both forms`() {
        val out = strict("connect 52.84.12.9:443 and 2a01:4f8:c17:abcd::1 and fe80::1 then 12:34:56 at 10:00")
        org.junit.Assert.assertFalse(out, out.contains("52.84.12.9"))
        org.junit.Assert.assertFalse(out, out.contains("2a01"))
        org.junit.Assert.assertFalse(out, out.contains("fe80"))
        org.junit.Assert.assertTrue(out, out.contains("12:34:56") && out.contains("10:00"))
    }

    @org.junit.Test
    fun `credentials in every form go`() {
        val out = strict("Authorization: Bearer abcdef123456 jwt eyJhbGciOiJI.eyJzdWIiOiIxMjM0.sig_part token: abcdef123456 token abcdefabcdefabcd https://x.y/p?sig=ZZZ111&sessionid=999&code=abc&ok=1 access_token=QQQQQQQQQQ")
        listOf("abcdef123456", "eyJhbGciOiJI", "abcdefabcdefabcd", "ZZZ111", "sessionid=999", "code=abc", "QQQQQQQQQQ").forEach { org.junit.Assert.assertFalse("$it in $out", out.contains(it)) }
        org.junit.Assert.assertTrue(out, out.contains("ok=1"))
    }

    @org.junit.Test
    fun `identifiers go on lines about users, not elsewhere`() {
        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        org.junit.Assert.assertFalse(strict("player $uuid joined").contains(uuid))
        org.junit.Assert.assertFalse(strict("user_id 1234567890123456789").contains("1234567890123456789"))
        org.junit.Assert.assertTrue(strict("shader $uuid compiled").contains(uuid))
    }

    @org.junit.Test
    fun `names, networks and user folders go`() {
        val out = strict("nickname=Zorro displayName: \"Big Zorro\" name=Zed SSID: \"HomeNet\" /Users/zorro/Library/x /home/zed/file C:\\Users\\Zed\\a", listOf("Zorro Prime"))
        listOf("Zorro", "HomeNet", "/Users/zorro", "/home/zed", "Users\\Zed").forEach { org.junit.Assert.assertFalse("$it in $out", out.contains(it)) }
        org.junit.Assert.assertFalse(strict("hello Zorro Prime", listOf("Zorro Prime")).contains("Zorro"))
    }

    @org.junit.Test
    fun `the plain form leaves build numbers alone`() {
        org.junit.Assert.assertEquals("display=5.1.2.3 v8.8.8.8", ReportRedactor.clean("display=5.1.2.3 v8.8.8.8"))
    }

    @Test
    fun `a device still named after its model keeps the model in reports`() {
        assertEquals(null, ReportRedactor.deviceName("Quest 3", "Quest 3"))
        assertEquals("Living room", ReportRedactor.deviceName("Living room", "Quest 3"))
    }

    @Test
    fun `a Steam session never goes in, in any text`() {
        val session = "eyJ0eXAiOiAiSldUIiwgImFsZyI6ICJFZERTQSJ9.eyJpc3MiOiAic3RlYW0iLCAic3ViIjogIjEifQ.c2lnbmF0dXJl" // gitleaks:allow (made up)
        val cleaned = ReportRedactor.clean("official Steam client: given $session here")
        assertFalse(cleaned, cleaned.contains("eyJ"))
    }

    @Test
    fun `a session token whose header starts another way is hidden, and dotted names are not`() {
        // Made up: the header is `{ "typ": "JWT" }`, which gives "eyA".
        val token = "eyAidHlwIjogIkpXVCIgfQ.bWFkZS11cC1wYXlsb2Fk.c2lnbmF0dXJl" // gitleaks:allow (made up)
        for (strict in listOf(false, true)) assertEquals("session [secret] given", ReportRedactor.clean("session $token given", strict = strict))
        val names = "eyeTracking.manager.start eyebrows.asset.bundle they.were.there libeyAnimation.so eyAvatarLoader.cs.meta"
        assertEquals(names, ReportRedactor.clean(names))
    }
}
