package io.github.surang.mentorloop.ui.goals

import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalTemplateKind

/**
 * Copy and defaults for the two goal templates. Template-created records are built by the
 * domain template factory as ordinary goals and todos.
 */
object GoalTemplateCatalog {
    fun templates(): List<GoalTemplateInfo> = listOf(
        GoalTemplateInfo(
            kind = GoalTemplateKind.ExamPrep,
            index = "01",
            title = "考试备考",
            description = "设定考试日期、科目与每日学习时长，自动拆分每日科目练习与每周模考。",
            meta = "考试日期 · 科目列表 · 每日学习时长 · 每周模考",
            actionLabel = "使用模板",
            defaultGoalTitle = "新的考试备考目标",
            defaultDescription = "按考试日期拆分每日科目练习，并保留每周模考。",
            defaultCategory = "考试",
            defaultPriority = GoalPriority.High,
            defaultDeadlineDays = 30,
            defaultStudyMinutes = 45,
            defaultSubjects = listOf("数学", "英语"),
        ),
        GoalTemplateInfo(
            kind = GoalTemplateKind.DailySelfStudy,
            index = "02",
            title = "每日自学",
            description = "每天留出一段固定的阅读或练习时间，完成后累计连续学习天数。",
            meta = "每日阅读或练习 · 连续天数",
            actionLabel = "使用模板",
            defaultGoalTitle = "新的每日自学计划",
            defaultDescription = "每天留出固定时间阅读或练习，完成后累计连续天数。",
            defaultCategory = "习惯",
            defaultPriority = GoalPriority.Medium,
            defaultDeadlineDays = 30,
            defaultStudyMinutes = 30,
            defaultSubjects = emptyList(),
        ),
    )
}
