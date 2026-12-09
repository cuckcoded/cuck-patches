package app.cuck.patches.instagram.share

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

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
 * On Instagram 439 it is `A0e(List, List, List, List, List, List, boolean)`.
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
