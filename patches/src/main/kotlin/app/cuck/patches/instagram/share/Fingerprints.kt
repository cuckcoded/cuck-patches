package app.cuck.patches.instagram.share

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Instagram's model of a person or chat to send to. Its name is not obfuscated. */
internal const val SHARE_TARGET = "Lcom/instagram/model/direct/DirectShareTarget;"

/**
 * A method of the adapter of the share sheet's grid of people. The adapter alone loads the name
 * of the view of its New group button.
 */
internal object ShareSheetGridAdapterFingerprint : Fingerprint(
    strings = listOf("direct_share_sheet_new_group_pog_view")
)

/**
 * The adapter's method that is handed the lists of people of the grid and of its other sections:
 * an instance method that takes only lists, then a boolean. The first list is the grid.
 * On Instagram 439 it is `A0e(List, List, List, List, List, List, boolean)`,
 * on Instagram 457 `A0q` with the same parameters.
 */
internal object ShareSheetGridListsFingerprint : Fingerprint(
    classFingerprint = ShareSheetGridAdapterFingerprint,
    returnType = "V",
    custom = { method, _ ->
        val parameters = method.parameterTypes.map { it.toString() }
        !AccessFlags.STATIC.isSet(method.accessFlags) &&
                parameters.size >= 4 &&
                parameters.last() == "Z" &&
                parameters.dropLast(1).all { it == "Ljava/util/List;" }
    }
)

/**
 * The adapter's method that binds the cell of a person or chat, in the grid and in the other
 * sections: an instance method that takes the view holder, then the person, and sets what a long
 * press on the cell does. On Instagram 457 it is
 * `A0C(ViewHolder, DirectShareTarget, int, int, boolean)`.
 */
internal object ShareSheetCellBindFingerprint : Fingerprint(
    classFingerprint = ShareSheetGridAdapterFingerprint,
    returnType = "V",
    custom = { method, _ ->
        val parameters = method.parameterTypes.map { it.toString() }
        !AccessFlags.STATIC.isSet(method.accessFlags) &&
                parameters.size >= 2 &&
                parameters[1] == SHARE_TARGET &&
                method.implementation?.instructions?.any { it.isSetOnLongClickListener() } == true
    }
)

/** If this is a call of `View.setOnLongClickListener(View.OnLongClickListener)`. */
internal fun Instruction.isSetOnLongClickListener(): Boolean {
    val call = (this as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return call.name == "setOnLongClickListener" &&
            call.returnType == "V" &&
            call.parameterTypes.map { it.toString() } == listOf("Landroid/view/View\$OnLongClickListener;")
}
