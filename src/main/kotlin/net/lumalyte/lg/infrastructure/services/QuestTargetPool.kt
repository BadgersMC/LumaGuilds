package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.domain.entities.QuestTargetRarity

/**
 * REQ-176: which discovered blocks and mobs may become weekly quest targets.
 * Allowlists by name, so a new Minecraft version never adds an odd target
 * (a new pet, a technical entity, a decorative block variant) by itself.
 */
internal object QuestTargetPool {
    private val COMMON_MOBS = setOf(
        // Overworld hostiles
        "ZOMBIE", "HUSK", "DROWNED", "ZOMBIE_VILLAGER", "SKELETON", "STRAY", "BOGGED", "SPIDER", "CAVE_SPIDER",
        "CREEPER", "ENDERMAN", "SLIME", "WITCH", "PILLAGER", "VINDICATOR", "SILVERFISH", "GUARDIAN",
        // Nether and End
        "BLAZE", "GHAST", "MAGMA_CUBE", "ZOMBIFIED_PIGLIN", "PIGLIN", "HOGLIN", "WITHER_SKELETON", "SHULKER",
        // Farm animals
        "COW", "PIG", "SHEEP", "CHICKEN", "RABBIT", "SQUID",
    )
    private val RARE_MOBS = setOf(
        "PHANTOM", "BREEZE", "CREAKING", "EVOKER", "PIGLIN_BRUTE", "WARDEN", "ELDER_GUARDIAN", "RAVAGER",
    )
    private val PRECIOUS_MOBS = setOf("ENDER_DRAGON", "WITHER")

    /** Rarity for a kill-quest mob, or null when the mob must never be a target. */
    fun mobRarity(entity: String): QuestTargetRarity? = when (entity) {
        in PRECIOUS_MOBS -> QuestTargetRarity.PRECIOUS
        in RARE_MOBS -> QuestTargetRarity.RARE
        in COMMON_MOBS -> QuestTargetRarity.COMMON
        else -> null
    }

    /** Age-based crops count only when fully grown; the rest are growth-timer plants (see GrownPlantHarvest). */
    private val HARVEST_TARGETS = setOf(
        "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART", "COCOA", "SWEET_BERRY_BUSH",
        "TORCHFLOWER_CROP", "PITCHER_CROP", "SUGAR_CANE", "CACTUS", "KELP", "BAMBOO",
    )

    fun isHarvestTarget(block: String): Boolean = block in HARVEST_TARGETS

    private val PLACE_EXACT = setOf(
        "STONE", "COBBLESTONE", "MOSSY_COBBLESTONE", "SMOOTH_STONE", "BRICKS", "GLASS", "TERRACOTTA",
        "DIRT", "SAND", "RED_SAND", "GRAVEL", "SANDSTONE", "SMOOTH_SANDSTONE", "RED_SANDSTONE",
        "SMOOTH_RED_SANDSTONE", "ANDESITE", "DIORITE", "GRANITE", "POLISHED_ANDESITE", "POLISHED_DIORITE",
        "POLISHED_GRANITE", "DEEPSLATE", "COBBLED_DEEPSLATE", "POLISHED_DEEPSLATE", "TUFF", "POLISHED_TUFF",
        "CALCITE", "BLACKSTONE", "POLISHED_BLACKSTONE", "QUARTZ_BLOCK", "SMOOTH_QUARTZ", "PRISMARINE",
        "NETHERRACK", "END_STONE", "MUD", "PACKED_MUD", "CLAY", "SNOW_BLOCK", "HAY_BLOCK", "BASALT",
        "SMOOTH_BASALT", "POLISHED_BASALT", "BOOKSHELF",
    )
    private val PLACE_SUFFIXES = listOf("_PLANKS", "_LOG", "_WOOD", "_STEM", "_HYPHAE", "_BRICKS", "_CONCRETE",
        "_WOOL", "_TERRACOTTA", "_STAINED_GLASS")
    private val PLACE_EXCLUDED = listOf("_STAIRS", "_SLAB", "_WALL", "_FENCE", "_PANE", "_DOOR", "_BUTTON",
        "_PRESSURE_PLATE", "_SIGN", "_CARPET", "WAXED", "EXPOSED", "WEATHERED", "OXIDIZED", "INFESTED",
        "CRACKED", "CHISELED", "POWDER", "MELON_STEM", "PUMPKIN_STEM")

