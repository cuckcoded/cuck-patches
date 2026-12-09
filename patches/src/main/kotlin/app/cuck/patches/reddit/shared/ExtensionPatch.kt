package app.cuck.patches.reddit.shared

import app.cuck.patches.reddit.shared.Constants.EXTENSION_PATH
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags

/**
 * Merges the extension code into the app.
 */
internal val extensionPatch = patch {
    extendWith(EXTENSION_PATH)
}

/**
 * Makes the static `isPatchIncluded()` method of an extension class return true,
 * so the extension code knows which patches were included.
 *
 * @param extensionClassType The extension class, such as `Lapp/cuck/extension/reddit/patches/Foo;`.
 */
internal fun setExtensionIsPatchIncluded(extensionClassType: String) {
    val method = mutableClassDefBy(extensionClassType).methods.firstOrNull { method ->
        method.name == "isPatchIncluded" &&
                method.returnType == "Z" &&
                method.parameterTypes.isEmpty() &&
                AccessFlags.STATIC.isSet(method.accessFlags)
    } ?: throw PatchException("Could not find $extensionClassType->isPatchIncluded()Z")

    method.returnEarly(true)
}
