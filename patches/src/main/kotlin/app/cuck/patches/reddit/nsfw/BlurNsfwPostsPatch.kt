/*
 * The feed hook is based on the flair patches of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches/pull/3260
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.nsfw

import app.cuck.patches.reddit.shared.Constants.COMPATIBILITY_REDDIT
import app.cuck.patches.reddit.shared.Constants.EXTENSION_PACKAGE
import app.cuck.patches.reddit.shared.setExtensionIsPatchIncluded
import app.cuck.patches.reddit.sidebar.sidebarRowsPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch

private const val EXTENSION_CLASS = "$EXTENSION_PACKAGE/BlurNsfwPatch;"

private const val FEED_ELEMENT_INTERFACE = $$"$$EXTENSION_PACKAGE/BlurNsfwPatch$FeedElement;"

@Suppress("unused")
val blurNsfwPostsPatch = patch(
    name = "Blur NSFW posts outside NSFW communities",
    description = "Blurs the media of NSFW posts everywhere except on the pages of NSFW communities. " +
            "Adds an \"NSFW filter\" row to the top of the left sidebar to turn the blur on or off.",
) {
    compatibleWith(COMPATIBILITY_REDDIT)

    dependsOn(sidebarRowsPatch)

    execute {
        // Match both fingerprints before changing anything.
        val processorMethod = FeedElementProcessorFingerprint.method
        val feedElementType = IndicatorsElementToStringFingerprint.originalClassDef.superclass
            ?: throw PatchException("Could not find the base class of the feed elements")

        // Mark the base class of all feed elements, so the extension can find the elements
        // that a post holds without knowing their obfuscated classes.
        mutableClassDefBy(feedElementType).interfaces.add(FEED_ELEMENT_INTERFACE)

        // Blur the NSFW posts of each page of the modern feeds. p1 is the feed type and p2 the feed elements.
        processorMethod.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p2 }, $EXTENSION_CLASS->filterFeedElements(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
                move-result-object p2
            """
        )

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
