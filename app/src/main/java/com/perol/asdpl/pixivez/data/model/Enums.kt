package com.perol.asdpl.pixivez.data.model

enum class Item {
    Illust,
    Manga,
    Novel,
    Ugoira,
}

enum class Restrict(
    val value: String,
) {
    PUBLIC("public"),
    PRIVATE("private"),
    ALL("all"),
}

// pixiv's illust_ai_type, in ordinal order. Since October 2022 artists answer one yes/no question ("AI-generated work")
// when posting; works posted before that, or left unanswered, report 0. pixiv has no "AI-assisted" value.
enum class AIType {
    UNSET,
    NOT_AI,
    AI_GENERATED,
}
