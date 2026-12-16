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
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Replaces native voice sounds with MCA's own gendered/pitched villager voices for bridged actors
 * that are currently presented as MCA characters, respecting client voice toggles and MCA's own
 * voice settings.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CharacterSoundHandler {

    private static final double MATCH_RADIUS_SQ = 4.0D;
    private static final double GENERIC_MATCH_RADIUS_SQ = 2.25D;

    private enum ResolutionKind {
        UNCHANGED,
        SILENCE,
        REPLACE
    }

    private record VoiceResolution(ResolutionKind kind, ResourceLocation targetId, SoundEvent sound, float pitch) {
        static final VoiceResolution PASS = new VoiceResolution(ResolutionKind.UNCHANGED, null, null, 1.0F);
        static final VoiceResolution MUTE = new VoiceResolution(ResolutionKind.SILENCE, null, null, 1.0F);
    }

    private CharacterSoundHandler() {
    }

    /** Exact entity-id handler for server-broadcast entity-bound vocal packets (falls, wounds, ambient). */
    @SubscribeEvent
    public static void onPlaySoundAtEntity(PlayLevelSoundEvent.AtEntity event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob actor)
                || event.getSound() == null) {
            return;
        }
        ResourceLocation soundId = BuiltInRegistries.SOUND_EVENT.getKey(event.getSound().value());
        VoiceResolution res = resolveVoice(actor, soundId, true);
        if (res.kind() == ResolutionKind.SILENCE) {
            event.setCanceled(true);
        } else if (res.kind() == ResolutionKind.REPLACE && res.sound() != null) {
            event.setSound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(res.sound()));
            event.setNewPitch(res.pitch());
        }
    }

    /** Position-based fallback for non-entity-bound third-party sounds (never re-processes EntityBound). */
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance original = event.getSound();
        if (original == null || original instanceof EntityBoundSoundInstance) {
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

        VoiceResolution res = resolveVoice(match.actor(), original.getLocation(), false);
        if (res.kind() == ResolutionKind.SILENCE) {
            event.setSound(null);
        } else if (res.kind() == ResolutionKind.REPLACE && res.targetId() != null) {
            event.setSound(new SimpleSoundInstance(
                    res.targetId(),
                    original.getSource(),
                    1.0F,
                    res.pitch(),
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
    }

    private static VoiceResolution resolveVoice(Mob actor, ResourceLocation soundId, boolean exactEntity) {
        if (actor == null || soundId == null
                || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaVoices, true)) {
            return VoiceResolution.PASS;
        }
        ProxyPairs.Pair pair = ProxyPairs.clientPairOfActor(actor);
        if (!ClientAppearancePolicy.shouldRenderAsMca(actor, pair)) {
            return VoiceResolution.PASS;
        }
        CharacterVoices.Classification sound = CharacterVoices.classify(soundId);
        if (sound == null) {
            return VoiceResolution.PASS;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        CharacterVoices.VoiceCategory category = CharacterVoices.categoryOf(adapter);
        boolean exactGenericHostile = exactEntity
                && (sound.family() == CharacterVoices.SoundFamily.GENERIC
                || sound.family() == CharacterVoices.SoundFamily.HOSTILE);
        if ((!exactGenericHostile && !CharacterVoices.matches(sound, category, EntityType.getKey(actor.getType())))
                || !CharacterVoices.isCategoryEnabled(category)) {
            return VoiceResolution.PASS;
        }
        Villager identity = ProxyPairs.clientIdentityOf(actor.level(), pair);
        if (identity == null) {
            return VoiceResolution.PASS;
        }
        ResourceLocation targetId;
        if (!McaBinding.usesMcaVoices()) {
            if (!McaBinding.usesVanillaVoices()) {
                return VoiceResolution.MUTE;
            }
            if (sound.family() == CharacterVoices.SoundFamily.VILLAGER) {
                return VoiceResolution.PASS;
            }
            targetId = CharacterVoices.vanillaVillagerSoundLocation(sound.kind());
            if (targetId == null || !BuiltInRegistries.SOUND_EVENT.containsKey(targetId)) {
                return VoiceResolution.PASS;
            }
        } else {
            boolean female = "FEMALE".equals(McaBinding.gender(identity).orElse("MALE"));
            targetId = CharacterVoices.mcaSoundLocation(sound.kind(), female, actor.isSleeping());
            if (targetId == null) {
                return VoiceResolution.MUTE;
            }
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(targetId)) {
                return VoiceResolution.PASS;
            }
        }
        SoundEvent resolved = BuiltInRegistries.SOUND_EVENT.get(targetId);
        if (resolved == null) {
            return VoiceResolution.PASS;
        }
        return new VoiceResolution(ResolutionKind.REPLACE, targetId, resolved, identity.getVoicePitch());
    }

    private record MatchedActor(Mob actor, double distSq) {
    }

    private static MatchedActor findPairedActor(ClientLevel level, CharacterVoices.Classification sound,
                                                double x, double y, double z, double maxDistSq) {
        Mob best = null;
        double bestDistSq = maxDistSq;
        for (ProxyPairs.Pair pair : ProxyPairs.clientPairs(level).values()) {
            Entity entity = level.getEntity(pair.guardId());
            if (!(entity instanceof Mob mob) || !mob.getUUID().equals(pair.guard())) {
                continue;
            }
            double distSq = distanceSq(mob, x, y, z);
            if (distSq > bestDistSq || !ClientAppearancePolicy.shouldRenderAsMca(mob, pair)) {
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

    private static boolean hasCloserUnpairedOwner(ClientLevel level, CharacterVoices.Classification sound,
                                                  Mob pairedActor, double x, double y, double z, double bestDistSq) {
        if (sound.family() != CharacterVoices.SoundFamily.VILLAGER
                && sound.family() != CharacterVoices.SoundFamily.GENERIC
                && sound.family() != CharacterVoices.SoundFamily.HOSTILE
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
                    if (ClientAppearancePolicy.shouldRenderAsMca(candidate, candidatePair)) {
                        continue;
                    }
                }
            } else if (sound.family() == CharacterVoices.SoundFamily.SEA_DWELLER) {
                if (ClientAppearancePolicy.shouldRenderAsMca(candidate, candidatePair)) {
                    continue;
                }
                if (!(candidate instanceof net.minecraft.world.entity.animal.Squid
                        || candidate instanceof net.minecraft.world.entity.monster.Guardian
                        || dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter.INSTANCE.supports(candidate))) {
                    continue;
                }
            } else {
                if (ClientAppearancePolicy.shouldRenderAsMca(candidate, candidatePair)) {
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
