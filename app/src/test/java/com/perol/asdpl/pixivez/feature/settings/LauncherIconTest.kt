package com.perol.asdpl.pixivez.feature.settings

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LauncherIconTest {
    @Test
    fun untouchedAliasesShowTheManifestDefault() {
        assertEquals(LauncherIcon.PURE, LauncherIcon.current { PackageManager.COMPONENT_ENABLED_STATE_DEFAULT })
    }

    @Test
    fun explicitlyEnabledAliasWins() {
        val current =
            LauncherIcon.current {
                when (it) {
                    LauncherIcon.PURE -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    LauncherIcon.TRIANGLE -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
            }
        assertEquals(LauncherIcon.TRIANGLE, current)
    }

    @Test
    fun noEnabledAliasShowsNothing() {
        assertNull(LauncherIcon.current { PackageManager.COMPONENT_ENABLED_STATE_DISABLED })
    }

    @Test
    fun aliasesMatchTheManifest() {
        val android = "http://schemas.android.com/apk/res/android"
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val aliases = factory.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml")).getElementsByTagName("activity-alias")
        val manifest =
            (0 until aliases.length).associate { index ->
                val alias = aliases.item(index) as Element
                alias.getAttributeNS(android, "name").removePrefix(".") to alias.getAttributeNS(android, "enabled").toBoolean()
            }
        assertEquals(manifest, LauncherIcon.entries.associate { it.alias to it.enabledByDefault })
    }
}
