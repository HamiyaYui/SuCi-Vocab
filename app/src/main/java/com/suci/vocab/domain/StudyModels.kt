package com.suci.vocab.domain

enum class StudyMode(val label: String) {
    MIXED("智能混合"),
    FLASHCARD("卡片自测"),
    QUIZ("选义"),
    SCRAMBLE("拼词"),
    SPELLING("拼写");

    companion object {
        fun fromCode(code: String?): StudyMode {
            if (code.equals("MATCH", ignoreCase = true)) return MIXED
            return entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: MIXED
        }
    }
}

enum class RecallRating(val label: String) {
    FORGOT("不认识"),
    FUZZY("模糊"),
    KNOWN("认识")
}

enum class SessionType(val label: String) {
    NEW_LEARN("新学模式"),
    MIXED_REVIEW("复习巩固"),
    MISTAKE_DRILL("错题重练"),
    WORDBOOK_PRACTICE("词库练习")
}
