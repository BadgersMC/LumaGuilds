package net.lumalyte.lg.interaction.menus.rank.icon

import org.bukkit.Material

internal fun rankIconMaterial(name: String?, allowClear: Boolean = false): Material? =
    name?.let { Material.getMaterial(it.trim().uppercase()) }
        ?.takeIf { if (it.isAir) allowClear && it == Material.AIR else !it.isLegacy && it.isItem }
