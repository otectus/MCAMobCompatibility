package dev.otectus.mcamobcompat.character;

/** Server policy mode for mod-summoned zombie villagers (Z1). */
public enum SummonedZombieVillagerMode {
    /**
     * Follow MCA's zombie-villager settings and select the safest route per spawn:
     * native MCA undead conversion for verified exact vanilla {@code minecraft:zombie_villager}
     * spawns, and visual-only MCA undead rendering for custom subclasses or uncertain contracts.
     */
    AUTO,
    /**
     * Never replace the summoned entity; render eligible summoned zombie villagers using a
     * deterministic client-side MCA undead appearance while keeping the original actor intact.
     */
    VISUAL_ONLY,
    /** Disable Mob Compat summoned zombie villager handling and delegate entirely to upstream. */
    OFF
}
