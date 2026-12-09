package app.cuck.patches.instagram.shared

import app.cuck.patches.instagram.shared.Constants.EXTENSION_PATH
import app.morphe.patcher.patch.patch

/**
 * Merges the extension code into the app.
 */
internal val extensionPatch = patch {
    extendWith(EXTENSION_PATH)
}
