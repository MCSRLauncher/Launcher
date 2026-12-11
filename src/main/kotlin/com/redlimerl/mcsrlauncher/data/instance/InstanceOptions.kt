package com.redlimerl.mcsrlauncher.data.instance

import com.redlimerl.mcsrlauncher.MCSRLauncher
import com.redlimerl.mcsrlauncher.data.launcher.LauncherSharedOptions
import com.redlimerl.mcsrlauncher.util.OSUtils
import kotlinx.serialization.Serializable

@Serializable
data class InstanceOptions(
    var useLauncherJavaOption: Boolean = true,
    var useLauncherResolutionOption: Boolean = true,
    var autoModUpdates: Boolean = false,
    var clearBeforeLaunch: Boolean = false,
    var useLauncherWorkarounds: Boolean = true,
    var enableToolscreen: Boolean = false,
    var selectToolscreenVersion: String = "",
    var autoToolscreenUpdates: Boolean = true,
    var toolscreenCompatibilityMode: Boolean = false,
    var enablePaceMan: Boolean = false,
    var autoPaceManUpdates: Boolean = true,

    override var customGLFWPath: String = "",
    override var useSystemGLFW: Boolean = false,
    override var wrapperCommand: String = "",
    override var preLaunchCommand: String = "",
    override var postExitCommand: String = "",
    override var enableFeralGamemode: Boolean = false,
    override var enableMangoHud: Boolean = false,
    override var useDiscreteGpu: Boolean = false,
    override var useZink: Boolean = false,
    override var disableGlThreadedOpt: Boolean = false,
    override var enableEnvironmentVariables: Boolean = false,
    override var environmentVariables: MutableMap<String, String> = mutableMapOf(),

    override var minMemory: Int = 1024,
    override var maxMemory: Int = if (OSUtils.getTotalMemoryGB() > 15) 4096 else 2048,
    override var javaPath: String = MCSRLauncher.options.javaPath,
    override var jvmArguments: String = MCSRLauncher.options.jvmArguments,
    override var maximumResolution: Boolean = false,
    override var resolutionWidth: Int = 854,
    override var resolutionHeight: Int = 480
) : LauncherSharedOptions {

    fun <T> getSharedJavaValue(sharedOptions: (LauncherSharedOptions) -> T): T {
        return sharedOptions(if (useLauncherJavaOption) MCSRLauncher.options else this)
    }

    fun <T> getSharedResolutionValue(sharedOptions: (LauncherSharedOptions) -> T): T {
        return sharedOptions(if (useLauncherResolutionOption) MCSRLauncher.options else this)
    }

    fun <T> getSharedWorkaroundValue(sharedOptions: (LauncherSharedOptions) -> T): T {
        return sharedOptions(
            if (useLauncherWorkarounds) MCSRLauncher.options else this
        )
    }
}
