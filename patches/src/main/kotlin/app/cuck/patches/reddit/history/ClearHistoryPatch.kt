package app.cuck.patches.reddit.history

import app.cuck.patches.reddit.shared.Constants.COMPATIBILITY_REDDIT
import app.cuck.patches.reddit.shared.Constants.EXTENSION_PACKAGE
import app.cuck.patches.reddit.shared.setExtensionIsPatchIncluded
import app.cuck.patches.reddit.sidebar.sidebarRowsPatch
import app.morphe.patcher.patch.patch

private const val EXTENSION_CLASS = "$EXTENSION_PACKAGE/ClearHistoryPatch;"

@Suppress("unused")
val clearHistoryPatch = patch(
    name = "Clear history button",
    description = "Adds a \"Clear history\" row to the top of the left sidebar that clears " +
            "the recent searches, the recently visited communities and History > Recent.",
) {
    compatibleWith(COMPATIBILITY_REDDIT)

    dependsOn(sidebarRowsPatch)

    execute {
        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
