/*
 * Fingerprints from the flair patches of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.nsfw

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.string

/**
 * Processes each page of the modern feeds: gets the feed type and the feed elements of the page.
 */
internal object FeedElementProcessorFingerprint : Fingerprint(
    returnType = "Lkotlin/Pair;",
    parameters = listOf(
        "Lcom/reddit/feeds/data/FeedType;",
        "Ljava/util/List;",
        "Ljava/util/List;"
    ),
    filters = listOf(
        methodCall(
            smali = "Lkotlin/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V"
        )
    )
)

/**
 * toString() of the feed element that shows the indicators of a post, such as NSFW and spoiler.
 * The base class of all feed elements is its superclass.
 */
internal object IndicatorsElementToStringFingerprint : Fingerprint(
    name = "toString",
    parameters = listOf(),
    returnType = "Ljava/lang/String;",
    filters = listOf(
        string("IndicatorsElement(linkId=")
    )
)
