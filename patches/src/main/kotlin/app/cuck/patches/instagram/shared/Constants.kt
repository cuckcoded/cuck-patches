package app.cuck.patches.instagram.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

internal object Constants {
    const val EXTENSION_PATH = "extensions/instagram.mpe"

    const val EXTENSION_PACKAGE = "Lapp/cuck/extension/instagram/patches"

    val COMPATIBILITY_INSTAGRAM = Compatibility(
        name = "Instagram",
        packageName = "com.instagram.android",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0xE1306C,
        signatures = setOf(
            // Instagram's original certificate (CN=Kevin Systrom, O=Instagram Inc).
            "5f3e50f435583c9ae626302a71f7340044087a7e2c60adacfc254205a993e305",
            // Meta's rotated certificate, which newer builds also sign with (as listed by HushGram).
            "3a10c50c18ba937506c2875e9047be74f8fd8b86fae2ff9feaa50a81fcb4c014"
        ),
        targets = listOf(
            AppTarget(
                version = "457.0.0.55.73",
                minSdk = 28
            ),
            AppTarget(
                version = "439.0.0.37.89",
                minSdk = 28
            )
        )
    )
}
