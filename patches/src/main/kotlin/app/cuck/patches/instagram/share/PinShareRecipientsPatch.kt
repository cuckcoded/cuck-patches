package app.cuck.patches.instagram.share

import app.cuck.patches.instagram.shared.Constants.COMPATIBILITY_INSTAGRAM
import app.cuck.patches.instagram.shared.Constants.EXTENSION_PACKAGE
import app.cuck.patches.instagram.shared.extensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val EXTENSION_CLASS = "$EXTENSION_PACKAGE/PinShareRecipientsPatch;"

private const val SET_LONG_CLICK_LISTENER = "$EXTENSION_CLASS->setRecipientLongClickListener(" +
        "Landroid/view/View;Landroid/view/View\$OnLongClickListener;)V"

@Suppress("unused")
val pinShareRecipientsPatch = patch(
    name = "Pin people on the share sheet",
    description = "Long-press someone in the grid of people on the share sheet of a post or reel to pin them " +
            "to the top of the grid, so you don't need to search for them.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    dependsOn(extensionPatch)

    execute {
        // Match everything before changing anything.
        val listsMethod = ShareSheetGridListsFingerprint.method
        val bindMethod = ShareSheetCellBindFingerprint.method
        val longClickSites = bindMethod.implementation!!.instructions
            .withIndex()
            .filter { (_, instruction) -> instruction.isSetOnLongClickListener() }
            .map { (index, instruction) -> index to instruction.toStaticCall() }
        if (longClickSites.isEmpty()) {
            throw PatchException("Could not find where the share sheet sets what a long press does")
        }

        // Put the pinned people first. p1 is the list of the grid.
        listsMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, $EXTENSION_CLASS->sortRecipients(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
                move-result-object p1
            """
        )

        // A cell of the grid does nothing on a long press: Instagram sets no listener, or one that
        // does nothing. Let the extension set the listener instead, which shows the pin dialog.
        // Replacing an instruction keeps the indexes, so do it before adding any.
        longClickSites.forEach { (index, call) -> bindMethod.replaceInstruction(index, call) }

        // Tell the extension which adapter and person the cell is bound to.
        // p0 is the adapter, p1 the view holder and p2 the person.
        bindMethod.addInstructions(
            0,
            "invoke-static/range { p0 .. p2 }, $EXTENSION_CLASS->onBindRecipient(" +
                    "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"
        )
    }
}

/**
 * @return The call of the extension that takes the place of a call of
 * `View.setOnLongClickListener(View.OnLongClickListener)`, with the same registers.
 */
private fun Instruction.toStaticCall() = when (this) {
    is FiveRegisterInstruction -> "invoke-static { v$registerC, v$registerD }, $SET_LONG_CLICK_LISTENER"
    is RegisterRangeInstruction ->
        "invoke-static/range { v$startRegister .. v${startRegister + registerCount - 1} }, $SET_LONG_CLICK_LISTENER"

    else -> throw PatchException("Unexpected call of setOnLongClickListener: $opcode")
}
