package com.retrogames.ps1.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.retrogames.ps1.model.GamePlatform

data class RetroEmulator(
    val name: String,
    val packageName: String,
    val supportsPbp: Boolean,
    val playStoreUrl: String
)

object EmulatorManager {

    private val PS1_EMULATORS = listOf(
        RetroEmulator("DuckStation", "com.github.stenzek.duckstation", true, "https://play.google.com/store/apps/details?id=com.github.stenzek.duckstation"),
        RetroEmulator("ePSXe", "com.epsxe.ePSXe", true, "https://play.google.com/store/apps/details?id=com.epsxe.ePSXe"),
        RetroEmulator("FPse64", "com.emulator.fpse64", true, "https://play.google.com/store/apps/details?id=com.emulator.fpse64"),
        RetroEmulator("FPse", "com.emulator.fpse", true, "https://play.google.com/store/apps/details?id=com.emulator.fpse"),
        RetroEmulator("RetroArch", "com.retroarch", true, "https://play.google.com/store/apps/details?id=com.retroarch"),
        RetroEmulator("RetroArch (64-bit)", "com.retroarch.aarch64", true, "https://play.google.com/store/apps/details?id=com.retroarch.aarch64"),
        RetroEmulator("RetroArch (32-bit)", "com.retroarch.ra32", true, "https://play.google.com/store/apps/details?id=com.retroarch.ra32")
    )

    private val PSP_EMULATORS = listOf(
        RetroEmulator("PPSSPP Gold", "org.ppsspp.ppssppgold", true, "https://play.google.com/store/apps/details?id=org.ppsspp.ppssppgold"),
        RetroEmulator("PPSSPP", "org.ppsspp.ppsspp", true, "https://play.google.com/store/apps/details?id=org.ppsspp.ppsspp"),
        RetroEmulator("RetroArch", "com.retroarch", true, "https://play.google.com/store/apps/details?id=com.retroarch"),
        RetroEmulator("RetroArch (64-bit)", "com.retroarch.aarch64", true, "https://play.google.com/store/apps/details?id=com.retroarch.aarch64"),
        RetroEmulator("RetroArch (32-bit)", "com.retroarch.ra32", true, "https://play.google.com/store/apps/details?id=com.retroarch.ra32")
    )

    private val SEGA_EMULATORS = listOf(
        RetroEmulator("MD.emu", "com.explusalpha.MdEmu", false, "https://play.google.com/store/apps/details?id=com.explusalpha.MdEmu"),
        RetroEmulator("Lemuroid", "com.swordfish.lemuroid", false, "https://play.google.com/store/apps/details?id=com.swordfish.lemuroid"),
        RetroEmulator("Redream", "io.recompiled.redream", false, "https://play.google.com/store/apps/details?id=io.recompiled.redream"),
        RetroEmulator("Flycast", "com.flycast.emulator", false, "https://play.google.com/store/apps/details?id=com.flycast.emulator"),
        RetroEmulator("Reicast", "com.reicast.emulator", false, "https://play.google.com/store/apps/details?id=com.reicast.emulator"),
        RetroEmulator("Yaba Sanshiro 2 Pro", "org.devmiyax.yabasanshioro2.pro", false, "https://play.google.com/store/apps/details?id=org.devmiyax.yabasanshioro2.pro"),
        RetroEmulator("Yaba Sanshiro 2", "org.devmiyax.yabasanshioro2", false, "https://play.google.com/store/apps/details?id=org.devmiyax.yabasanshioro2"),
        RetroEmulator("RetroArch", "com.retroarch", false, "https://play.google.com/store/apps/details?id=com.retroarch"),
        RetroEmulator("RetroArch (64-bit)", "com.retroarch.aarch64", false, "https://play.google.com/store/apps/details?id=com.retroarch.aarch64"),
        RetroEmulator("RetroArch (32-bit)", "com.retroarch.ra32", false, "https://play.google.com/store/apps/details?id=com.retroarch.ra32")
    )

    fun detectInstalled(context: Context, platform: GamePlatform = GamePlatform.PS1): RetroEmulator? {
        val pm = context.packageManager
        val list = when (platform) {
            GamePlatform.PS1 -> PS1_EMULATORS
            GamePlatform.PSP -> PSP_EMULATORS
            GamePlatform.SEGA -> SEGA_EMULATORS
        }
        return list.firstOrNull { isPackageInstalled(pm, it.packageName) }
    }

    fun recommendedName(platform: GamePlatform): String = when (platform) {
        GamePlatform.PS1 -> "DuckStation"
        GamePlatform.PSP -> "PPSSPP"
        GamePlatform.SEGA -> "Lemuroid"
    }

    fun recommendedPackage(platform: GamePlatform): String = when (platform) {
        GamePlatform.PS1 -> "com.github.stenzek.duckstation"
        GamePlatform.PSP -> "org.ppsspp.ppsspp"
        GamePlatform.SEGA -> "com.swordfish.lemuroid"
    }

    fun supportsPbp(context: Context, platform: GamePlatform = GamePlatform.PS1): Boolean {
        return detectInstalled(context, platform)?.supportsPbp ?: (platform == GamePlatform.PSP)
    }

    fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun launchGame(context: Context, emulator: RetroEmulator, gameUri: Uri): Boolean {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(gameUri, "application/octet-stream")
            `package` = emulator.packageName
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        try {
            if (viewIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(viewIntent)
                return true
            }
        } catch (_: Throwable) {
        }

        val bareViewIntent = Intent(Intent.ACTION_VIEW).apply {
            data = gameUri
            `package` = emulator.packageName
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (bareViewIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(bareViewIntent)
                return true
            }
        } catch (_: Throwable) {
        }

        return try {
            val launch = context.packageManager.getLaunchIntentForPackage(emulator.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun openInstallPage(context: Context, platform: GamePlatform): Boolean {
        val pkg = recommendedPackage(platform)
        val marketUri = Uri.parse("market://details?id=$pkg")
        try {
            val intent = Intent(Intent.ACTION_VIEW, marketUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                return true
            }
        } catch (_: Throwable) {
        }
        val webUri = Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Throwable) {
            false
        }
    }
}
