package com.redlimerl.mcsrlauncher.gui

import com.redlimerl.mcsrlauncher.data.device.DeviceOSType
import com.redlimerl.mcsrlauncher.data.instance.BasicInstance
import com.redlimerl.mcsrlauncher.data.instance.LWJGLVersionData
import com.redlimerl.mcsrlauncher.data.meta.MetaUniqueID
import com.redlimerl.mcsrlauncher.data.meta.file.JavaMetaFile
import com.redlimerl.mcsrlauncher.data.meta.mod.SpeedrunModMeta
import com.redlimerl.mcsrlauncher.gui.component.GameVersionsPanel
import com.redlimerl.mcsrlauncher.gui.component.InstanceGroupComboBox
import com.redlimerl.mcsrlauncher.instance.mod.ModCategory
import com.redlimerl.mcsrlauncher.instance.mod.ModDownloadMethod
import com.redlimerl.mcsrlauncher.launcher.GameAssetManager
import com.redlimerl.mcsrlauncher.launcher.IconManager
import com.redlimerl.mcsrlauncher.launcher.InstanceManager
import com.redlimerl.mcsrlauncher.launcher.MetaManager
import com.redlimerl.mcsrlauncher.util.*
import kotlinx.serialization.json.Json
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Image
import java.io.File
import java.nio.file.Path
import java.util.*
import javax.swing.ImageIcon
import javax.swing.JDialog
import javax.swing.JFrame
import javax.swing.JOptionPane
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.nameWithoutExtension


class CreateInstanceGui(parent: JFrame) : CreateInstanceDialog(parent) {

    private val gameVersionsPanel: GameVersionsPanel
    private var iconKey = "default"

    init {
        title = I18n.translate("instance.new")
        minimumSize = Dimension(800, 550)
        setLocationRelativeTo(parent)

        iconButton.icon = ImageIcon(ImageIcon(javaClass.getResource("/icons/fabric.png")).image.getScaledInstance(60, 60, Image.SCALE_SMOOTH))
        iconButton.isFocusPainted = false

        var iconGui: InstanceIconGui? = null
        iconButton.addActionListener {
            iconGui = InstanceIconGui(this)
            if (iconGui!!.updatedIcon) updateInstanceIcon(iconGui)
        }

        instanceNameField.text = I18n.translate("instance.new")
        InstanceGroupComboBox.init(instanceGroupBox)

        cancelButton.addActionListener { this.dispose() }
        createInstanceButton.addActionListener { this.createInstance() }

        this.gameVersionsPanel = GameVersionsPanel(this)
        versionsPanel.layout = BorderLayout()
        versionsPanel.add(this.gameVersionsPanel, BorderLayout.CENTER)

        this.gameVersionsPanel.gameTabPane.addChangeListener {
            updateInstanceIcon(iconGui)
            when (this.gameVersionsPanel.gameTabPane.selectedIndex) {
                4 -> {
                    createInstanceButton.text = "Migrate Instance(s)"
                    for (listener in createInstanceButton.actionListeners) createInstanceButton.removeActionListener(
                        listener
                    )
                    createInstanceButton.addActionListener { this.migrateInstance(this.gameVersionsPanel.launcherTabPane.selectedIndex) }
                }
                5 -> {
                    createInstanceButton.text = "Import Instance"
                    for (listener in createInstanceButton.actionListeners) createInstanceButton.removeActionListener(
                        listener
                    )
                    createInstanceButton.addActionListener { this.importInstance() }
                }
                else -> {
                    createInstanceButton.text = I18n.translate("instance.create")
                    for (listener in createInstanceButton.actionListeners) createInstanceButton.removeActionListener(listener)
                    createInstanceButton.addActionListener { this.createInstance() }
                }
            }
        }

        I18n.translateGui(this)
        isVisible = true
    }

