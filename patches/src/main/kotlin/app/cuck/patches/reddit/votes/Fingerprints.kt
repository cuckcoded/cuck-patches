/*
 * The media viewer's vote buttons are found as in the post buttons patch of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.votes

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method

/** Which way a vote button votes. Reddit's design system keeps its names. */
internal const val VOTE_BUTTON_DIRECTION = "Lcom/reddit/ui/compose/ds/VoteButtonDirection;"
internal const val VOTE_BUTTON_GROUP_SIZE = "Lcom/reddit/ui/compose/ds/VoteButtonGroupSize;"
internal const val VOTE_BUTTON_GROUP_APPEARANCE = "Lcom/reddit/ui/compose/ds/VoteButtonGroupAppearance;"

/** The vote buttons of comments and of posts in the older layouts that don't use Compose. */
internal const val LEGACY_VOTE_VIEW = "Lcom/reddit/link/ui/view/VoteViewLegacy;"

/**
 * If this is a composable of the design system that shows an upvote button, the score and a
 * downvote button: it takes the selected direction first, and the size and appearance of the group.
 * Posts, comments and the post screen all show their vote buttons with it. On Reddit 2026.40.0
 * there are two: the group, and the one the group calls to draw itself.
 */
internal fun Method.isVoteButtonGroup(): Boolean {
    val parameters = parameterTypes.map { it.toString() }
    return AccessFlags.STATIC.isSet(accessFlags) &&
            returnType == "V" &&
            implementation != null &&
            parameters.firstOrNull() == VOTE_BUTTON_DIRECTION &&
            VOTE_BUTTON_GROUP_SIZE in parameters &&
            VOTE_BUTTON_GROUP_APPEARANCE in parameters
}

/**
 * The vote buttons on the side of a post in the media viewer, which don't use the vote button group.
 */
internal object MediaViewerVoteButtonsFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("upvote_button", "downvote_button"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
                method.parameterTypes.firstOrNull()?.toString() == VOTE_BUTTON_DIRECTION
    }
)
