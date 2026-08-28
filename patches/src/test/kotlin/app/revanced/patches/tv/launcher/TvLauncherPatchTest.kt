package app.revanced.patches.tv.launcher

import org.w3c.dom.Document
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TvLauncherPatchTest {
    private val sampleManifest = """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="com.google.android.youtube">
            <application android:label="@string/application_name" android:icon="@mipmap/ic_launcher">
                <activity android:name="com.google.android.apps.youtube.app.watchwhile.MainActivity"/>
                <activity-alias
                    android:name="com.google.android.youtube.app.honeycomb.Shell${'$'}HomeActivity"
                    android:targetActivity="com.google.android.apps.youtube.app.watchwhile.MainActivity"/>
            </application>
        </manifest>
    """.trimIndent()

    @Test
    fun addsLeanbackLauncherAliasAndTelevisionFeatures() {
        val document = parseManifest(sampleManifest)

        assertTrue(applyManifestChanges(document))

        val featureNames = document.documentElement
            .getElementsByTagName("uses-feature")
            .elementNames("android:name")
            .toSet()

        assertTrue("android.software.leanback" in featureNames)
        assertTrue("android.hardware.touchscreen" in featureNames)

        val alias = assertNotNull(
            findTvAlias(document.getElementsByTagName("application").item(0) as Element),
        )

        assertEquals(
            "com.google.android.youtube.app.honeycomb.Shell${'$'}TvLauncherActivity",
            alias.getAttribute("android:name"),
        )
        assertEquals(
            "com.google.android.apps.youtube.app.watchwhile.MainActivity",
            alias.getAttribute("android:targetActivity"),
        )
        assertEquals("@drawable/revanced_tv_banner", alias.getAttribute("android:banner"))

        val categories = alias.getElementsByTagName("category").elementNames("android:name")
        assertTrue("android.intent.category.LEANBACK_LAUNCHER" in categories)
    }

    @Test
    fun isIdempotent() {
        val document = parseManifest(sampleManifest)

        assertTrue(applyManifestChanges(document))
        assertFalse(applyManifestChanges(document))
    }

    private fun parseManifest(xml: String): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())

    private fun org.w3c.dom.NodeList.elementNames(attribute: String): List<String> =
        (0 until length).map { index -> (item(index) as Element).getAttribute(attribute) }
}