    private fun createInstance() {
        if (instanceNameField.text.isNullOrBlank()) return

        val instance = InstanceManager.createInstance(instanceNameField.text, instanceGroupBox.selectedItem?.toString()?.trimEnd(), gameVersionsPanel.getMinecraftVersion().version, gameVersionsPanel.getLWJGLVersion(), gameVersionsPanel.getFabricVersion(), gameVersionsPanel.getMCSRRankedPackType(), gameVersionsPanel.getDraftoutVersion(), iconKey)
        val mcsrRankedPackType = instance.mcsrRankedType

        this.dispose()
        val launch = {
            val launchConfirm = JOptionPane.showConfirmDialog(this, I18n.translate("message.instance_launch_ask"), I18n.translate("instance.launch"), JOptionPane.YES_NO_OPTION)
            if (launchConfirm == JOptionPane.YES_OPTION) {
                instance.launchWithDialog()
            }
        }

        if (mcsrRankedPackType != null) {
            object : LauncherWorker(this@CreateInstanceGui, I18n.translate("message.loading"), I18n.translate("text.download.assets").plus("...")) {
                override fun work(dialog: JDialog) {
                    SpeedrunUtils.getLatestMCSRRankedVersion(this)?.download(instance, this)
                    if (mcsrRankedPackType.versionName != null) {
                        instance.installRecommendedSpeedrunMods(this, mcsrRankedPackType.versionName, ModCategory.RANDOM_SEED, ModDownloadMethod.DOWNLOAD_RECOMMENDS, false)
                    }
                    instance.options.autoModUpdates = true
                    instance.save()
                    launch()
                }

                override fun onError(e: Throwable) {
                    launch()
                }
            }.showDialog().start()
            return
        } else if (instance.draftoutFormat != null) {
            object : LauncherWorker(this@CreateInstanceGui, I18n.translate("message.loading"), I18n.translate("text.download.assets").plus("...")) {
                override fun work(dialog: JDialog) {
                    SpeedrunUtils.getLatestDraftoutVersion(this)?.download(instance, this)
                    instance.installRecommendedSpeedrunMods(this, SpeedrunModMeta.VERIFIED_MODS, ModCategory.RANDOM_SEED, ModDownloadMethod.DOWNLOAD_RECOMMENDS, false)
                    instance.options.autoModUpdates = true
                    instance.options.jvmArguments = "-XX:CompileCommand=exclude,io/netty/util/internal/ReferenceCountUpdater,retryRelease0"

                    val metaUniqueID = MetaUniqueID.JAVA_METAS.find { MetaManager.getMetaName(it) == "Adoptium Java" }!!
                    val majorVersion = 25
                    val meta = MetaManager.getVersionMeta<JavaMetaFile>(metaUniqueID, "java$majorVersion") ?: throw IllegalStateException("Adoptium Java JDK $majorVersion does not exist in meta")
                    this.properties["download-java-version"] = "25.0.5+2"

                    try {
                        meta.install(this)
                    } catch (e: IllegalStateException) {
                        // java dir already exists
                    }

                    instance.options.useLauncherJavaOption = false
                    val javaFolder = GameAssetManager.JAVA_PATH.resolve(meta.runtimes.find { it.runtimeOS.isOn() }!!.name)
                    instance.options.javaPath = JavaUtils.toJavaExecutePath(javaFolder)!!.absolutePathString()

                    instance.save()
                    launch()
                }

                override fun onError(e: Throwable) {
                    launch()
                }
            }.showDialog().start()
            return
        } else if (instance.fabricVersion != null) {
            val modInit = JOptionPane.showConfirmDialog(this, I18n.translate("message.speedrun_mods_setup_ask"), I18n.translate("text.manage_speedrun_mods"), JOptionPane.YES_NO_OPTION)
            if (modInit == JOptionPane.YES_OPTION) {
                SpeedrunModsManageGui(this, instance, true) {
                    val autoUpdate = JOptionPane.showConfirmDialog(this, I18n.translate("message.auto_mod_update_ask"), I18n.translate("text.manage_speedrun_mods"), JOptionPane.YES_NO_OPTION)
                    if (autoUpdate == JOptionPane.YES_OPTION) {
                        instance.options.autoModUpdates = true
                        instance.save()
                    }
                    launch()
                }
                return
            }
        }
        launch()
    }

