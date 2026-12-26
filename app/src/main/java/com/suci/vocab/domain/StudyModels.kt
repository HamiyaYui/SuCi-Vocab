package com.suci.vocab.domain

enum class StudyMode(val label: String) {
    FLASHCARD("卡片"),
    QUIZ("选义"),
    SPELLING("拼写"),
    MATCH("连连看"),
    SCRAMBLE("拼词");

    companion object {
        fun fromCode(code: String?): StudyMode =
            entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: FLASHCARD
    }
}

enum class RecallRating(val label: String) {
    FORGOT("不认识"),
    FUZZY("模糊"),
    KNOWN("认识")
}

enum class SessionType(val label: String) {
    DAILY_MIX("今日计划"),
    NEW_ONLY("学习新词"),
    REVIEW_ONLY("到期复习"),
    MISTAKE_DRILL("错题重练"),
    WORDBOOK_PRACTICE("词库练习")
}
