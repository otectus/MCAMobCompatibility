package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces native voice sounds with MCA's own gendered/pitched villager voices for bridged actors
 * that are currently presented as MCA characters, respecting client voice toggles and MCA's own
 * voice settings.
 *
 * <p>Unconverted actors (without an active {@link ProxyPairs.Pair}, with {@code mcaAppearance == false},
 * listed in {@code nativeRenderTypes}, or with voices disabled for their category) keep their native
 * sounds untouched.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CharacterSoundHandler {

    /** Maximum squared distance between a sound origin and the paired actor's position. */
    private static final double MATCH_RADIUS_SQ = 4.0D;

    /** Tighter squared distance for shared {@code minecraft:entity.generic.hurt/death}. */
    private static final double GENERIC_MATCH_RADIUS_SQ = 2.25D;

    private CharacterSoundHandler() {
    }

    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance original = event.getSound();
        if (original == null) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || ProxyPairs.clientPairCount(level) == 0
                || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaAppearance, true)
                || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaVoices, true)) {
            return;
        }
        CharacterVoices.Classification sound = CharacterVoices.classify(original.getLocation());
        if (sound == null) {
            return;
        }
        if (sound.family() == CharacterVoices.SoundFamily.GENERIC && original.getSource() == SoundSource.PLAYERS) {
            return;
        }

        double maxDistSq = sound.family() == CharacterVoices.SoundFamily.GENERIC
                ? GENERIC_MATCH_RADIUS_SQ : MATCH_RADIUS_SQ;
        MatchedActor match = findPairedActor(level, sound, original.getX(), original.getY(), original.getZ(), maxDistSq);
        if (match == null) {
            return;
        }
        if (hasCloserUnpairedOwner(level, sound, match.actor(), original.getX(), original.getY(), original.getZ(),
                match.distSq())) {
            return;
        }

        Villager identity = ProxyPairs.clientIdentityOf(match.actor());
        if (identity == null) {
            return;
        }
        ResourceLocation targetId;
        if (!McaBinding.usesMcaVoices()) {
            if (!McaBinding.usesVanillaVoices()) {
                event.setSound(null);
                return;
            }
            if (sound.family() == CharacterVoices.SoundFamily.VILLAGER) {
                return;
            }
            targetId = CharacterVoices.vanillaVillagerSoundLocation(sound.kind());
            if (targetId == null || !BuiltInRegistries.SOUND_EVENT.containsKey(targetId)) {
                return;
            }
        } else {
            boolean female = "FEMALE".equals(McaBinding.gender(identity).orElse("MALE"));
            targetId = CharacterVoices.mcaSoundLocation(sound.kind(), female, match.actor().isSleeping());
            if (targetId == null) {
                // Normal adult MCA villagers are silent on ambient ticks.
                event.setSound(null);
                return;
            }
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(targetId)) {
                return;
            }
        }
        float pitch = identity.getVoicePitch();
        event.setSound(new SimpleSoundInstance(
                targetId,
                original.getSource(),
                1.0F,
                pitch,
                SoundInstance.createUnseededRandom(),
                original.isLooping(),
                original.getDelay(),
                original.getAttenuation(),
                original.getX(),
                original.getY(),
                original.getZ(),
                original.isRelative()
        ));
    }

    private record MatchedActor(Mob actor, double distSq) {
    }

    private static MatchedActor findPairedActor(ClientLevel level, CharacterVoices.Classification sound,
                                                double x, double y, double z, double maxDistSq) {
        Mob best = null;
        double bestDistSq = maxDistSq;
        for (ProxyPairs.Pair pair : ProxyPairs.clientPairs(level).values()) {
            if (!pair.mcaAppearance()) {
                continue;
            }
            Entity entity = level.getEntity(pair.guardId());
            if (!(entity instanceof Mob mob) || !mob.getUUID().equals(pair.guard())) {
                continue;
            }
            double distSq = distanceSq(mob, x, y, z);
            if (distSq > bestDistSq || NativeRenderTypes.drawnNatively(mob.getType())) {
                continue;
            }
            NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(mob);
            CharacterVoices.VoiceCategory category = CharacterVoices.categoryOf(adapter);
            if (!CharacterVoices.matches(sound, category, EntityType.getKey(mob.getType()))
                    || !CharacterVoices.isCategoryEnabled(category)) {
                continue;
            }
            bestDistSq = distSq;
            best = mob;
        }
        return best == null ? null : new MatchedActor(best, bestDistSq);
    }

    /**
     * For shared vanilla sounds ({@code entity.villager.*}, {@code entity.generic.*}, and Sea Dwellers'
     * reused squid/guardian sounds), refuses replacement if an unpaired or natively drawn mob that emits
     * that sound is strictly closer to the sound origin.
     */
    private static boolean hasCloserUnpairedOwner(ClientLevel level, CharacterVoices.Classification sound,
                                                  Mob pairedActor, double x, double y, double z, double bestDistSq) {
        if (sound.family() != CharacterVoices.SoundFamily.VILLAGER
                && sound.family() != CharacterVoices.SoundFamily.GENERIC
                && sound.family() != CharacterVoices.SoundFamily.SEA_DWELLER
                && sound.family() != CharacterVoices.SoundFamily.PIGLIN) {
            return false;
        }
        AABB box = new AABB(x - 2.0D, y - 2.0D, z - 2.0D, x + 2.0D, y + 2.0D, z + 2.0D);
        for (Mob candidate : level.getEntitiesOfClass(Mob.class, box)) {
            if (candidate == pairedActor || McaEntities.isMcaVillager(candidate)) {
                continue;
            }
            ProxyPairs.Pair candidatePair = ProxyPairs.clientPairOfActor(candidate);
            if (sound.family() == CharacterVoices.SoundFamily.PIGLIN) {
                boolean nativePiglin = candidate instanceof AbstractPiglin;
                if (!nativePiglin) {
                    if (!isApothecarist(candidate)) {
                        continue;
                    }
                    if (candidatePair != null && candidatePair.mcaAppearance()
                            && !NativeRenderTypes.drawnNatively(candidate.getType())) {
                        continue;
                    }
                }
            } else if (sound.family() == CharacterVoices.SoundFamily.SEA_DWELLER) {
                if (candidatePair != null && candidatePair.mcaAppearance()) {
                    continue;
                }
                if (!(candidate instanceof net.minecraft.world.entity.animal.Squid
                        || candidate instanceof net.minecraft.world.entity.monster.Guardian
                        || dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter.INSTANCE.supports(candidate))) {
                    continue;
                }
            } else {
                if (candidatePair != null && candidatePair.mcaAppearance()) {
                    continue;
                }
                if (sound.family() == CharacterVoices.SoundFamily.VILLAGER && !(candidate instanceof Villager)) {
                    continue;
                }
            }
            if (distanceSq(candidate, x, y, z) < bestDistSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean isApothecarist(Mob candidate) {
        ResourceLocation key = EntityType.getKey(candidate.getType());
        return key != null && ModIds.IRONS_SPELLBOOKS.equals(key.getNamespace())
                && "apothecarist".equals(key.getPath());
    }

    private static double distanceSq(Mob mob, double x, double y, double z) {
        double dx = mob.getX() - x;
        double dz = mob.getZ() - z;
        double dyFeet = mob.getY() - y;
        double dyEye = mob.getEyeY() - y;
        return dx * dx + dz * dz + Math.min(dyFeet * dyFeet, dyEye * dyEye);
    }
}
