/*
 * Fingerprints from the sidebar patches of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.sidebar

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.checkCast
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.newInstance
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val COMMUNITY_DRAWER_SCREEN_CLASS =
    "Lcom/reddit/screens/drawer/community/CommunityDrawerScreen;"

private const val BIND_LIST_ON_VIEW_CLASS =
    $$"Lcom/reddit/screens/drawer/community/CommunityDrawerPresenter$bindListOnView$2;"

/**
 * toString() of the sidebar row with a title and an icon, such as Popular.
 */
internal object CtaItemUiModelToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    filters = listOf(
        string("CTAItemUiModel(uniqueId="),
        string(", titleResId="),
        fieldAccess(opcode = Opcode.IGET, type = "I", definingClass = "this", location = MatchAfterWithin(5))
    )
)

/**
 * Presenter method that builds the sidebar list.
 */
internal object CommunityDrawerBuildListFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    filters = listOf(
        // Field of the finished list.
        fieldAccess(
            opcode = Opcode.IPUT_OBJECT,
            definingClass = "this",
            type = "Ljava/util/List;"
        ),
        newInstance(BIND_LIST_ON_VIEW_CLASS)
    )
)

/**
 * Presenter method that handles the click of a sidebar row.
 * It casts the row to the type of [CtaItemUiModelToStringFingerprint].
 */
internal object CommunityDrawerItemClickFingerprint : Fingerprint(
    classFingerprint = CommunityDrawerBuildListFingerprint,
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "this",
            type = COMMUNITY_DRAWER_SCREEN_CLASS
        ),
        checkCast({ CtaItemUiModelToStringFingerprint.originalClassDef.type }),
        // Closes the sidebar.
        methodCall(
            definingClass = COMMUNITY_DRAWER_SCREEN_CLASS,
            returnType = "V",
            parameters = listOf()
        ),
        fieldAccess(
            $$"Lcom/reddit/navdrawer/analytics/CommunityDrawerAnalytics$Noun;->" +
                    $$"REDDIT_RULES:Lcom/reddit/navdrawer/analytics/CommunityDrawerAnalytics$Noun;"
        )
    )
)

/**
 * Activity getter of the screen class that the sidebar screen extends.
 */
internal object ScreenGetActivityFingerprint : Fingerprint(
    definingClass = "Lcom/reddit/navstack/",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Landroid/app/Activity;",
    parameters = listOf(),
    filters = listOf(
        methodCall(smali = "Landroid/app/Activity;->isDestroyed()Z"),
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            definingClass = "this",
            type = "Lcom/bluelinelabs/conductor/ScreenController;"
        )
    )
)
