package com.redlimerl.mcsrlauncher.launcher

import com.redlimerl.mcsrlauncher.MCSRLauncher
import com.redlimerl.mcsrlauncher.MCSRLauncher.JSON
import com.redlimerl.mcsrlauncher.MCSRLauncher.MAIN_FRAME
import com.redlimerl.mcsrlauncher.data.instance.BasicInstance
import com.redlimerl.mcsrlauncher.data.instance.FabricVersionData
import com.redlimerl.mcsrlauncher.data.instance.LWJGLVersionData
import com.redlimerl.mcsrlauncher.data.instance.mcsrranked.MCSRRankedPackType
import com.redlimerl.mcsrlauncher.util.LauncherWorker
import kotlinx.serialization.SerializationException
import java.io.File
import java.nio.file.Path
import javax.swing.JOptionPane
import kotlin.system.exitProcess

object InstanceManager {

    const val DEFAULT_GROUP = ""
    val INSTANCES_PATH: Path = MCSRLauncher.BASE_PATH.resolve("instances")

    private val oldConfigPath: Path = MCSRLauncher.BASE_PATH.resolve("instances.json")
    val instances = linkedMapOf<String, ArrayList<BasicInstance>>()

    fun loadAll() {
        migrateOldConfig()

        INSTANCES_PATH.toFile().mkdirs()
        val corruptedInstances = ArrayList<File>()
        for (file in INSTANCES_PATH.toFile().listFiles()!!) {
            if (file.exists() && file.isDirectory) {
                val configFile = file.toPath().resolve("instance.json").toFile()
                if (configFile.exists()) {
                    try {
                        addInstance(JSON.decodeFromString(configFile.readText()), true)
                    } catch (_: SerializationException) {
                        MCSRLauncher.LOGGER.error("Instance config for '{}' appears to be corrupted, skipping...", file.name)
                        corruptedInstances.add(file)
                    }
                }
            }
        }

        if(corruptedInstances.isNotEmpty()) {
            var instanceListText = ""
            for(file in corruptedInstances) {
                val instanceName = file.name
                instanceListText += instanceName + "\n"
            }

            val options = arrayOf("Skip corrupted instances", "Regenerate configurations", "Exit")
            val selectedOption = JOptionPane.showOptionDialog(
                null,
                """
                    |The following instances have invalid config files:
                    |${instanceListText}
                    |These instances will be unusable until the issue is resolved.
                    |What would you like to do? Note that config regeneration is experimental
                """.trimMargin(),
                "Warning!",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                options, options[0]
            )

            when (selectedOption) {
                0 -> {
                    //Skip
                }
                1 -> {
                    //Regen
                    for(instanceFolder in corruptedInstances) {
                        val guessedConfig = BasicInstance.guessInstanceConfig(LauncherWorker.empty(), instanceFolder)
                        val configFile = instanceFolder.resolve("instance.json")
                        configFile.writeText(JSON.encodeToString(guessedConfig))
                        addInstance(guessedConfig, preload = true)
                    }
                    JOptionPane.showMessageDialog(
                        null,
                        "Successfully regenerated config files. If any issues occur, please report them."
                    )
                }
                2 -> {
                    //Exit
                    exitProcess(-1)
                }
            }
        }

        updateInstancesSort()
        Runtime.getRuntime().addShutdownHook(Thread {
            saveMarkedInstances()
        })
    }

    fun getNewInstanceName(string: String): String {
        val replacedName = string.replace(" ", "_").replace(Regex("[^\\p{L}\\p{N}_.]"), "")
        val allInstances = instances.values.flatten()
        if (allInstances.find { it.id == replacedName } == null) return replacedName

        var appendNumber = 2
        while (true) {
            val newName = "${replacedName}${appendNumber}"
            if (allInstances.find { it.id == newName } == null) return newName
            appendNumber++
        }
    }

    fun createInstance(
        name: String,
        group: String?,
        minecraftVersion: String,
        lwjglVersion: LWJGLVersionData,
        fabricVersion: FabricVersionData?,
        mcsrRankedPackType: MCSRRankedPackType?,
        draftoutFormat: Int?,
        iconKey: String?,
    ): BasicInstance {
        return BasicInstance(
            getNewInstanceName(name),
            name,
            group ?: DEFAULT_GROUP,
            minecraftVersion,
            lwjglVersion,
            fabricVersion,
            mcsrRankedPackType,
            draftoutFormat,
            iconKey = iconKey
        ).also { addInstance(it) }
    }

    fun renameInstance(instance: BasicInstance, name: String) {
        instance.updateName(name)
        instance.save()
        refreshInstanceList()
    }

    fun moveInstanceGroup(instance: BasicInstance, group: String?) {
        for (key in instances.keys) {
            instanceLoop@ for (basicInstance in instances[key]!!) {
                if (instance == basicInstance) {
                    instances[key]?.remove(instance)
                    break@instanceLoop
                }
            }
            if (instances[key].isNullOrEmpty()) instances.remove(key)
        }

        instances.getOrPut(group ?: DEFAULT_GROUP) { arrayListOf() }.add(instance)
        instance.group = group ?: DEFAULT_GROUP
        instance.save()
        refreshInstanceList()
    }

    fun updateIcon(instance: BasicInstance, iconKey: String) {
        instance.iconKey = iconKey
        instance.save()
        refreshInstanceList()
    }

    fun getInstanceGroup(instance: BasicInstance): String {
        for (key in instances.keys) {
            instanceLoop@ for (basicInstance in instances[key]!!) {
                if (instance == basicInstance) {
                    return key
                }
            }
        }
        throw IllegalArgumentException("instance does not exist in InstanceManager")
    }

    fun getInstance(name: String): BasicInstance? {
        for (key in instances.keys) {
            instanceLoop@ for (basicInstance in instances[key]!!) {
                if (basicInstance.id == name) {
                    return basicInstance
                }
            }
        }
        return null
    }

    private fun addInstance(instance: BasicInstance, preload: Boolean = false) {
        instances.getOrPut(instance.group) { arrayListOf() }.add(instance)
        instance.onCreate()
        instance.save()
        if (!preload) refreshInstanceList()
    }

    fun deleteInstance(instance: BasicInstance) {
        for (key in instances.keys) {
            instanceLoop@ for (basicInstance in instances[key]!!) {
                if (instance == basicInstance) {
                    instances[key]?.remove(instance)
                    instance.getInstancePath().toFile().also {
                        if (it.exists()) it.deleteRecursively()
                    }
                    break@instanceLoop
                }
            }
            if (instances[key].isNullOrEmpty()) instances.remove(key)
        }
        refreshInstanceList()
    }

    private fun updateInstancesSort() {
        instances.forEach { (_, instanceList) ->
            instanceList.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
        }

        val sorted = instances.toSortedMap(String.CASE_INSENSITIVE_ORDER)
        instances.clear()
        instances.putAll(sorted)
    }

    private fun saveMarkedInstances() {
        instances.forEach { (_, instanceList) ->
            instanceList.filter { it.markSave }.forEach(BasicInstance::save)
        }
    }

    fun refreshInstanceList() {
        saveMarkedInstances()
        updateInstancesSort()
        MAIN_FRAME.loadInstanceList()
    }

    private fun migrateOldConfig() {
        if (!oldConfigPath.toFile().exists()) return

        val oldConfigs = JSON.decodeFromString<Map<String, ArrayList<BasicInstance>>>(oldConfigPath.toFile().readText())
        for (groupEntry in oldConfigs) {
            for (instance in groupEntry.value) {
                instance.group = groupEntry.key
                instance.save()
            }
        }
        oldConfigPath.toFile().delete()
    }
}