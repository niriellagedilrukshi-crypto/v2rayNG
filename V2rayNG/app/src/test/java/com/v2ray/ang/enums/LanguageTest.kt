package com.v2ray.ang.enums

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LanguageTest {

    @Test
    fun fromCode_mapsCodesToCorrectLanguages() {
        assertEquals(Language.AUTO, Language.fromCode("auto"))
        assertEquals(Language.ENGLISH, Language.fromCode("en"))
        assertEquals(Language.SINHALA, Language.fromCode("si"))
        // Upstream locales are gone: NexVPN is Sinhala + English only.
        assertEquals(Language.AUTO, Language.fromCode("zh-rCN"))
        assertEquals(Language.AUTO, Language.fromCode("ru"))
        assertEquals(Language.AUTO, Language.fromCode("unknown"))
    }

    @Test
    fun fromLanguageTag_mapsLanguageTagsToCorrectLanguages() {
        assertEquals(Language.AUTO, Language.fromLanguageTag(null))
        assertEquals(Language.AUTO, Language.fromLanguageTag(""))
        assertEquals(Language.ENGLISH, Language.fromLanguageTag("en"))
        assertEquals(Language.ENGLISH, Language.fromLanguageTag("en-US"))
        assertEquals(Language.SINHALA, Language.fromLanguageTag("si"))
        assertEquals(Language.SINHALA, Language.fromLanguageTag("si-LK"))
        assertEquals(Language.AUTO, Language.fromLanguageTag("zh-CN"))
        assertEquals(Language.AUTO, Language.fromLanguageTag("ps-AF"))
    }

    @Test
    fun languageEntriesAndValues_containOnlyAutoEnglishSinhala() {
        assertEquals(listOf("auto", "English", "සිංහල"), Language.languageEntries)
        assertEquals(listOf("auto", "en", "si"), Language.languageValues)
    }
}
