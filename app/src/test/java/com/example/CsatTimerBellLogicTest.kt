package com.example

import com.example.ui.screens.timer.CsatAudioController
import com.example.ui.screens.timer.CsatEmbeddedData
import com.example.ui.screens.timer.CsatSequenceConfig
import com.example.ui.screens.timer.CsatSequenceEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 수능 타종 타이머 37개 타종 · 38개 시점 · 시간표 구간 선택 · 타종 발화 · 레거시 마이그레이션 전수 검증 테스트
 */
class CsatTimerBellLogicTest {

    @Test
    fun `all 37 bells, 38 cue nodes, and 38 timetable rows map 1 to 1 without offset shift`() {
        assertEquals(37, CsatEmbeddedData.BELLS.size)
        assertEquals(38, CsatEmbeddedData.CUE_NODES.size)
        assertEquals(38, CsatEmbeddedData.FULL_TIMETABLE.size)

        // Verify critical proctor entry bells vs preparation bells across all periods
        assertEquals("08:05", CsatEmbeddedData.BELL_BY_CODE["001"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["001"]!!.label.contains("감독관 입실"))

        assertEquals("10:15", CsatEmbeddedData.BELL_BY_CODE["008"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["008"]!!.label.contains("감독관 입실"))

        assertEquals("10:20", CsatEmbeddedData.BELL_BY_CODE["009"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["009"]!!.label.contains("예비령"))

        assertEquals("10:25", CsatEmbeddedData.BELL_BY_CODE["010"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["010"]!!.label.contains("수학 준비령"))

        assertEquals("10:30", CsatEmbeddedData.BELL_BY_CODE["011"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["011"]!!.label.contains("수학 본령"))

        assertEquals("12:55", CsatEmbeddedData.BELL_BY_CODE["014"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["014"]!!.label.contains("감독관 입실"))
        assertEquals("13:05", CsatEmbeddedData.BELL_BY_CODE["016"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["016"]!!.label.contains("영어 준비령"))

        assertEquals("14:35", CsatEmbeddedData.BELL_BY_CODE["019"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["019"]!!.label.contains("감독관 입실"))
        assertEquals("14:45", CsatEmbeddedData.BELL_BY_CODE["021"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["021"]!!.label.contains("한국사 준비령"))

        assertEquals("15:30", CsatEmbeddedData.BELL_BY_CODE["025"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["025"]!!.label.contains("탐구 준비령"))
        assertEquals("16:07", CsatEmbeddedData.BELL_BY_CODE["029"]?.time)
        assertEquals("16:37", CsatEmbeddedData.BELL_BY_CODE["031"]?.time)

        assertEquals("16:50", CsatEmbeddedData.BELL_BY_CODE["032"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["032"]!!.label.contains("감독관 입실"))
        assertEquals("17:00", CsatEmbeddedData.BELL_BY_CODE["034"]?.time)
        assertTrue(CsatEmbeddedData.BELL_BY_CODE["034"]!!.label.contains("준비령"))
        assertEquals("17:45", CsatEmbeddedData.BELL_BY_CODE["037"]?.time)

        // Monotonic defaultTimeSec across all 38 cue nodes
        for (i in 0 until CsatEmbeddedData.CUE_NODES.lastIndex) {
            val cur = CsatEmbeddedData.CUE_NODES[i]
            val nxt = CsatEmbeddedData.CUE_NODES[i + 1]
            assertTrue(
                "Cue node ${cur.id} (${cur.defaultTimeSec}) must precede ${nxt.id} (${nxt.defaultTimeSec})",
                cur.defaultTimeSec < nxt.defaultTimeSec
            )
        }

        // Every timetable row maps to an existing CUE_NODE with identical start time and bell code
        CsatEmbeddedData.FULL_TIMETABLE.forEach { row ->
            val node = CsatEmbeddedData.CUE_NODE_BY_ID[row.startNodeId]
            assertNotNull("Missing cue node for timetable row ${row.id}", node)
            assertEquals(row.bell, node!!.bellCode)
            assertEquals(row.start, node.timeStr)
        }
    }

    @Test
    fun `starting at math prep bell plays 010 math prep bell and never 008 proctor entry bell`() {
        val defaultCfg = CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG
        val mathPrepRow = CsatEmbeddedData.FULL_TIMETABLE.first {
            it.period == "2교시" && it.subject.contains("수학") && it.event == "준비령"
        }
        assertEquals("010", mathPrepRow.startNodeId)
        assertEquals("010", mathPrepRow.bell)

        val plan = CsatSequenceEngine.resolveTimetableStartPlan(defaultCfg, mathPrepRow.startNodeId)
        assertNotNull(plan)

        val fired = mutableSetOf<Int>()
        CsatSequenceEngine.markPriorStepsFired(
            preset = plan!!.preset,
            targetElapsedSec = plan.elapsedSec,
            targetStepIndex = plan.stepIndex,
            includeTargetStep = false,
            firedStepIndices = fired
        )
        val decision = CsatSequenceEngine.evaluateDueCues(
            preset = plan.preset,
            elapsedSec = plan.elapsedSec,
            firedStepIndices = fired,
            preferredStepIndex = plan.stepIndex
        )
        assertNotNull(decision)
        assertEquals("010", decision!!.chosenStep.nodeId)
        assertEquals("준비령", decision.chosenStep.stage)
        assertEquals(37500.0, plan.preset.startSec + plan.elapsedSec, 0.01) // 10:25 == 37500s
        assertEquals("010", decision.bellCodeToPlay)
        assertNotEquals("008", decision.bellCodeToPlay)

        // Subsequent frame at +2.45s (end of RISE) must NOT double-fire
        val duplicateCheck = CsatSequenceEngine.evaluateDueCues(
            preset = plan.preset,
            elapsedSec = plan.elapsedSec + 2.45,
            firedStepIndices = fired
        )
        assertNull(duplicateCheck)
    }

    @Test
    fun `starting from every single timetable row across all 38 slots triggers exact matching stage and bell`() {
        val configsToVerify = listOf(
            "default_all_38" to CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG,
            "core_kmi" to CsatSequenceEngine.applyQuickTemplate("core_kmi", CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG),
            "kor_4" to CsatSequenceEngine.applyQuickTemplate("kor_4", CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG),
            "eng_listen" to CsatSequenceEngine.applyQuickTemplate("eng_listen", CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
        )

        configsToVerify.forEach { (cfgName, userCfg) ->
            CsatEmbeddedData.FULL_TIMETABLE.forEach { row ->
                val expectedNode = CsatEmbeddedData.CUE_NODE_BY_ID.getValue(row.startNodeId)
                val plan = CsatSequenceEngine.resolveTimetableStartPlan(userCfg, row.startNodeId)
                assertNotNull("Null plan for $cfgName -> ${row.id}", plan)

                val activeStep = plan!!.preset.steps[plan.stepIndex]
                assertEquals("Wrong nodeId in $cfgName -> ${row.id}", expectedNode.id, activeStep.nodeId)
                assertEquals(
                    "Wrong clockSec in $cfgName -> ${row.id}",
                    expectedNode.defaultTimeSec.toDouble(),
                    plan.preset.startSec + plan.elapsedSec,
                    0.01
                )
                assertTrue(
                    "Remaining duration must be > 0 when starting at ${row.id} in $cfgName",
                    plan.preset.totalSec - plan.elapsedSec > 0.0
                )

                val fired = mutableSetOf<Int>()
                CsatSequenceEngine.markPriorStepsFired(
                    preset = plan.preset,
                    targetElapsedSec = plan.elapsedSec,
                    targetStepIndex = plan.stepIndex,
                    includeTargetStep = false,
                    firedStepIndices = fired
                )
                val decision = CsatSequenceEngine.evaluateDueCues(
                    preset = plan.preset,
                    elapsedSec = plan.elapsedSec,
                    firedStepIndices = fired,
                    preferredStepIndex = plan.stepIndex
                )
                assertNotNull("Expected cue decision on start for $cfgName -> ${row.id}", decision)

                if (expectedNode.bellCode != null) {
                    assertEquals(
                        "Wrong bell played for $cfgName -> ${row.id}",
                        expectedNode.bellCode,
                        decision!!.bellCodeToPlay
                    )
                    assertNull(decision.dueListeningStep)
                } else {
                    // ENG_1307 (13:07 듣기평가 안내방송 및 본령)
                    assertNull("ENG_1307 must not play a bell file", decision!!.bellCodeToPlay)
                    assertNotNull("ENG_1307 must trigger English listening audio", decision.dueListeningStep)
                    assertFalse("ENG_1307 must not stop English audio", decision.shouldStopEnglish)
                }
            }
        }
    }

    @Test
    fun `starting from every row in selected sequence mode fires exact row even with zero-second custom intervals`() {
        val zeroIntervalCfg = CsatSequenceConfig(
            selectedIds = listOf("008", "009", "010", "011", "012", "013"),
            intervalSecMap = mapOf("008->009" to 0, "009->010" to 0)
        )
        // Starting at rowIndex = 2 ("010" 2교시 수학 준비령) even when 008, 009, 010 share the exact same timestamp!
        val plan = CsatSequenceEngine.resolveSequenceRowStartPlan(zeroIntervalCfg, 2)
        assertNotNull(plan)
        val fired = mutableSetOf<Int>()
        CsatSequenceEngine.markPriorStepsFired(
            preset = plan!!.preset,
            targetElapsedSec = plan.elapsedSec,
            targetStepIndex = plan.stepIndex,
            includeTargetStep = false,
            firedStepIndices = fired
        )
        val decision = CsatSequenceEngine.evaluateDueCues(
            preset = plan.preset,
            elapsedSec = plan.elapsedSec,
            firedStepIndices = fired,
            preferredStepIndex = plan.stepIndex
        )
        assertNotNull(decision)
        assertEquals("010", decision!!.bellCodeToPlay)

        // Starting at the final rowIndex = 5 ("013" 2교시 종료령) creates a non-zero single countdown and rings 013
        val lastPlan = CsatSequenceEngine.resolveSequenceRowStartPlan(zeroIntervalCfg, 5)
        assertNotNull(lastPlan)
        assertTrue(lastPlan!!.isTemporaryStartPoint)
        assertTrue(lastPlan.preset.totalSec >= 180)
        val lastFired = mutableSetOf<Int>()
        CsatSequenceEngine.markPriorStepsFired(
            preset = lastPlan.preset,
            targetElapsedSec = lastPlan.elapsedSec,
            targetStepIndex = lastPlan.stepIndex,
            includeTargetStep = false,
            firedStepIndices = lastFired
        )
        val lastDecision = CsatSequenceEngine.evaluateDueCues(
            preset = lastPlan.preset,
            elapsedSec = lastPlan.elapsedSec,
            firedStepIndices = lastFired,
            preferredStepIndex = lastPlan.stepIndex
        )
        assertEquals("013", lastDecision?.bellCodeToPlay)
    }

    @Test
    fun `english listening stop rule triggers on 3rd period end bell and any non-3rd period stage`() {
        val preset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)

        // 017 (3교시 종료 10분 전) -> shouldStopEnglish == false (listening or exam still in 3교시)
        val idx017 = preset.steps.indexOfFirst { it.nodeId == "017" }
        val fired017 = mutableSetOf<Int>()
        CsatSequenceEngine.markPriorStepsFired(preset, preset.steps[idx017].offsetSec, idx017, false, fired017)
        val dec017 = CsatSequenceEngine.evaluateDueCues(preset, preset.steps[idx017].offsetSec, fired017, idx017)
        assertFalse(dec017!!.shouldStopEnglish)
        assertEquals("017", dec017.bellCodeToPlay)

        // 018 (3교시 종료령) -> shouldStopEnglish == true
        val idx018 = preset.steps.indexOfFirst { it.nodeId == "018" }
        val fired018 = mutableSetOf<Int>()
        CsatSequenceEngine.markPriorStepsFired(preset, preset.steps[idx018].offsetSec, idx018, false, fired018)
        val dec018 = CsatSequenceEngine.evaluateDueCues(preset, preset.steps[idx018].offsetSec, fired018, idx018)
        assertTrue(dec018!!.shouldStopEnglish)
        assertEquals("018", dec018.bellCodeToPlay)
    }

    @Test
    fun `legacy v2 config migration remaps shifted bell IDs to v3 accurately`() {
        // In v2, ["007", "008", "009", "010", "011"] represented 2교시 수학 예비·준비·본령·10분전·종료령
        val legacyV2Math = CsatSequenceConfig(
            selectedIds = listOf("007", "008", "009", "010", "011"),
            intervalSecMap = mapOf("008->009" to 180),
            mutedIds = listOf("007")
        )
        val migrated = CsatSequenceEngine.migrateLegacyV2Config(legacyV2Math)
        assertEquals(listOf("009", "010", "011", "012", "013"), migrated.selectedIds)
        assertEquals(180, migrated.intervalSecMap["010->011"])
        assertEquals(listOf("009"), migrated.mutedIds)

        // Old v2 untouched default config upgrades to full 38-node v3 default config
        val legacyDefault = CsatSequenceConfig(
            selectedIds = listOf(
                "001", "002", "003", "004", "005", "006", "007", "008",
                "009", "010", "011", "012", "013", "014", "ENG_1307", "015",
                "016", "017", "018", "019", "020", "021", "022", "023",
                "024", "025", "026", "027", "028", "029", "030", "031"
            )
        )
        assertEquals(
            CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG.selectedIds,
            CsatSequenceEngine.migrateLegacyV2Config(legacyDefault).selectedIds
        )
    }

    @Test
    fun `bell audio filename matching and synthesized chime mapping never cross-collide`() {
        assertTrue(CsatAudioController.matchesBellCodeFileName("010 1025 2교시 준비령.m4a", "010", "010 1025 2교시 준비령"))
        assertTrue(CsatAudioController.matchesBellCodeFileName("010_1025_2교시_준비령.m4a", "010", "010 1025 2교시 준비령"))
        assertTrue(CsatAudioController.matchesBellCodeFileName("[010] 수학 준비령.mp3", "010", "010 1025 2교시 준비령"))
        assertFalse(CsatAudioController.matchesBellCodeFileName("002 0810 1교시 입실완료.m4a", "010", "010 1025 2교시 준비령"))
        assertFalse(CsatAudioController.matchesBellCodeFileName("008 1015 2교시 입실.m4a", "010", "010 1025 2교시 준비령"))
        assertFalse(CsatAudioController.matchesBellCodeFileName("0010_custom.m4a", "001", "001 0805 1교시 입실준비"))

        assertArrayEquals(
            doubleArrayOf(523.25, 659.25, 783.99, 1046.50),
            CsatSequenceEngine.resolveChimeNotesForBell("011"),
            0.01
        )
        assertArrayEquals(
            doubleArrayOf(783.99, 659.25, 587.33, 523.25),
            CsatSequenceEngine.resolveChimeNotesForBell("013"),
            0.01
        )
        assertArrayEquals(
            doubleArrayOf(659.25, 523.25, 587.33, 392.00),
            CsatSequenceEngine.resolveChimeNotesForBell("010"),
            0.01
        )
    }

    @Test
    fun `quick templates and combo density filters produce valid sequences without false warnings`() {
        val base = CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG
        listOf("all", "core_kmi", "kor_4", "eng_listen", "all_core").forEach { tpl ->
            val cfg = CsatSequenceEngine.applyQuickTemplate(tpl, base)
            val analysis = CsatSequenceEngine.analyzeSequenceConfig(cfg)
            val warnCodes = analysis.diagnostics.filter { it.level == "warn" }.map { it.code }
            assertTrue("Unexpected warnings in template $tpl: $warnCodes", warnCodes.isEmpty())
        }

        // Verify min density includes 본령·듣기·종료전·종료 across all groups including 031 and 037
        val minAll = CsatSequenceEngine.buildComboConfig(
            selectedGroups = setOf("kor", "math", "eng", "hist", "inq", "lang"),
            inquiryCount = 2,
            density = "min",
            keepIntervalsFrom = null
        )
        assertTrue("031" in minAll.selectedIds)
        assertTrue("037" in minAll.selectedIds)
        assertTrue("ENG_1307" in minAll.selectedIds)
        assertFalse("008" in minAll.selectedIds)
        assertFalse("010" in minAll.selectedIds)
    }

    @Test
    fun `all 37 bundled bell audio files and exam hall sprites exist and map uniquely without bundling english listening`() {
        val candidates = listOf(
            java.io.File("src/main/assets"),
            java.io.File("app/src/main/assets")
        )
        val assetsRoot = candidates.firstOrNull { it.isDirectory }
        assertNotNull("Assets root directory must exist", assetsRoot)

        val bellsDir = java.io.File(assetsRoot!!, "csat_bells")
        assertTrue("csat_bells directory must exist", bellsDir.isDirectory)
        val bellFiles = bellsDir.list()?.toList().orEmpty()
        assertEquals("Exactly 37 bell audio files must be bundled", 37, bellFiles.size)

        val normalizedBellFiles = bellFiles.map {
            java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC)
        }
        CsatEmbeddedData.BELLS.forEach { bell ->
            val expectedExactName = java.text.Normalizer.normalize(bell.file, java.text.Normalizer.Form.NFC)
            assertTrue(
                "Exact canonical filename '${bell.file}' must exist in csat_bells",
                expectedExactName in normalizedBellFiles
            )
            val expectedBase = bell.file.substringBeforeLast('.')
            val matches = bellFiles.filter { fileName ->
                CsatAudioController.matchesBellCodeFileName(fileName, bell.code, expectedBase)
            }
            assertEquals("Bell code ${bell.code} must match exactly 1 bundled file", 1, matches.size)
            val fileObj = java.io.File(bellsDir, matches.single())
            assertTrue("Bundled bell ${fileObj.name} must be non-empty", fileObj.length() > 1024L)
            fileObj.inputStream().use { ins ->
                val header = ins.readNBytes(12)
                assertEquals("Must read 12-byte MP4/M4A header for ${fileObj.name}", 12, header.size)
                val boxType = String(header, 4, 4, Charsets.US_ASCII)
                assertEquals("File ${fileObj.name} must be a valid MP4/M4A container (ftyp)", "ftyp", boxType)
            }
        }

        // English listening (ENG_1307) must NOT be bundled inside csat_bells
        assertFalse(
            "English listening must remain user-selected and not bundled",
            bellFiles.any { it.contains("ENG", ignoreCase = true) || it.contains("1307") }
        )

        val examHallDir = java.io.File(assetsRoot, "exam_hall")
        assertTrue("paper_sprite.mp3 must exist", java.io.File(examHallDir, "paper_sprite.mp3").length() > 50_000L)
        assertTrue("pencil_sprite.mp3 must exist", java.io.File(examHallDir, "pencil_sprite.mp3").length() > 50_000L)
    }

    @Test
    fun `exam hall simulation schedule, prepare inspection, and contiguous main-warn timer sync work accurately`() {
        val defaultSettings = com.example.ui.screens.timer.CsatExamHallSettings()
        val korSched = com.example.ui.screens.timer.CsatExamHallSimulation.buildMainSchedule("kor", defaultSettings)
        assertEquals("kor", korSched.subjectKey)
        assertEquals(80, korSched.durationMin)
        assertEquals(27, korSched.otherSeats.size)
        val mySeatIdx = defaultSettings.mySeatRow * 4 + defaultSettings.mySeatCol
        assertFalse("My seat must never appear in otherSeats", mySeatIdx in korSched.otherSeats)
        val korSchedRepeat = com.example.ui.screens.timer.CsatExamHallSimulation.buildMainSchedule("kor", defaultSettings)
        assertEquals("Deterministic schedule for seed 2027 Korean 27 students", korSched.totalTurns, korSchedRepeat.totalTurns)
        assertTrue("Post-surge Korean totalTurns must exceed legacy baseline 412", korSched.totalTurns > 412)

        // Prepare-bell 파본검사 window must stay strictly inside [0, prepareDurationSec - 2.0]
        val prepSched = com.example.ui.screens.timer.CsatExamHallSimulation.buildPrepareSchedule(300.0, defaultSettings)
        assertTrue(prepSched.events.isNotEmpty())
        assertTrue(prepSched.windowStartSec >= 120.0)
        assertTrue(prepSched.windowEndSec <= 298.0)
        prepSched.events.forEach { ev ->
            assertTrue(ev.timeSec in prepSched.windowStartSec..prepSched.windowEndSec)
        }

        // Verify running timer sync across full timetable: entry/prelim -> QUIET, prep -> PREPARE, main+warn -> contiguous MAIN, end -> QUIET
        val fullPreset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
        val prelimStep = fullPreset.steps.first { it.nodeId == "003" }
        val prepStep = fullPreset.steps.first { it.nodeId == "004" }
        val mainStep = fullPreset.steps.first { it.nodeId == "005" }
        val warnStep = fullPreset.steps.first { it.nodeId == "006" }
        val endStep = fullPreset.steps.first { it.nodeId == "007" }

        val prelimTarget = com.example.ui.screens.timer.CsatExamHallSimulation.resolveRunningSyncTarget(
            fullPreset, prelimStep.offsetSec + 10.0
        )
        assertEquals(com.example.ui.screens.timer.CsatExamHallSyncPhase.QUIET, prelimTarget.phase)

        val prepTarget = com.example.ui.screens.timer.CsatExamHallSimulation.resolveRunningSyncTarget(
            fullPreset, prepStep.offsetSec + 135.0
        )
        assertEquals(com.example.ui.screens.timer.CsatExamHallSyncPhase.PREPARE, prepTarget.phase)
        assertEquals(135.0, prepTarget.elapsedSec, 0.01)

        val mainTarget = com.example.ui.screens.timer.CsatExamHallSimulation.resolveRunningSyncTarget(
            fullPreset, mainStep.offsetSec + 600.0
        )
        val warnTarget = com.example.ui.screens.timer.CsatExamHallSimulation.resolveRunningSyncTarget(
            fullPreset, warnStep.offsetSec + 120.0
        )
        assertEquals(com.example.ui.screens.timer.CsatExamHallSyncPhase.MAIN, mainTarget.phase)
        assertEquals(com.example.ui.screens.timer.CsatExamHallSyncPhase.MAIN, warnTarget.phase)
        assertEquals("main and warn must share the exact same continuous blockKey", mainTarget.blockKey, warnTarget.blockKey)
        assertEquals(4320.0, warnTarget.elapsedSec, 0.01) // 70m (4200s) + 2m (120s) = 4320s

        val endTarget = com.example.ui.screens.timer.CsatExamHallSimulation.resolveRunningSyncTarget(
            fullPreset, endStep.offsetSec + 5.0
        )
        assertEquals(com.example.ui.screens.timer.CsatExamHallSyncPhase.QUIET, endTarget.phase)
    }

    @Test
    fun `exam hall page-turning surges to 1_5x to 2_0x baseline during 10m to 5m remaining across all subjects`() {
        val defaultSettings = com.example.ui.screens.timer.CsatExamHallSettings()
        listOf("kor", "math", "eng", "his", "inq", "lang2").forEach { subjKey ->
            val sched = com.example.ui.screens.timer.CsatExamHallSimulation.buildMainSchedule(subjKey, defaultSettings)
            val durMin = sched.durationMin
            val startMin = durMin - 10
            val endMin = durMin - 5
            val startSec = startMin * 60.0
            val endSec = endMin * 60.0

            val windowTurns = sched.events.count {
                (it.kind == "turn" || it.kind == "flip") && it.timeSec >= startSec && it.timeSec < endSec
            }
            val otherTurns = sched.events.count {
                (it.kind == "turn" || it.kind == "flip") && (it.timeSec < startSec || it.timeSec >= endSec)
            }
            val windowRate = windowTurns.toDouble() / 5.0
            val baselineRate = otherTurns.toDouble() / (durMin - 5).toDouble()
            val ratio = windowRate / baselineRate

            assertTrue(
                "Subject $subjKey 10m..5m ratio=$ratio (window=$windowTurns, other=$otherTurns) must be within 1.5x..2.0x",
                ratio in 1.5..2.0
            )
        }
    }

    @Test
    fun `stopwatch elapsed and wall-clock hms formatters output expected patterns`() {
        assertEquals("00:00", CsatSequenceEngine.formatElapsedClock(0.0))
        assertEquals("00:09", CsatSequenceEngine.formatElapsedClock(9.9))
        assertEquals("05:42", CsatSequenceEngine.formatElapsedClock(342.4))
        assertEquals("1:01:05", CsatSequenceEngine.formatElapsedClock(3665.0))

        assertEquals("00:00.00", CsatSequenceEngine.formatSplitClock(0.0))
        assertEquals("00:12.45", CsatSequenceEngine.formatSplitClock(12.45))
        assertEquals("05:42.08", CsatSequenceEngine.formatSplitClock(342.08))
        assertEquals("1:01:05.30", CsatSequenceEngine.formatSplitClock(3665.3))

        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 8)
            set(java.util.Calendar.MINUTE, 40)
            set(java.util.Calendar.SECOND, 5)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        assertEquals("08:40:05", CsatSequenceEngine.formatWallClockHms(cal.timeInMillis))
    }

    @Test
    fun `backup helper strips deprecated screen keys and syncs exam hall enabled state`() {
        val rawApp = mapOf<String, Any?>(
            "themeMode" to 99.0,
            "defaultVolume" to 1.5,
            "active_tab_index" to 2,
            "last_selected_group_id" to 7L,
            "dev_quick_nav_order" to "0,2",
            "developer_mode_enabled" to true,
            "gestureSearchEnabled" to false
        )
        val normalizedNoDev = com.example.data.backup.settings.SettingsKeyRegistry.normalizeForTest(
            com.example.data.repository.AppSettingsRepository.PREFS_NAME,
            rawApp
        )
        assertEquals(2, normalizedNoDev["themeMode"])
        assertEquals(1.0f, normalizedNoDev["defaultVolume"])
        assertFalse(normalizedNoDev.containsKey("developer_mode_enabled"))
        assertEquals(false, normalizedNoDev["gestureSearchEnabled"])
        assertFalse(normalizedNoDev.containsKey("active_tab_index"))
        assertFalse(normalizedNoDev.containsKey("last_selected_group_id"))
        assertFalse(normalizedNoDev.containsKey("dev_quick_nav_order"))

        val rawCsat = mapOf<String, Any?>(
            "themePref" to "light",
            "bellVolume" to 0.85,
            "examHallSettings" to """{"enabled":true,"volume":65}""",
            "englishAudioUri" to "content://non-portable/uri"
        )
        val normalizedCsat = com.example.data.backup.settings.SettingsKeyRegistry.normalizeForTest(
            com.example.ui.screens.timer.CsatTimerViewModel.PREFS_NAME,
            rawCsat
        )
        assertEquals("light", normalizedCsat["themePref"])
        assertEquals(0.85f, normalizedCsat["bellVolume"])
        assertEquals("""{"enabled":true,"volume":65}""", normalizedCsat["examHallSettings"])
        assertFalse("Device-bound SAF URI must be stripped from portable backup", normalizedCsat.containsKey("englishAudioUri"))
    }

    @Test
    fun `remaining display window skips warn bells and counts to end bell then next scheduled bell`() {
        val fullPreset = CsatSequenceEngine.buildCustomSequencePreset(CsatEmbeddedData.DEFAULT_SEQUENCE_CONFIG)
        val steps = fullPreset.steps

        fun idxOf(nodeId: String) = steps.indexOfFirst { it.nodeId == nodeId }

        // 1. 입실/예비령/준비령은 기존과 동일하게 바로 다음 종까지 표시
        val prepWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps, idxOf("004"), fullPreset.startSec, fullPreset.endSec
        )
        assertEquals("005", prepWindow.targetNextStep?.nodeId)
        assertEquals(300.0, prepWindow.endClockSec - prepWindow.startClockSec, 0.01)

        // 2. 1교시 국어 본령(005) -> 종료 10분 전(006)을 건너뛰고 종료령(007)까지 80분(4800초) 표시
        val korMainWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps, idxOf("005"), fullPreset.startSec, fullPreset.endSec
        )
        assertEquals("007", korMainWindow.targetNextStep?.nodeId)
        assertEquals(31200.0, korMainWindow.startClockSec, 0.01) // 08:40
        assertEquals(36000.0, korMainWindow.endClockSec, 0.01)   // 10:00
        assertEquals(4800.0, korMainWindow.endClockSec - korMainWindow.startClockSec, 0.01)

        // 3. 1교시 종료 10분 전(006) 활성 구간 -> START는 본령(08:40), END는 종료령(10:00) 연속 유지
        val korWarnWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps, idxOf("006"), fullPreset.startSec, fullPreset.endSec
        )
        assertEquals("007", korWarnWindow.targetNextStep?.nodeId)
        assertEquals(31200.0, korWarnWindow.startClockSec, 0.01) // 본령 08:40 유지
        assertEquals(36000.0, korWarnWindow.endClockSec, 0.01)   // 종료령 10:00

        // 4. 1교시 종료령(007) 이후 -> 2교시 감독관 입실(008, 10:15)까지 15분(900초)
        val korEndWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps, idxOf("007"), fullPreset.startSec, fullPreset.endSec
        )
        assertEquals("008", korEndWindow.targetNextStep?.nodeId)
        assertEquals(900.0, korEndWindow.endClockSec - korEndWindow.startClockSec, 0.01)

        // 5. 3교시 영어 듣기·본령(ENG_1307, 13:07) -> 종료 10분 전(017) 건너뛰고 종료령(018, 14:20)까지 73분(4380초)
        val engListenWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            steps, idxOf("ENG_1307"), fullPreset.startSec, fullPreset.endSec
        )
        assertEquals("018", engListenWindow.targetNextStep?.nodeId)
        assertEquals(4380.0, engListenWindow.endClockSec - engListenWindow.startClockSec, 0.01)

        // 6. 4교시 한국사·탐구1·탐구2 본령 -> 종료 5분 전(warn) 건너뛰고 각 종료령까지 30분(1800초)
        for ((mainId, endId) in listOf("022" to "024", "026" to "028", "029" to "031")) {
            val w = CsatSequenceEngine.resolveRemainingDisplayWindow(
                steps, idxOf(mainId), fullPreset.startSec, fullPreset.endSec
            )
            assertEquals(endId, w.targetNextStep?.nodeId)
            assertEquals(1800.0, w.endClockSec - w.startClockSec, 0.01)
        }

        // 7. 사용자 커스텀 구성: 2교시 입실/예비령 제외(국어 004~007 + 수학 준비령 010~013) 시 종료령(007) 이후 다음 설정 종(010)까지 표시
        val customPreset = CsatSequenceEngine.buildCustomSequencePreset(
            CsatSequenceConfig(selectedIds = listOf("004", "005", "006", "007", "010", "011", "012", "013"))
        )
        val customKorEndIdx = customPreset.steps.indexOfFirst { it.nodeId == "007" }
        val customKorEndWindow = CsatSequenceEngine.resolveRemainingDisplayWindow(
            customPreset.steps, customKorEndIdx, customPreset.startSec, customPreset.endSec
        )
        assertEquals("010", customKorEndWindow.targetNextStep?.nodeId)
        assertEquals(1500.0, customKorEndWindow.endClockSec - customKorEndWindow.startClockSec, 0.01) // 10:00 -> 10:25 (25분)
    }

    @Test
    fun `stopwatch split times text export formats summary and laps cleanly for external reference`() {
        val baseCal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 24, 14, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val startMs = baseCal.timeInMillis
        val split1Ms = startMs + 12_450L
        val split2Ms = startMs + 65_800L
        val endMs = startMs + 90_000L

        val fileName = CsatSequenceEngine.buildStopwatchSplitsExportFileName(startMs)
        assertEquals("csat_split_times_20261124_140500.txt", fileName)

        val splits = listOf(
            com.example.ui.screens.timer.CsatStopwatchSplit(
                index = 1,
                splitElapsedSec = 12.45,
                totalElapsedSec = 12.45,
                recordedEpochMs = split1Ms
            ),
            com.example.ui.screens.timer.CsatStopwatchSplit(
                index = 2,
                splitElapsedSec = 53.35,
                totalElapsedSec = 65.80,
                recordedEpochMs = split2Ms
            )
        )
        val text = CsatSequenceEngine.buildStopwatchSplitsExportText(
            splits = splits,
            startEpochMs = startMs,
            endEpochMs = endMs,
            currentElapsedSec = 90.0,
            exportedAtLabel = "2026-11-24 14:06:30",
            isKorean = true
        )
        assertTrue(text.contains("수능타임 스톱워치 구간 기록 (Split times)"))
        assertTrue(text.contains("시작 시각: 14:05:00"))
        assertTrue(text.contains("종료/일시정지 시각: 14:06:30"))
        assertTrue(text.contains("총 경과 시간: 01:30.00"))
        assertTrue(text.contains("기록 개수: 2개"))
        assertTrue(text.contains("#01 | 구간 +00:12.45 | 누적 00:12.45 | 기록 시각 14:05:12"))
        assertTrue(text.contains("#02 | 구간 +00:53.35 | 누적 01:05.80 | 기록 시각 14:06:05"))
    }
}
