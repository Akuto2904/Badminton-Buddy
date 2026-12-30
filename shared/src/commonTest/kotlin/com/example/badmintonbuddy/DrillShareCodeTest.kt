package com.example.badmintonbuddy

import kotlin.io.encoding.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DrillShareCodeTest {
    private fun code(json: String) = "BB1:" + Base64.UrlSafe.encode(json.encodeToByteArray())
    private fun decoded(text: String) = assertIs<ShareCodeResult.Valid>(DrillShareCode.decode(text), text.take(80)).drill
    private fun refused(text: String) = assertIs<ShareCodeResult.Invalid>(DrillShareCode.decode(text), text.take(80)).message

    private val full = SharedDrill.Pattern(
        "é😀\"\\" + "漢".repeat(35), "漢".repeat(120),
        List(60) { PatternStep(CourtDirection.BACK_LEFT, ShotType.SMASH) }
    )
    private val presetJson = """{"v":1,"t":"s","n":"A","g":"r","r":20,"m":120,"x":2,"i":1500,"c":"16"}"""

    @Test
    fun patternsRoundTrip() {
        BuiltInPatterns.ALL.forEach { assertEquals(it.toShared(), decoded(DrillShareCode.encode(it.toShared()))) }
        val everyShot = CourtDirection.entries.flatMap { c -> (ShotType.forCorner(c) + null).map { PatternStep(c, it) } }
        val mixed = SharedDrill.Pattern("All", "", everyShot)
        assertEquals(mixed, decoded(DrillShareCode.encode(mixed)))
    }

    @Test
    fun presetsRoundTrip() {
        val plain = SharedDrill.Preset("Speed", QUICK_START_DRILL)
        val busy = SharedDrill.Preset(
            "Busy",
            DrillConfig(
                goalMode = DrillGoalMode.TIME, targetReps = 35, targetDurationSeconds = 180, totalSets = 4, intervalSeconds = 1.3f,
                selectedDirections = CourtDirection.FOUR_CORNERS, movementVarianceEnabled = true, movementVarianceSeconds = 0.35f,
                fakeCuesEnabled = true, fakeDurationMs = 275, fakeVarianceEnabled = true, fakeVarianceMs = 150
            )
        )
        listOf(plain, busy).forEach { assertEquals(it, decoded(DrillShareCode.encode(it))) }
        // The pattern and focus corner aren't part of a preset, and out-of-range old values are brought in.
        val old = DrillConfig(targetReps = 500, intervalSeconds = 0.4f, focusDirection = CourtDirection.BACK_LEFT, pattern = BuiltInPatterns.ALL[0])
        val shared = assertIs<SharedDrill.Preset>(decoded(DrillShareCode.encode(SharedDrill.Preset("Old", old)))).config
        assertEquals(DrillConfig(targetReps = 100, intervalSeconds = 0.6f), shared)
    }

    @Test
    fun theLargestDrillFitsInACodeAndAQrCode() {
        val code = DrillShareCode.encode(full)
        assertEquals(full, decoded(code))
        assertTrue(code.length < DrillShareCode.MAX_CODE, "${code.length}")
        assertTrue(code.startsWith("BB1:") && Regex("[A-Za-z0-9_-]+").matches(code.removePrefix("BB1:")))
    }

    @Test
    fun aWholePastedMessageWorks() {
        val drill = BuiltInPatterns.ALL[5].toShared()
        val message = DrillShareCode.shareText(drill)
        assertTrue(message.contains("Import a shared drill") && message.length < 1_000)
        assertTrue(DrillShareCode.looksLikeCode(message))
        assertEquals(drill, decoded("Sam: $message\nSee you at the club!"))
        assertTrue(!DrillShareCode.looksLikeCode("see you at 7"))
    }

    @Test
    fun newerVersionsAskForAnUpdate() {
        listOf("BB2:abc", "BB999999999:", code("""{"v":2,"t":"p","n":"A","s":"5"}""")).forEach {
            assertTrue(refused(it).contains("newer version"), it)
        }
        assertTrue(!refused("BB0:abc").contains("newer"))
    }

    @Test
    fun garbageAndOversizedInputIsRefused() {
        assertTrue(refused("").contains("Paste"))
        assertTrue(refused("hello").contains("no drill code"))
        assertTrue(refused("x".repeat(DrillShareCode.MAX_INPUT + 1)).contains("too long"))
        assertTrue(refused("BB1:" + "A".repeat(DrillShareCode.MAX_CODE)).contains("too long"))
        val good = DrillShareCode.encode(BuiltInPatterns.ALL[0].toShared())
        listOf("BB1:", "BB1:A", "BB1:====", "BB1:____", good.dropLast(5), code("[]"), code("null"), code("{}"), code("[".repeat(1_000)),
            code("""{"v":1,"t":"p","n":"A","s":"5","zz":1}"""), code("""{"v":"x","t":"p","n":"A","s":"5"}"""),
            code("""{"v":99999999999,"t":"p","n":"A","s":"5"}"""), "BB1:" + Base64.UrlSafe.encode(byteArrayOf(-1, -2, -3)))
            .forEach { refused(it) }
        val random = Random(7)
        repeat(3_000) {
            // Never throws, whatever the bytes or a flipped character.
            DrillShareCode.decode("BB1:" + Base64.UrlSafe.encode(random.nextBytes(random.nextInt(1, 200))))
            val at = random.nextInt(4, good.length)
            DrillShareCode.decode(good.replaceRange(at, at + 1, "abcXYZ019_-".random(random).toString()))
        }
    }

    @Test
    fun invalidPatternsAreRefused() {
        fun pattern(name: String = "A", steps: String = "5s", extra: String = "") = code("""{"v":1,"t":"p","n":"$name","s":"$steps"$extra}""")
        decoded(pattern())
        listOf(
            pattern(steps = ""), pattern(steps = "7"), pattern(steps = "0"), pattern(steps = "5z"), pattern(steps = "5k"),
            pattern(steps = "5ss"), pattern(steps = "5 6"), pattern(steps = "5".repeat(61)), pattern(steps = "5s".repeat(61)),
            pattern(name = ""), pattern(name = "  "), pattern(name = " A"), pattern(name = "x".repeat(41)), pattern(name = "a\\nb"),
            pattern(name = "a\\u202eb"), pattern(extra = ""","d":"${"x".repeat(121)}""""), code("""{"v":1,"t":"q","n":"A","s":"5"}"""),
            code("""{"v":1,"t":"p","n":"A"}""")
        ).forEach { refused(it) }
    }

    @Test
    fun invalidPresetsAreRefused() {
        decoded(code(presetJson))
        listOf(
            "\"g\":\"r\"" to "\"g\":\"z\"", "\"r\":20" to "\"r\":0", "\"r\":20" to "\"r\":2000000", "\"r\":20" to "\"r\":-5",
            "\"m\":120" to "\"m\":1", "\"x\":2" to "\"x\":11", "\"i\":1500" to "\"i\":0", "\"i\":1500" to "\"i\":1.5", "\"c\":\"16\"" to "\"c\":\"\"",
            "\"c\":\"16\"" to "\"c\":\"11\"", "\"c\":\"16\"" to "\"c\":\"17\"", "\"c\":\"16\"" to "\"c\":\"1234561\"",
            "\"x\":2" to "\"x\":2,\"f\":5000", "\"x\":2" to "\"x\":2,\"f\":300,\"fv\":1", "\"x\":2" to "\"x\":2,\"mv\":9000", ",\"i\":1500" to ""
        ).forEach { (from, to) ->
            assertTrue(from in presetJson)
            refused(code(presetJson.replace(from, to)))
        }
    }
}
