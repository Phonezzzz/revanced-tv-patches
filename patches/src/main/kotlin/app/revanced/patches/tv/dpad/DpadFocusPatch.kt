package app.revanced.patches.tv.dpad

import app.revanced.patcher.definingClass
import app.revanced.patcher.extensions.addInstructions
import app.revanced.patcher.gettingFirstMethodDeclaratively
import app.revanced.patcher.name
import app.revanced.patcher.parameterTypes
import app.revanced.patcher.patch.BytecodePatchContext
import app.revanced.patcher.patch.bytecodePatch
import app.revanced.patcher.returnType

/**
 * The descriptor of YouTube's main activity.
 */
private const val YOUTUBE_MAIN_ACTIVITY_DESCRIPTOR =
    "Lcom/google/android/apps/youtube/app/watchwhile/MainActivity;"

/**
 * The descriptor of the extension entry point that implements D-pad navigation.
 */
private const val TV_KEY_HANDLER_DESCRIPTOR =
    "Lapp/revanced/extension/tv/TvKeyHandler;"

private val BytecodePatchContext.mainActivityDispatchKeyEvent by gettingFirstMethodDeclaratively {
    name("dispatchKeyEvent")
    definingClass(YOUTUBE_MAIN_ACTIVITY_DESCRIPTOR)
    returnType("Z")
    parameterTypes("Landroid/view/KeyEvent;")
}

/**
 * Adds a TV D-pad navigation layer to YouTube.
 *
 * The stock mobile app treats remote D-pad keys as page-scroll input. This patch injects a call to
 * the bundled TV extension at the very start of `dispatchKeyEvent`, before YouTube's own key
 * handler can consume the event. The extension moves logical focus on directional keys, activates
 * the focused view on CENTER/ENTER and leaves every other key (including BACK) untouched.
 */
@Suppress("unused")
val dpadFocusPatch = bytecodePatch(
    name = "Android TV D-pad navigation",
    description = "Adds logical D-pad focus navigation, D-pad activation and a visible focus " +
        "indicator while preserving BACK, mouse, touch and playback behaviour.",
) {
    compatibleWith(
        // The verified working target. Additional versions can be added here as they are tested.
        "com.google.android.youtube"("20.40.45"),
    )

    extendWith("extensions/extension.rve")

    apply {
        mainActivityDispatchKeyEvent.addInstructions(
            0,
            """
                invoke-static { p0, p1 }, $TV_KEY_HANDLER_DESCRIPTOR->handleKeyEvent(Landroid/app/Activity;Landroid/view/KeyEvent;)Z
                move-result v6
                if-eqz v6, :tv_key_handler_not_consumed
                return v6
                :tv_key_handler_not_consumed
            """.trimIndent(),
        )
    }
}
