package app.cuck.patches.reddit.votes

import app.cuck.patches.reddit.shared.Constants.COMPATIBILITY_REDDIT
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import java.util.logging.Logger

@Suppress("unused")
val hideVoteButtonsPatch = patch(
    name = "Hide vote buttons",
    description = "Removes the upvote and downvote buttons, and the score between them, from posts, " +
            "comments, the post screen and the media viewer.",
) {
    compatibleWith(COMPATIBILITY_REDDIT)

    execute {
        // Match everything before changing anything.
        val voteButtonGroups = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            classDef.methods.filter { it.isVoteButtonGroup() }.forEach { method ->
                voteButtonGroups += classDef.type to method.name
            }
        }
        if (voteButtonGroups.isEmpty()) {
            throw PatchException("Could not find the vote buttons")
        }
        val mediaViewerVoteButtons = MediaViewerVoteButtonsFingerprint.methodOrNull
        val hasLegacyVoteView = classDefByOrNull(LEGACY_VOTE_VIEW) != null

        // The composables draw nothing if they return before they start.
        voteButtonGroups.forEach { (classType, methodName) ->
            mutableClassDefBy(classType).methods.single { method ->
                method.name == methodName && method.isVoteButtonGroup()
            }.returnBeforeStart()
        }

        if (mediaViewerVoteButtons != null) {
            mediaViewerVoteButtons.returnBeforeStart()
        } else {
            logger.warning("Could not find the vote buttons of the media viewer, they are still shown")
        }

        if (hasLegacyVoteView) {
            hideLegacyVoteView()
        } else {
            logger.warning("Reddit has no legacy vote view, nothing to hide there")
        }
    }
}

private val logger = Logger.getLogger("HideVoteButtonsPatch")

private fun MutableMethod.returnBeforeStart() = addInstructions(0, "return-void")

/**
 * Keeps the legacy vote view hidden: it hides itself once built, and stays hidden whatever
 * visibility it is given later.
 */
private fun hideLegacyVoteView() {
    mutableClassDefBy(LEGACY_VOTE_VIEW).apply {
        if (methods.any { it.name == "setVisibility" && it.parameterTypes.map(Any::toString) == listOf("I") }) {
            throw PatchException("The legacy vote view already sets its own visibility")
        }

        val superclass = superclass ?: throw PatchException("The legacy vote view has no superclass")
        addMethod(
            name = "setVisibility",
            accessFlags = listOf(AccessFlags.PUBLIC),
            returnType = "V",
            parameters = listOf("I"),
            smali = """
                const/16 p1, 0x8
                invoke-super { p0, p1 }, $superclass->setVisibility(I)V
                return-void
            """
        )

        methods.filter { it.name == "<init>" }.forEach { constructor ->
            constructor.implementation!!.instructions
                .withIndex()
                .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
                .map { (index, _) -> index }
                .reversed()
                .forEach { index ->
                    // The parameters are no longer needed once the view is built.
                    constructor.addInstructionsAtControlFlowLabel(
                        index,
                        """
                            const/16 p1, 0x8
                            invoke-virtual/range { p0 .. p1 }, $LEGACY_VOTE_VIEW->setVisibility(I)V
                        """
                    )
                }
        }
    }
}
