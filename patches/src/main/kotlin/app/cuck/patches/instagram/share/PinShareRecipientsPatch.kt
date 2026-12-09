package app.cuck.patches.instagram.share

import app.cuck.patches.instagram.shared.Constants.COMPATIBILITY_INSTAGRAM
import app.cuck.patches.instagram.shared.Constants.EXTENSION_PACKAGE
import app.cuck.patches.instagram.shared.extensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "$EXTENSION_PACKAGE/PinShareRecipientsPatch;"

/** Instagram's model of a person or chat to send to. Its name is not obfuscated. */
private const val SHARE_TARGET = "Lcom/instagram/model/direct/DirectShareTarget;"

private const val VIEW = "Landroid/view/View;"
private const val LONG_CLICK_LISTENER = "Landroid/view/View\$OnLongClickListener;"

/** The parameters of the call a long press on a person's cell makes: the cell and the person. */
private val LONG_PRESS_PARAMETERS = listOf(VIEW, SHARE_TARGET)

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
        val adapterType = ShareSheetGridAdapterFingerprint.originalClassDef.type
        val listsMethod = ShareSheetGridListsFingerprint.method
        val longPressSites = findLongPressSites(adapterType)

        // Put the pinned people first. p1 is the list of the grid.
        listsMethod.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p1 }, $EXTENSION_CLASS->sortRecipients(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
                move-result-object p1
            """
        )

        // Show the pin dialog when a person is long-pressed. p0 is the listener of the cell,
        // p1 the cell and p2 the person.
        longPressSites.forEach { (classType, methodName) ->
            mutableClassDefBy(classType).methods.single { method ->
                method.name == methodName && method.isLongPressShape()
            }.addInstructions(
                0,
                "invoke-static/range { p0 .. p2 }, $EXTENSION_CLASS->onRecipientLongPressed(" +
                        "Ljava/lang/Object;${VIEW}Ljava/lang/Object;)V"
            )
        }
    }
}

/**
 * Finds the methods a long press on a person in the grid runs: the methods of the grid's listeners
 * of a cell (classes that keep the adapter) that implement a call taking (View, DirectShareTarget)
 * that a long click listener makes. On Instagram 439 the grid's cells have one such listener,
 * whose method does nothing.
 *
 * @return The class and the name of each method.
 */
private fun findLongPressSites(adapterType: String): List<Pair<String, String>> {
    // The calls long click listeners make with a cell and a person: interface and method name.
    val longPressCalls = mutableSetOf<Pair<String, String>>()
    classDefForEach { classDef ->
        if (LONG_CLICK_LISTENER !in classDef.interfaces) return@classDefForEach
        classDef.methods
            .filter { it.name == "onLongClick" }
            .forEach { method ->
                method.implementation?.instructions?.forEach { instruction ->
                    val call = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                    if (call != null && call.returnType == "V" &&
                        call.parameterTypes.map { it.toString() } == LONG_PRESS_PARAMETERS
                    ) {
                        longPressCalls += call.definingClass to call.name
                    }
                }
            }
    }
    if (longPressCalls.isEmpty()) {
        throw PatchException("Could not find the call a long press on a person makes")
    }

    val sites = mutableListOf<Pair<String, String>>()
    classDefForEach { classDef ->
        if (classDef.fields.none { it.type == adapterType }) return@classDefForEach
        classDef.methods
            .filter { method ->
                method.isLongPressShape() && longPressCalls.any { (type, name) ->
                    method.name == name && type in classDef.interfaces
                }
            }
            .forEach { sites += classDef.type to it.name }
    }
    if (sites.isEmpty()) {
        throw PatchException("Could not find what a long press on a person of the share sheet runs")
    }
    return sites
}

private fun Method.isLongPressShape() =
    returnType == "V" &&
            !AccessFlags.STATIC.isSet(accessFlags) &&
            !AccessFlags.ABSTRACT.isSet(accessFlags) &&
            implementation != null &&
            parameterTypes.map { it.toString() } == LONG_PRESS_PARAMETERS