    /** Full building blocks players place in bulk; never stairs, slabs, panes or other decorative variants. */
    fun isPlaceTarget(block: String): Boolean =
        PLACE_EXCLUDED.none { it in block } &&
            (block in PLACE_EXACT || PLACE_SUFFIXES.any { block.endsWith(it) })

    private val MINE_EXACT = setOf(
        "STONE", "DEEPSLATE", "ANDESITE", "DIORITE", "GRANITE", "TUFF", "CALCITE", "DIRT",
        "COARSE_DIRT", "GRASS_BLOCK", "PODZOL", "MYCELIUM", "MUD", "CLAY", "SAND", "RED_SAND", "GRAVEL",
        "SANDSTONE", "RED_SANDSTONE", "TERRACOTTA", "ICE", "PACKED_ICE", "BLUE_ICE", "SNOW_BLOCK", "OBSIDIAN",
        "NETHERRACK", "BLACKSTONE", "BASALT", "SOUL_SAND", "SOUL_SOIL", "MAGMA_BLOCK", "GLOWSTONE",
        "NETHER_WART_BLOCK", "WARPED_WART_BLOCK", "SHROOMLIGHT", "END_STONE", "ANCIENT_DEBRIS",
        "AMETHYST_BLOCK", "DRIPSTONE_BLOCK", "MOSS_BLOCK", "SCULK", "MELON", "PUMPKIN", "PRISMARINE",
    )

    /** Blocks that generate in the world; never wall-mounted, potted or placed-only variants. */
    fun isMineTarget(block: String): Boolean =
        "WALL" !in block && "POTTED" !in block && !block.startsWith("STRIPPED_") &&
            (block in MINE_EXACT || block.endsWith("_ORE") ||
                (block.endsWith("_LOG") || block.endsWith("_STEM")) && block !in setOf("MELON_STEM", "PUMPKIN_STEM"))

    private val NETHER = 5..122
    private val SURFACE = 60..256
    private val DEEPSLATE_LAYER = -64..8

    // REQ-304: where each mining target naturally generates in quantity (Java 1.18+ worlds).
    // Kept conservative: a block missing here gets no Y condition at all, so the generator
    // never asks for a block outside the band it occurs in (e.g. snow blocks below Y=0).
    private val MINE_Y_RANGES =
        mapOf(
            "STONE" to 0..256, "DEEPSLATE" to DEEPSLATE_LAYER, "TUFF" to -64..16,
            "ANDESITE" to 0..128, "DIORITE" to 0..128, "GRANITE" to 0..128,
            "CALCITE" to -58..30, "AMETHYST_BLOCK" to -58..30,
            "DIRT" to 0..160, "GRAVEL" to -64..256, "CLAY" to -64..64,
            "COARSE_DIRT" to 60..200, "GRASS_BLOCK" to SURFACE, "PODZOL" to 60..160, "MYCELIUM" to 60..90,
            "MUD" to 58..80, "SAND" to 40..128, "RED_SAND" to 60..128, "SANDSTONE" to 40..128,
            "RED_SANDSTONE" to 50..128, "TERRACOTTA" to SURFACE,
            "ICE" to 50..80, "PACKED_ICE" to 50..200, "BLUE_ICE" to 40..80, "SNOW_BLOCK" to 80..256,
            "DRIPSTONE_BLOCK" to -50..50, "MOSS_BLOCK" to -50..60, "SCULK" to -60..0,
            "MELON" to 60..120, "PUMPKIN" to 60..160, "PRISMARINE" to 30..62,
            "NETHERRACK" to NETHER, "BLACKSTONE" to NETHER, "BASALT" to NETHER, "SOUL_SAND" to NETHER,
            "SOUL_SOIL" to NETHER, "GLOWSTONE" to NETHER, "NETHER_WART_BLOCK" to NETHER,
            "WARPED_WART_BLOCK" to NETHER, "SHROOMLIGHT" to NETHER, "CRIMSON_STEM" to NETHER, "WARPED_STEM" to NETHER,
            "ANCIENT_DEBRIS" to 8..119, "NETHER_GOLD_ORE" to 10..117, "NETHER_QUARTZ_ORE" to 10..117,
            "END_STONE" to 10..80,
            "COAL_ORE" to 0..256, "IRON_ORE" to 0..256, "COPPER_ORE" to 0..112, "GOLD_ORE" to 0..32,
            "REDSTONE_ORE" to 0..15, "LAPIS_ORE" to 0..64, "DIAMOND_ORE" to 0..16, "EMERALD_ORE" to 0..256,
            "DEEPSLATE_COAL_ORE" to -8..8, "DEEPSLATE_IRON_ORE" to DEEPSLATE_LAYER,
            "DEEPSLATE_COPPER_ORE" to -16..8, "DEEPSLATE_GOLD_ORE" to DEEPSLATE_LAYER,
            "DEEPSLATE_REDSTONE_ORE" to DEEPSLATE_LAYER, "DEEPSLATE_LAPIS_ORE" to DEEPSLATE_LAYER,
            "DEEPSLATE_DIAMOND_ORE" to DEEPSLATE_LAYER, "DEEPSLATE_EMERALD_ORE" to -16..8,
        )