    private fun migrateInstance(launcher: Int) {
        val model = when (launcher) {
            0 -> this.gameVersionsPanel.mmcInstanceTable.model
            1 -> this.gameVersionsPanel.prismInstanceTable.model
            else -> null
        } ?: return

        val selectedInstances = (0 until model.rowCount)
            .mapNotNull { row ->
                val selected = model.getValueAt(row, 0) as? Boolean ?: false
                if (selected) {
                    val instName = model.getValueAt(row, 1)
                    instName as? String
                } else null
            }

        selectedInstances.forEach { instName ->
            val folderPath = this.gameVersionsPanel.launcherPath?.resolve("instances")?.resolve(instName)
            val newInstFolder = InstanceManager.INSTANCES_PATH.resolve(InstanceManager.getNewInstanceName(instName))
            val prevMCFolder = when {
                (folderPath?.resolve(".minecraft")?.exists() == true) && (!folderPath.resolve("minecraft").exists()) -> ".minecraft"
                (folderPath?.resolve("minecraft")?.exists() == true) && (!folderPath.resolve(".minecraft").exists()) -> "minecraft"
                else -> ".minecraft"
            }
            val newMCFolder = when (OSUtils.getOSType()) {
                DeviceOSType.WINDOWS -> ".minecraft"
                else -> "minecraft"
            }
            object : LauncherWorker(parent, I18n.translate("message.loading"), I18n.translate("message.migrating", instName)) {
                override fun work(dialog: JDialog) {
                    newInstFolder.toFile().mkdirs()
                    folderPath?.resolve(prevMCFolder)?.toFile()?.copyRecursively(newInstFolder.resolve(newMCFolder).toFile())
                    val cfg = folderPath?.resolve("instance.cfg")?.toFile()?.let { MigrationUtils.cfgReader(it) }
                    val mmcPack = folderPath?.resolve("mmc-pack.json")?.toFile()?.let { MigrationUtils.jsonReader(it.readText()) }
                    val lwjglPatch = folderPath?.resolve(".minecraft")?.resolve("patches")?.resolve("org.lwjgl3.json")?.toFile()
                    var lwjglVerData = LWJGLVersionData(MetaUniqueID.LWJGL3, "3.2.2")
                    if (lwjglPatch?.exists() == true) {
                        lwjglVerData = MigrationUtils.getLWJGL(lwjglPatch.readText())!!
                    }
                    val fabricVerData = MigrationUtils.getFabricVersion(mmcPack)

                    val instance = InstanceManager.createInstance(
                        instName,
                        null,
                        MigrationUtils.getMinecraftVersion(mmcPack),
                        lwjglVerData,
                        fabricVerData,
                        null,
                        null,
                        null
                    )

                    if (cfg != null) this@CreateInstanceGui.applyCfgProperties(instance, cfg)
                    this@CreateInstanceGui.dispose()

                    if (fabricVerData != null) {
                        val autoUpdate = JOptionPane.showConfirmDialog(
                            this@CreateInstanceGui,
                            I18n.translate("message.auto_mod_update_ask"),
                            I18n.translate("text.manage_speedrun_mods"),
                            JOptionPane.YES_NO_OPTION
                        )
                        if (autoUpdate == JOptionPane.YES_OPTION) {
                            instance.options.autoModUpdates = true
                            instance.save()
                        }
                    }
                }
            }.showDialog().start()
        }

    }

