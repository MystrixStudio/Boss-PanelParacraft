package com.bossmystrix.client

import com.bossmystrix.hydra.client.HydraClientBootstrap
import com.bossmystrix.dragon.client.DragonBossClientBootstrap
import com.bossmystrix.submarine.client.SubmarineClientBootstrap
import com.bossmystrix.client.bossfx.BossVisualEngine
import com.bossmystrix.bomb.client.BombClientBootstrap
import net.fabricmc.api.ClientModInitializer

object BossmystrixClient : ClientModInitializer {
	override fun onInitializeClient() {
		BossVisualEngine.init()
		HydraClientBootstrap.init()
		DragonBossClientBootstrap.init()
		SubmarineClientBootstrap.init()
		BombClientBootstrap.init()
	}
}
