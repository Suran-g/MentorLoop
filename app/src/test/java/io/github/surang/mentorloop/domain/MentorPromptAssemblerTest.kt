package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.DEFAULT_SAFETY_BOUNDARIES
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.prompt.MentorPromptAssembler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MentorPromptAssemblerTest {
    private val fixedNow = LocalDateTime.of(2026, 12, 20, 8, 10)
    private val fixedZone = ZoneId.of("Asia/Shanghai")

    @Test
    fun assembledPromptContainsStructuredFieldsSampleMessagesIdentityNoteAndSafety() {
        val profile = MentorPresets.blank().copy(
            name = "测试导师",
            relationship = "学习伙伴",
            personality = "冷静、耐心",
            strictness = 5,
            speakingStyle = "先提问，再给具体下一步",
            catchphrases = "先完成五分钟\n今天也算赢",
            bannedWords = "废物\n笨蛋",
            sampleMessages = "先别慌，我们拆成三步。\n你卡住的地方，我们一起看看。",
            identityNote = "如果被问到，就说你是我的学习搭档。",
        )

        val prompt = MentorPromptAssembler.assemble(profile, fixedNow, fixedZone)

        listOf(
            "【基础行为】",
            "【人格】",
            "测试导师",
            "学习伙伴",
            "冷静、耐心",
            "严格度：5 / 5",
            "先提问，再给具体下一步",
            "先完成五分钟",
            "今天也算赢",
            "废物",
            "笨蛋",
            "先别慌，我们拆成三步。",
            "你卡住的地方，我们一起看看。",
            "【身份说明】",
            "如果被问到，就说你是我的学习搭档。",
            "【安全边界】",
            "不羞辱",
            "焦虑",
            "医疗",
            "法律",
            "2026-12-20 08:10",
            "Asia/Shanghai",
        ).forEach { expected ->
            assertTrue("Prompt should contain structural value: $expected", prompt.contains(expected))
        }
    }

    @Test
    fun noHardCodedAiIdentityRuleAndIdentityNoteIsOptional() {
        val withoutNote = MentorPresets.strictCoach()
        assertTrue(withoutNote.identityNote.isEmpty())

        val prompt = MentorPromptAssembler.assemble(withoutNote, fixedNow, fixedZone)
        assertFalse(prompt.contains("【身份说明】"))
        val lowercase = prompt.lowercase()
        listOf(
            "承认",
            "否认",
            "不是真人",
            "人工智能",
            "语言模型",
            "ai助手",
        ).forEach { forbidden ->
            assertFalse(
                "Prompt must not hard-code an identity rule containing '$forbidden'",
                lowercase.contains(forbidden),
            )
        }
        val standaloneAi = Regex("(?<![A-Za-z])AI(?![A-Za-z])", RegexOption.IGNORE_CASE)
        assertFalse(
            "Prompt must not contain a hard-coded AI identity rule",
            standaloneAi.containsMatchIn(prompt),
        )

        val withNote = withoutNote.copy(identityNote = "如果被问到，就说你是我的学习搭档。")
        val promptWithNote = MentorPromptAssembler.assemble(withNote, fixedNow, fixedZone)
        assertTrue(promptWithNote.contains("【身份说明】"))
        assertTrue(promptWithNote.contains("如果被问到，就说你是我的学习搭档。"))
    }

    @Test
    fun rawPromptOverrideReplacesStructuredPersonaAndClearingRestoresIt() {
        val profile = MentorPresets.gentleSenior().copy(
            name = "保留的名字",
            sampleMessages = "保留的示例消息",
            identityNote = "保留的身份说明",
            safetyBoundaries = "自定义边界一\n自定义边界二",
            rawPromptOverride = "这是高级覆盖的人格指令。",
        )

        val overridden = MentorPromptAssembler.assemble(profile, fixedNow, fixedZone)
        assertTrue(overridden.contains("这是高级覆盖的人格指令。"))
        assertTrue(overridden.contains("自定义边界一"))
        assertTrue(overridden.contains("自定义边界二"))
        assertFalse(overridden.contains("保留的名字"))
        assertFalse(overridden.contains("保留的示例消息"))
        assertFalse(overridden.contains("保留的身份说明"))

        val cleared = MentorPromptAssembler.assemble(
            profile.copy(rawPromptOverride = ""),
            fixedNow,
            fixedZone,
        )
        assertFalse(cleared.contains("这是高级覆盖的人格指令。"))
        assertTrue(cleared.contains("保留的名字"))
        assertTrue(cleared.contains("保留的示例消息"))
        assertTrue(cleared.contains("保留的身份说明"))
        assertTrue(cleared.contains("自定义边界一"))
        assertTrue(cleared.contains("自定义边界二"))
        // Clearing the override never mutates the structured fields stored in the profile.
        assertEquals("保留的名字", profile.name)
        assertEquals("保留的示例消息", profile.sampleMessages)
    }

    @Test
    fun builtInPresetsShareSafeDefaultsAndBlankPersonaStartsEmpty() {
        val names = mutableSetOf<String>()
        MentorPresets.builtInOrigins.forEach { origin ->
            val preset = MentorPresets.preset(origin)
            assertEquals(origin, preset.presetOrigin)
            assertTrue(preset.name.isNotBlank())
            assertTrue(preset.relationship.isNotBlank())
            assertTrue(preset.personality.isNotBlank())
            assertTrue(preset.strictness in 1..5)
            assertTrue(preset.speakingStyle.isNotBlank())
            assertTrue(preset.catchphrases.isNotBlank())
            assertTrue(preset.bannedWords.isNotBlank())
            assertTrue(preset.sampleMessages.isNotBlank())
            assertTrue(preset.identityNote.isEmpty())
            assertTrue(preset.rawPromptOverride.isEmpty())
            assertEquals(DEFAULT_SAFETY_BOUNDARIES, preset.safetyBoundaries)
            names += preset.name

            val prompt = MentorPromptAssembler.assemble(preset, fixedNow, fixedZone)
            assertTrue(prompt.contains("【安全边界】"))
            assertTrue(prompt.contains("不羞辱"))
            assertTrue(prompt.contains("焦虑"))
            assertTrue(prompt.contains("医疗"))
            assertTrue(prompt.contains("法律"))
            assertFalse(prompt.contains("承认"))
            assertFalse(prompt.contains("否认"))
            assertFalse(
                Regex("(?<![A-Za-z])AI(?![A-Za-z])", RegexOption.IGNORE_CASE).containsMatchIn(prompt),
            )
        }
        assertEquals(3, names.size)

        val blank = MentorPresets.blank()
        assertEquals(MentorPresetOrigin.Custom, blank.presetOrigin)
        assertTrue(blank.name.isEmpty())
        assertTrue(blank.relationship.isEmpty())
        assertTrue(blank.personality.isEmpty())
        assertEquals(3, blank.strictness)
        assertTrue(blank.speakingStyle.isEmpty())
        assertTrue(blank.catchphrases.isEmpty())
        assertTrue(blank.bannedWords.isEmpty())
        assertTrue(blank.sampleMessages.isEmpty())
        assertTrue(blank.identityNote.isEmpty())
        assertTrue(blank.rawPromptOverride.isEmpty())
        assertEquals(DEFAULT_SAFETY_BOUNDARIES, blank.safetyBoundaries)

        val blankPrompt = MentorPromptAssembler.assemble(blank, fixedNow, fixedZone)
        assertTrue(blankPrompt.contains("【基础行为】"))
        assertTrue(blankPrompt.contains("【安全边界】"))
        assertFalse(blankPrompt.contains(MentorPresets.strictCoach().name))
    }
}