    private fun importInstance() {
        val zipPath = this.gameVersionsPanel.zipPathField.text

        if (!File(zipPath).exists()) return

        val instName = Path.of(zipPath).nameWithoutExtension
        val newInstFolder = InstanceManager.INSTANCES_PATH.resolve(InstanceManager.getNewInstanceName(instName))

        object : LauncherWorker(parent, I18n.translate("message.loading"), I18n.translate("message.importing")) {
            override fun work(dialog: JDialog) {
                MigrationUtils.importMinecraft(zipPath, newInstFolder.toString())

                if (MigrationUtils.importingMMC(zipPath)) {
                    val cfg = MigrationUtils.extractCfg(zipPath)
                    val mmcPack = MigrationUtils.extractMMCPack(zipPath)
                    val lwjglVerData = MigrationUtils.getZIPLWJGL(zipPath)!!

                    val fabricVerData = MigrationUtils.getFabricVersion(mmcPack)

                    val instance = InstanceManager.createInstance(
                        instName,
                        null,
                        MigrationUtils.getMinecraftVersion(mmcPack),
                        lwjglVerData,
                        fabricVerData,
                        null,
                        null,
                        null
                    )

                    this@CreateInstanceGui.applyCfgProperties(instance, cfg)
                    this@CreateInstanceGui.dispose()


                    if (fabricVerData != null) {
                        val autoUpdate = JOptionPane.showConfirmDialog(
                            this@CreateInstanceGui,
                            I18n.translate("message.auto_mod_update_ask"),
                            I18n.translate("text.manage_speedrun_mods"),
                            JOptionPane.YES_NO_OPTION
                        )
                        if (autoUpdate == JOptionPane.YES_OPTION) {
                            instance.options.autoModUpdates = true
                            instance.save()
                        }
                    }
                } else {
                    val instJSON = MigrationUtils.extractInstJSON(zipPath)
                    val config = Json.decodeFromString<BasicInstance>(instJSON.toString())

                    val instance = InstanceManager.createInstance(
                        instName,
                        null,
                        config.minecraftVersion,
                        config.lwjglVersion,
                        config.fabricVersion,
                        config.mcsrRankedType,
                        config.draftoutFormat,
                        config.iconKey
                    )

                    instance.options = config.options
                    this@CreateInstanceGui.dispose()
                }
            }
        }.showDialog().start()
    }

    private fun applyCfgProperties(instance: BasicInstance, cfg: Properties) {
        cfg.getProperty("OverrideWindow")?.toBoolean()?.let { instance.options.useLauncherResolutionOption = !it }
        cfg.getProperty("OverrideJavaArgs")?.toBoolean()?.let { instance.options.useLauncherJavaOption = !it }
        cfg.getProperty("JavaPath")?.toString()?.let { instance.options.javaPath = it }
        cfg.getProperty("JvmArgs")?.toString()?.let { instance.options.jvmArguments = it }
        cfg.getProperty("MaxMemAlloc")?.toInt()?.let { instance.options.maxMemory = it }
        cfg.getProperty("MinMemAlloc")?.toInt()?.let { instance.options.minMemory = it }
        cfg.getProperty("MinecraftWinHeight")?.toInt()?.let { instance.options.resolutionHeight = it }
        cfg.getProperty("MinecraftWinWidth")?.toInt()?.let { instance.options.resolutionWidth = it }
    }

    private fun updateInstanceIcon(iconGui: InstanceIconGui?) {
        if (iconGui == null || !iconGui.updatedIcon) {
            when (this.gameVersionsPanel.gameTabPane.selectedIndex) {
                0 -> {
                    iconButton.icon = ImageIcon(ImageIcon(javaClass.getResource("/icons/fabric.png")).image.getScaledInstance(60, 60, Image.SCALE_SMOOTH))
                }
                2 -> {
                    iconButton.icon = ImageIcon(ImageIcon(javaClass.getResource("/icons/mcsrranked.png")).image.getScaledInstance(60, 60, Image.SCALE_SMOOTH))
                }
                3 -> {
                    iconButton.icon = ImageIcon(ImageIcon(javaClass.getResource("/icons/draftout.png")).image.getScaledInstance(60, 60, Image.SCALE_SMOOTH))
                }
                else -> {
                    iconButton.icon = ImageIcon(ImageIcon(javaClass.getResource("/icons/minecraft.png")).image.getScaledInstance(60, 60, Image.SCALE_SMOOTH))
                }
            }
        }
        else {
            iconKey = iconGui.selectedIconKey
            iconButton.icon = IconManager.getIcon(iconGui.selectedIconKey, null)
        }
    }
}