    /** Natural Y band for a mining target, or null when unknown (the quest then gets no Y condition). */
    fun mineYRange(block: String): IntRange? {
        val surfaceWood = block.endsWith("_LOG") || block == "MUSHROOM_STEM"
        return MINE_Y_RANGES[block] ?: SURFACE.takeIf { surfaceWood }
    }

    // Mobs that only live in one band. Mobs missing here can be fought, bred or lured at any height.
    private val MOB_Y_RANGES =
        mapOf(
            "BLAZE" to NETHER, "GHAST" to NETHER, "MAGMA_CUBE" to NETHER, "ZOMBIFIED_PIGLIN" to NETHER,
            "PIGLIN" to NETHER, "PIGLIN_BRUTE" to NETHER, "HOGLIN" to NETHER, "WITHER_SKELETON" to NETHER,
            "SHULKER" to 40..200, "GUARDIAN" to 30..62, "ELDER_GUARDIAN" to 30..62,
            "WARDEN" to -60..0, "BREEZE" to -40..0, "PHANTOM" to SURFACE, "CREAKING" to 60..120,
            "HUSK" to 50..128, "STRAY" to SURFACE,
            "PILLAGER" to 55..200, "VINDICATOR" to 55..200, "EVOKER" to 55..200, "RAVAGER" to 55..200,
        )

    // Mobs whose fight height is too unpredictable for a Y condition.
    private val NO_Y_MOBS = setOf("ENDER_DRAGON")

    /** Natural Y band for a kill-quest mob, or null when it can be fought at any height. */
    fun mobYRange(entity: String): IntRange? = MOB_Y_RANGES[entity]

    /** False for mobs that must never get a Y condition. */
    fun mobAllowsY(entity: String): Boolean = entity !in NO_Y_MOBS

    private val SMELT_TARGETS = setOf(
        "IRON_INGOT", "GOLD_INGOT", "COPPER_INGOT", "IRON_NUGGET", "GOLD_NUGGET", "NETHERITE_SCRAP", "GLASS",
        "STONE", "SMOOTH_STONE", "DEEPSLATE", "BRICK", "NETHER_BRICK", "TERRACOTTA", "CHARCOAL", "DRIED_KELP",
        "COOKED_BEEF", "COOKED_PORKCHOP", "COOKED_CHICKEN", "COOKED_MUTTON", "COOKED_RABBIT", "COOKED_COD",
        "COOKED_SALMON", "BAKED_POTATO", "SMOOTH_SANDSTONE", "SMOOTH_QUARTZ", "CRACKED_STONE_BRICKS",
    )

    /** Everyday furnace goods; not glazed terracotta, dyes or other one-off smelts. */
    fun isSmeltTarget(item: String): Boolean = item in SMELT_TARGETS

    private val CRAFT_EXCLUDED = listOf("WAXED", "EXPOSED", "WEATHERED", "OXIDIZED")

    /** Any crafting-table item except copper's waxed and weathered variants. */
    fun isCraftTarget(item: String): Boolean = CRAFT_EXCLUDED.none { it in item }
}
