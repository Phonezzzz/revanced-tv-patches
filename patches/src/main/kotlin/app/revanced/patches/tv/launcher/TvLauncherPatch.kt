package app.revanced.patches.tv.launcher

import app.revanced.patcher.patch.PatchException
import app.revanced.patcher.patch.resourcePatch
import org.w3c.dom.Element
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.logging.Logger

/**
 * The fully-qualified name of the Android TV launcher alias added by this patch.
 *
 * The alias name intentionally follows YouTube's own `Shell$*` convention. It is an
 * absolute component name, so it stays stable when the official "Change package name"
 * patch renames the application package.
 */
private const val TV_LAUNCHER_ALIAS_NAME =
    "com.google.android.youtube.app.honeycomb.Shell\$TvLauncherActivity"

/**
 * The main YouTube activity that every launcher alias targets.
 */
private const val YOUTUBE_MAIN_ACTIVITY_NAME =
    "com.google.android.apps.youtube.app.watchwhile.MainActivity"

/**
 * The bundled banner drawable resource name (without the `@drawable/` prefix).
 */
private const val TV_BANNER_RESOURCE_NAME = "revanced_tv_banner"

/**
 * Makes the YouTube app appear in the Android TV / Google TV launcher.
 *
 * The stock mobile YouTube APK only declares `MAIN` + `LAUNCHER` intent filters,
 * which phone and tablet launchers use but the Android TV leanback launcher ignores.
 *
 * This patch:
 *   - declares `android.software.leanback` and `android.hardware.touchscreen` as not
 *     required, so the APK remains installable both on phones and on touch-less TVs;
 *   - adds a dedicated `LEANBACK_LAUNCHER` activity alias that targets the existing
 *     `MainActivity`, and
 *   - provides a 320x180 TV banner drawable.
 *
 * The mobile launcher alias is left untouched.
 */
@Suppress("unused")
val tvLauncherPatch = resourcePatch(
    name = "Android TV launcher integration",
    description = "Adds a LEANBACK_LAUNCHER activity alias, a TV banner, and " +
        "television feature declarations so the app appears in the Android TV launcher.",
) {
    compatibleWith(
        // The verified working target. Additional versions can be added here as they are tested.
        "com.google.android.youtube"("20.40.45"),
    )

    apply {
        copyTvBanner()
        val changed = document("AndroidManifest.xml").use { applyManifestChanges(it) }
        if (!changed) {
            Logger.getLogger("TvLauncherPatch")
                .warning("TV launcher alias already present; no manifest changes were made.")
        }
    }
}

/**
 * Copies the bundled 320x180 banner into the APK's `drawable-nodpi` directory.
 */
private fun app.revanced.patcher.patch.ResourcePatchContext.copyTvBanner() {
    val sourceName = "tv/banner/$TV_BANNER_RESOURCE_NAME.png"
    val stream = object {}.javaClass.classLoader.getResourceAsStream(sourceName)
        ?: throw PatchException("Bundled TV banner resource not found: $sourceName")

    stream.use { input ->
        val target = get("res/drawable-nodpi/$TV_BANNER_RESOURCE_NAME.png", false)
        target.parentFile?.mkdirs()
        Files.copy(input, target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}

/**
 * Applies the manifest changes required for Android TV launcher visibility.
 *
 * @return `true` when the manifest was modified, `false` when the TV alias already existed.
 */
internal fun applyManifestChanges(document: org.w3c.dom.Document): Boolean {
    val manifest = document.documentElement

    addOptionalFeature(manifest, "android.software.leanback")
    addOptionalFeature(manifest, "android.hardware.touchscreen")

    val application = document.getElementsByTagName("application").item(0) as Element
    val existingTvAlias = findTvAlias(application)

    if (existingTvAlias != null) {
        return false
    }

    application.appendChild(createTvLauncherAlias(document))
    return true
}

/**
 * Adds a `uses-feature` declaration unless it is already present.
 */
internal fun addOptionalFeature(manifest: Element, featureName: String) {
    val usesFeatures = manifest.getElementsByTagName("uses-feature")
    val alreadyDeclared = (0 until usesFeatures.length)
        .map { usesFeatures.item(it) as Element }
        .any { it.getAttribute("android:name") == featureName }

    if (!alreadyDeclared) {
        val feature = manifest.ownerDocument.createElement("uses-feature")
        feature.setAttribute("android:name", featureName)
        feature.setAttribute("android:required", "false")
        manifest.appendChild(feature)
    }
}

/**
 * Returns the existing TV launcher alias, or null when it has not been added yet.
 */
internal fun findTvAlias(application: Element): Element? {
    val aliases = application.getElementsByTagName("activity-alias")
    for (i in 0 until aliases.length) {
        val alias = aliases.item(i) as Element
        if (alias.getAttribute("android:name") == TV_LAUNCHER_ALIAS_NAME) {
            return alias
        }
    }
    return null
}

/**
 * Builds the `LEANBACK_LAUNCHER` activity alias.
 */
internal fun createTvLauncherAlias(document: org.w3c.dom.Document): Element {
    val alias = document.createElement("activity-alias").apply {
        setAttribute("android:name", TV_LAUNCHER_ALIAS_NAME)
        setAttribute("android:enabled", "true")
        setAttribute("android:exported", "true")
        setAttribute("android:targetActivity", YOUTUBE_MAIN_ACTIVITY_NAME)
        setAttribute("android:label", "@string/application_name")
        setAttribute("android:icon", "@mipmap/ic_launcher")
        setAttribute("android:banner", "@drawable/$TV_BANNER_RESOURCE_NAME")

        val intentFilter = document.createElement("intent-filter").apply {
            appendChild(
                document.createElement("action").apply {
                    setAttribute("android:name", "android.intent.action.MAIN")
                },
            )
            appendChild(
                document.createElement("category").apply {
                    setAttribute("android:name", "android.intent.category.LEANBACK_LAUNCHER")
                },
            )
        }
        appendChild(intentFilter)
    }

    return alias
}
