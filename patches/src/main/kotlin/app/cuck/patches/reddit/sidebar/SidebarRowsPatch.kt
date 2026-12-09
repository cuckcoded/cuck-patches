/*
 * Based on the "Settings in sidebar" patch of Morphe Patches:
 * https://github.com/MorpheApp/morphe-patches/pull/5334
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.cuck.patches.reddit.sidebar

import app.cuck.patches.reddit.shared.Constants.EXTENSION_PACKAGE
import app.cuck.patches.reddit.shared.extensionPatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val EXTENSION_CLASS = "$EXTENSION_PACKAGE/SidebarRows;"

private const val EXTENSION_PRESENTER_INTERFACE = $$"$$EXTENSION_PACKAGE/SidebarRows$SidebarPresenter;"

/**
 * Titles of the sidebar rows.
 */
private val strings = mapOf(
    "cuck_clear_history_title" to "Clear history",
    "cuck_nsfw_filter_title" to "NSFW filter"
)

/**
 * Icons of the sidebar rows, bundled in `reddit/drawable`.
 */
private val drawables = listOf(
    "cuck_icon_clear_history.xml",
    "cuck_icon_nsfw_filter.xml"
)

private val classLoader = object {}.javaClass.classLoader

/**
 * Adds rows to the top of the left sidebar. The extension decides which rows,
 * by the patches that were included.
 */
internal val sidebarRowsPatch = patch {
    dependsOn(extensionPatch)

    execute {
        // Resources of the rows.
        resourceXml("res/values/strings.xml", copy = false).use { xml ->
            strings.forEach { (name, text) ->
                xml.root.appendChild("string") {
                    setAttribute("name", name)
                    this.text = text
                }
            }
        }

        drawables.forEach { name ->
            val target = resourceFile("res/drawable/$name", copy = false).toPath()
            Files.createDirectories(target.parent)

            val stream = classLoader.getResourceAsStream("reddit/drawable/$name")
                ?: throw PatchException("Could not find the bundled resource $name")
            stream.use { Files.copy(it, target, StandardCopyOption.REPLACE_EXISTING) }
        }

        val ctaItemType = CtaItemUiModelToStringFingerprint.originalClassDef.type

        // Implement the extension placeholder that creates a sidebar row of the app.
        mutableClassDefBy(EXTENSION_CLASS).apply {
            val placeholder = methods.single { it.name == "createAppRow" }
            methods.remove(placeholder)

            addMethod(
                name = placeholder.name,
                accessFlags = AccessFlags.getAccessFlagsForMethod(placeholder.accessFlags).toList(),
                returnType = "Ljava/lang/Object;",
                parameters = listOf("I", "I", "J"), // Title resource id, icon resource id, unique id.
                smali = """
                    # The parameters of the constructor must be in consecutive registers.
                    new-instance v0, $ctaItemType
                    const/4 v1, 0x0 # Do not show a badge.
                    move v2, p0
                    move v3, p1
                    move-wide v4, p2
                    invoke-direct/range { v0 .. v5 }, $ctaItemType-><init>(ZIIJ)V
                    return-object v0
                """
            )
        }

        CommunityDrawerItemClickFingerprint.let {
            val screenField = it.instructionMatches[0].fieldReference
            val closeSidebarMethod = it.instructionMatches[2].methodReference

            // Add methods to the presenter, so the extension can close the sidebar and get the activity.
            it.classDef.apply {
                addPatchInterface(
                    EXTENSION_PRESENTER_INTERFACE,
                    "cuck_closeSidebar",
                    """
                        iget-object v0, p0, $screenField
                        invoke-virtual { v0 }, $closeSidebarMethod
                        return-void
                    """
                )
                addPatchInterface(
                    EXTENSION_PRESENTER_INTERFACE,
                    "cuck_getActivity",
                    """
                        iget-object v0, p0, $screenField
                        invoke-virtual { v0 }, ${ScreenGetActivityFingerprint.originalMethod}
                        move-result-object v0
                        return-object v0
                    """
                )
            }

            // Handle the clicks of the added rows.
            it.method.apply {
                val checkCastIndex = it.instructionMatches[1].index
                val rowRegister = getInstruction(checkCastIndex).registersUsed[0]

                addInstructions(
                    checkCastIndex + 1,
                    """
                        move-object/from16 t0, p0
                        move-object/from16 t1, v$rowRegister
                        invoke-static/range { t0 .. t1 }, $EXTENSION_CLASS->onRowClicked(${EXTENSION_PRESENTER_INTERFACE}Ljava/lang/Object;)Z
                        move-result t0
                        if-eqz t0, :not_handled
                        return-void
                        :not_handled
                        nop
                    """
                )
            }
        }

        // The presenter finds a clicked row by its adapter position in the list field,
        // so the rows are added before the list is written to the field.
        CommunityDrawerBuildListFingerprint.let {
            val index = it.instructionMatches.first().index

            it.method.apply {
                val listRegister = getInstruction(index).registersUsed[0]

                addInstructions(
                    index,
                    """
                        move-object/from16 t0, p0
                        move-object/from16 t1, v$listRegister
                        invoke-static/range { t0 .. t1 }, $EXTENSION_CLASS->addRows(${EXTENSION_PRESENTER_INTERFACE}Ljava/util/List;)Ljava/util/List;
                        move-result-object v$listRegister
                    """
                )
            }
        }
    }
}
