package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class UpdateLogicTest {
    private val sha = "a".repeat(64)
    private fun json(code: Int = 8, extra: String = "") =
        """{"schema":1,"versionCode":$code,"versionName":"6.2","apkUrl":"https://github.com/o/r/releases/download/v6.2/Arcadia-6.2.apk","sha256":"$sha","sizeBytes":1000,"notes":"# Novedades\n- Uno\n- Dos"$extra}"""
    private fun man(code: Int = 8, extra: String = "") = (parseManifest(json(code, extra)) as ManifestResult.Ok).m
    private val inst = InstalledApp(UPDATE_PACKAGE, 7, "6.1")

    @Test fun parseOkAndDefaults() {
        val m = man()
        assertEquals(8, m.versionCode); assertEquals(UPDATE_PACKAGE, m.packageName)
        assertFalse(m.halted); assertEquals(0, m.minVersionCode); assertNull(m.mandatoryAfterMs)
    }

    @Test fun parseRejectsBad() {
        assertTrue(parseManifest("no json") is ManifestResult.Bad)
        assertTrue(parseManifest(json().replace("https://github", "http://github")) is ManifestResult.Bad)
        assertTrue(parseManifest(json().replace(sha, "zz")) is ManifestResult.Bad)
        assertTrue(parseManifest(json(0)) is ManifestResult.Bad)
        assertTrue(parseManifest(json().replace("\"schema\":1,", "")) is ManifestResult.Bad)
    }

    @Test fun unknownFieldsIgnored() {
        assertTrue(parseManifest(json(8, ""","futuro":{"x":1}""")) is ManifestResult.Ok)
    }

    @Test fun isoDates() {
        assertEquals(0L, parseIsoUtcMs("1970-01-01T00:00:00Z"))
        assertEquals(86_400_000L, parseIsoUtcMs("1970-01-02"))
        assertEquals(1_798_070_400_000L, parseIsoUtcMs("2026-12-24T00:00:00Z"))
        assertNull(parseIsoUtcMs("ayer"))
        assertNull(parseIsoUtcMs("2026-13-01"))
    }

    @Test fun newerIsOffered() {
        assertTrue(decideUpdate(inst, man(8), 0, UpdatePrefs()) is UpdateDecision.Offer)
    }

    @Test fun sameOrLowerNeverOffered() {
        assertEquals(UpdateDecision.None, decideUpdate(inst, man(7), 0, UpdatePrefs()))
        assertEquals(UpdateDecision.None, decideUpdate(inst, man(6), 0, UpdatePrefs()))
    }

    @Test fun haltedAndBlockedNotOffered() {
        assertEquals(UpdateDecision.None, decideUpdate(inst, man(8, ""","halted":true"""), 0, UpdatePrefs()))
        assertEquals(UpdateDecision.None, decideUpdate(inst, man(8, ""","blockedVersionCodes":[8]"""), 0, UpdatePrefs()))
    }

    @Test fun otherPackageIgnored() {
        assertEquals(UpdateDecision.None, decideUpdate(inst, man(8, ""","packageName":"otra.app""""), 0, UpdatePrefs()))
    }

    @Test fun postponeIsSilentUntilExpires() {
        val p = UpdatePrefs(postponedCode = 8, postponedUntilMs = 1000)
        assertTrue((decideUpdate(inst, man(8), 500, p) as UpdateDecision.Offer).silent)
        assertFalse((decideUpdate(inst, man(8), 1500, p) as UpdateDecision.Offer).silent)
        // posponer la 8 no silencia una 9
        assertFalse((decideUpdate(inst, man(9), 500, p) as UpdateDecision.Offer).silent)
    }

    @Test fun mandatoryWithDeadline() {
        val m = man(8, ""","minVersionCode":8,"mandatoryAfter":"1970-01-02T00:00:00Z"""")
        val before = decideUpdate(inst, m, 1000, UpdatePrefs(postponedCode = 8, postponedUntilMs = Long.MAX_VALUE))
        assertTrue(before is UpdateDecision.Offer)
        assertFalse((before as UpdateDecision.Offer).silent)            // obligatoria: el «posponer» viejo no la silencia
        assertEquals(86_400_000L, before.mandatoryAtMs)
        assertTrue(decideUpdate(inst, m, 86_400_000L, UpdatePrefs()) is UpdateDecision.Forced)
    }

    @Test fun mandatoryWithoutDeadlineIsForced() {
        assertTrue(decideUpdate(inst, man(8, ""","minVersionCode":8"""), 0, UpdatePrefs()) is UpdateDecision.Forced)
    }

    @Test fun mandatoryOnlyForOldInstalls() {
        val m = man(9, ""","minVersionCode":8""")
        assertTrue(decideUpdate(InstalledApp(UPDATE_PACKAGE, 8, "6.2"), m, 0, UpdatePrefs()) is UpdateDecision.Offer)
        assertTrue(decideUpdate(inst, m, 0, UpdatePrefs()) is UpdateDecision.Forced)
    }

    @Test fun postponeNeverPastDeadline() {
        assertEquals(500L, postponeUntil(0, 1000, 500))
        assertEquals(1000L, postponeUntil(0, 1000, null))
        assertEquals(1000L, postponeUntil(0, 1000, 5000))
    }

    @Test fun checkFrequency() {
        val h = 3_600_000L
        assertFalse(shouldCheck(UpdatePrefs(lastCheckMs = 100 * h), 101 * h, true, false))
        assertTrue(shouldCheck(UpdatePrefs(lastCheckMs = 100 * h), 113 * h, true, false))
        assertFalse(shouldCheck(UpdatePrefs(), 1000 * h, false, true))            // sin red nunca
        assertTrue(shouldCheck(UpdatePrefs(lastCheckMs = 100 * h), 100 * h + 1, true, true))
        assertTrue(shouldCheck(UpdatePrefs(lastCheckMs = 100 * h, lastFailMs = 101 * h), 101 * h + 40 * 60_000L, true, false))
        assertTrue(shouldCheck(UpdatePrefs(lastCheckMs = 100 * h), 50 * h, true, false))   // reloj atrás
    }

    private fun meta(code: Long = 8, pkg: String = UPDATE_PACKAGE, s: Set<String> = setOf("AA"), hist: Set<String> = emptySet()) = ApkMeta(pkg, code, s, hist)

    @Test fun verifyOk() {
        assertNull(verifyApk(meta(), inst, setOf("AA"), man(), 1000, sha))
    }

    @Test fun verifyEachProblem() {
        assertEquals(ApkProblem.SIZE, verifyApk(meta(), inst, setOf("AA"), man(), 999, sha))
        assertEquals(ApkProblem.HASH, verifyApk(meta(), inst, setOf("AA"), man(), 1000, "b".repeat(64)))
        assertEquals(ApkProblem.UNREADABLE, verifyApk(null, inst, setOf("AA"), man(), 1000, sha))
        assertEquals(ApkProblem.PACKAGE, verifyApk(meta(pkg = "x.y"), inst, setOf("AA"), man(), 1000, sha))
        assertEquals(ApkProblem.MANIFEST_MISMATCH, verifyApk(meta(code = 9), inst, setOf("AA"), man(), 1000, sha))
        assertEquals(ApkProblem.SIGNATURE, verifyApk(meta(s = setOf("BB")), inst, setOf("AA"), man(), 1000, sha))
        assertEquals(ApkProblem.SIGNATURE, verifyApk(meta(s = emptySet()), inst, setOf("AA"), man(), 1000, sha))
    }

    @Test fun verifyNotNewer() {
        val i8 = InstalledApp(UPDATE_PACKAGE, 8, "6.2")
        assertEquals(ApkProblem.NOT_NEWER, verifyApk(meta(8), i8, setOf("AA"), man(8), 1000, sha))
    }

    @Test fun hashComparisonIgnoresCase() {
        assertNull(verifyApk(meta(), inst, setOf("AA"), man(), 1000, sha.uppercase()))
    }

    @Test fun rotatedSignerAccepted() {
        assertTrue(signaturesCompatible(setOf("OLD"), meta(s = setOf("NEW"), hist = setOf("OLD", "NEW"))))
        assertFalse(signaturesCompatible(setOf("OLD"), meta(s = setOf("NEW"), hist = emptySet())))
    }

    @Test fun resume() {
        assertEquals(0L, resumeOffset(0, 1000))
        assertEquals(400L, resumeOffset(400, 1000))
        assertEquals(1000L, resumeOffset(1000, 1000))
        assertEquals(-1L, resumeOffset(1001, 1000))
        assertEquals(0L, resumeOffset(400, 0))
        assertEquals(100L, contentRangeStart("bytes 100-999/1000"))
        assertNull(contentRangeStart("bytes */1000"))
        assertNull(contentRangeStart(null))
    }

    @Test fun texts() {
        assertEquals("98 MB", sizeText(98L * 1048576))
        assertEquals("", sizeText(0))
        assertEquals("Novedades\nUno\nDos", notesSummary("# Novedades\n- Uno\n\n- Dos"))
        assertTrue(versionNameCompare("6.10", "6.2") > 0)
        assertEquals(0, versionNameCompare("6.2", "6.2.0"))
        assertEquals(33L * 1024 * 1024, neededFreeBytes(1024L * 1024, 0))
        assertEquals(32L * 1024 * 1024, neededFreeBytes(1000, 2000))
    }

    @Test fun repoAndHost() {
        assertEquals("https://github.com/o/r/releases/latest/download/update.json", manifestUrlFor("o/r"))
        assertNull(manifestUrlFor("o r"))
        assertNull(manifestUrlFor(""))
        assertTrue(apkHostAllowed("https://github.com/o/r/releases/download/v6.2/a.apk", "o/r"))
        assertFalse(apkHostAllowed("https://evil.com/o/r/releases/download/v6.2/a.apk", "o/r"))
        assertFalse(apkHostAllowed("https://github.com/otro/r/releases/download/v6.2/a.apk", "o/r"))
        assertFalse(apkHostAllowed("https://github.com/o/r/releases/download/../../x", "o/r"))
    }

    /** Salida real de scripts/make_update_json.py + set_policy.py: la app tiene que entenderla. */
    @Test fun scriptOutputParses() {
        val real = """{"schema":1,"versionCode":8,"versionName":"6.2","packageName":"com.bibliotecayt",
          "apkUrl":"https://github.com/o/r/releases/download/v6.2/Arcadia-6.2.apk",
          "sha256":"9209716bcfda79056086c5cdaaf865581151f663c9c85ad2efa59d9cd59a8401","sizeBytes":3000000,
          "notes":"## Arcadia 6.2\n- Actualizaciones desde GitHub dentro de la app.","publishedAt":"2026-12-18T12:14:27Z",
          "minVersionCode":8,"halted":false,"blockedVersionCodes":[7,6],"mandatoryAfter":"2027-01-10"}"""
        val m = (parseManifest(real) as ManifestResult.Ok).m
        assertEquals(8, m.versionCode); assertEquals(setOf(7, 6), m.blocked)
        assertEquals(parseIsoUtcMs("2027-01-10T00:00:00Z"), m.mandatoryAfterMs)
        assertTrue(apkHostAllowed(m.apkUrl, "o/r"))
    }

    @Test fun announcesOnlyOurOwnUpdates() {
        assertTrue(shouldAnnounceUpdate(12, 12))
        assertTrue(shouldAnnounceUpdate(12, 13))
        assertFalse(shouldAnnounceUpdate(0, 12))      // actualizada desde otro lado (Play, adb…): no se avisa
        assertFalse(shouldAnnounceUpdate(12, 11))
    }

    @Test fun installerFailuresHaveClearTexts() {
        assertTrue(installFailureText(2, "INSTALL_FAILED_VERIFICATION_FAILURE")!!.contains("Play Protect"))
        assertTrue(installFailureText(4, null)!!.contains("APK"))
        assertEquals(null, installFailureText(6, "x"))
    }
}
