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

private const val SUBREDDIT_CLASS = "Lcom/reddit/domain/model/Subreddit;"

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

        // Reddit's model of a community, whose names are not obfuscated. The extension reads
        // getKindWithId() and getOver18() of it, so both must exist.
        val subredditClass = mutableClassDefBy(SUBREDDIT_CLASS)
        val getOver18Method = subredditClass.methods.firstOrNull { method ->
            method.name == "getOver18" && method.parameterTypes.isEmpty() && method.returnType == "Ljava/lang/Boolean;"
        } ?: throw PatchException("Could not find $SUBREDDIT_CLASS->getOver18()")
        subredditClass.methods.firstOrNull { method ->
            method.name == "getKindWithId" && method.parameterTypes.isEmpty() && method.returnType == "Ljava/lang/String;"
        } ?: throw PatchException("Could not find $SUBREDDIT_CLASS->getKindWithId()")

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

        // Remember Reddit's own NSFW setting of each community the app reads it of. The page of a
        // community reads it, for the 18+ gate, before it shows the posts.
        getOver18Method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $EXTENSION_CLASS->onSubredditRead(Ljava/lang/Object;)V"
        )

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
