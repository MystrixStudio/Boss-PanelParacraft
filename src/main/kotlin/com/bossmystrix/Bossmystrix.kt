package com.bossmystrix

import com.bossmystrix.hydra.HydraBootstrap
import com.bossmystrix.config.BossConfigManager
import com.bossmystrix.config.BossConfigCommands
import com.bossmystrix.dragon.DragonBossBootstrap
import com.bossmystrix.submarine.SubmarineBootstrap
import com.bossmystrix.bomb.BombBootstrap
import net.fabricmc.api.ModInitializer
import net.minecraft.resources.ResourceLocation
import org.slf4j.LoggerFactory

object Bossmystrix : ModInitializer {
	const val MOD_ID: String = "bossmystrix"

	@JvmField
	val LOGGER = LoggerFactory.getLogger(MOD_ID)

	override fun onInitialize() {
		LOGGER.info("Initializing BossMystrix")
		BossConfigManager.init()
		BossConfigCommands.register()
		HydraBootstrap.init()
		DragonBossBootstrap.init()
		SubmarineBootstrap.init()
		BombBootstrap.init()
	}

	@JvmStatic
	fun id(path: String): ResourceLocation = ResourceLocation.fromNamespaceAndPath(MOD_ID, path)
}
