package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.PortraitFramingMode;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reusable head-centered portrait framing math aligning native-model actors (such as short
 * Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, or tall mobs) and species-scaled MCA views
 * into the caller's portrait viewport without clipping or double-scaling.
 */
public final class PortraitFraming {

    /** Adult standing villager eye height used as the baseline reference when framing a proxy. */
    public static final float DEFAULT_REFERENCE_EYE_HEIGHT = 1.62F;
    private static final float MIN_SCALE = 0.55F;
    private static final float MAX_SCALE = 1.85F;
    private static final float MIN_OVERRIDE_SCALE = 0.25F;
    private static final float MAX_OVERRIDE_SCALE = 4.0F;
    private static final float MAX_OVERRIDE_Y_OFFSET = 2.0F;

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile Map<String, SpeciesOverride> cachedOverrides;
    private static volatile List<String> cachedRawList;

    private PortraitFraming() {
    }

    /** Result of aligning a rendered entity's head/eyes to the caller's reference head position. */
    public record Transform(float scale, float translateY) {
        public static final Transform IDENTITY = new Transform(1.0F, 0.0F);

        public boolean isIdentity() {
            return Math.abs(scale - 1.0F) < 1.0E-4F && Math.abs(translateY) < 1.0E-4F;
        }
    }

    /** Validated per-entity-type scale and Y-offset override from client config. */
    public record SpeciesOverride(float scaleMultiplier, float yOffsetBlocks) {
    }

    /**
     * Computes the uniform scale and Y translation (in entity-local blocks, Y-up from feet) needed
     * so an entity with standing eye height {@code subjectEyeHeight} and height
     * {@code subjectBbHeight} places its eyes at {@code referenceEyeHeight}.
     */
    public static Transform alignNativeActor(float referenceEyeHeight,
                                             float subjectEyeHeight,
                                             float subjectBbHeight,
                                             SpeciesOverride override) {
        if (!Float.isFinite(referenceEyeHeight) || referenceEyeHeight <= 0.1F) {
            referenceEyeHeight = DEFAULT_REFERENCE_EYE_HEIGHT;
        }
        float safeHeight = Float.isFinite(subjectBbHeight) && subjectBbHeight > 0.15F
                ? subjectBbHeight : referenceEyeHeight / 0.85F;
        float safeEye = Float.isFinite(subjectEyeHeight) && subjectEyeHeight > 0.1F
                ? subjectEyeHeight : safeHeight * 0.80F;

        // Keep head proportion readable across very short (Ribbit ~0.85m) and tall mobs without
        // over-magnifying hats/ears or shrinking heads into whole-body thumbnails.
        float ratio = safeHeight < 1.35F
                ? Mth.clamp((1.45F / safeHeight), 1.0F, 1.55F)
                : (safeHeight > 2.25F ? Mth.clamp(1.95F / safeHeight, MIN_SCALE, 1.0F) : 1.0F);
        float extraScale = override == null ? 1.0F : override.scaleMultiplier();
        float extraY = override == null ? 0.0F : override.yOffsetBlocks();
        float scale = Mth.clamp(ratio * extraScale, MIN_SCALE, MAX_SCALE);
        float translateY = referenceEyeHeight - (safeEye * scale) + extraY;
        return new Transform(scale, translateY);
    }

    /**
     * Computes the Y alignment needed when drawing a species-scaled MCA view (which already scales
     * its own poseStack by {@code speciesScaleY}) inside a portrait framed for an unscaled villager.
     */
    public static Transform alignScaledMcaView(float referenceEyeHeight,
                                               float speciesScaleY,
                                               SpeciesOverride override) {
        if (!Float.isFinite(referenceEyeHeight) || referenceEyeHeight <= 0.1F) {
            referenceEyeHeight = DEFAULT_REFERENCE_EYE_HEIGHT;
        }
        float sy = Float.isFinite(speciesScaleY) && speciesScaleY > 0.1F ? speciesScaleY : 1.0F;
        float extraScale = override == null ? 1.0F : override.scaleMultiplier();
        float extraY = override == null ? 0.0F : override.yOffsetBlocks();
        // Account for scaling exactly once: caller applies speciesScale, we align the resulting eye height.
        float totalScaleY = sy * extraScale;
        float translateY = referenceEyeHeight * (1.0F - totalScaleY) + extraY;
        return new Transform(extraScale, translateY);
    }

    /** Computes the active portrait alignment for a native actor drawn in place of {@code reference}. */
    public static Transform forNativeActor(LivingEntity reference, LivingEntity actor) {
        if (actor == null || ConfigAccess.enumValue(McaMobCompatConfig.CLIENT.portraitFraming, PortraitFramingMode.AUTO)
                != PortraitFramingMode.AUTO) {
            return Transform.IDENTITY;
        }
        float refEye = reference == null ? DEFAULT_REFERENCE_EYE_HEIGHT : standingEyeHeight(reference);
        float actorEye = standingEyeHeight(actor);
        float actorHeight = standingHeight(actor);
        ResourceLocation key = EntityType.getKey(actor.getType());
        SpeciesOverride override = key == null ? null : overrides().get(key.toString().toLowerCase(Locale.ROOT));
        return alignNativeActor(refEye, actorEye, actorHeight, override);
    }

    /** Computes the active portrait alignment for a species-scaled MCA view drawn in place of {@code reference}. */
    public static Transform forScaledMcaView(LivingEntity reference, LivingEntity actor, float speciesScaleY) {
        if (actor == null || ConfigAccess.enumValue(McaMobCompatConfig.CLIENT.portraitFraming, PortraitFramingMode.AUTO)
                != PortraitFramingMode.AUTO) {
            return Transform.IDENTITY;
        }
        float refEye = reference == null ? DEFAULT_REFERENCE_EYE_HEIGHT : standingEyeHeight(reference);
        ResourceLocation key = EntityType.getKey(actor.getType());
        SpeciesOverride override = key == null ? null : overrides().get(key.toString().toLowerCase(Locale.ROOT));
        return alignScaledMcaView(refEye, speciesScaleY, override);
    }

    private static float standingEyeHeight(LivingEntity entity) {
        try {
            float h = entity.getEyeHeight(Pose.STANDING);
            if (Float.isFinite(h) && h > 0.1F) {
                return h;
            }
        } catch (RuntimeException ignored) {
        }
        return entity.getBbHeight() * 0.80F;
    }

    private static float standingHeight(LivingEntity entity) {
        if (entity.getPose() == Pose.STANDING) {
            float bb = entity.getBbHeight();
            if (Float.isFinite(bb) && bb > 0.1F) {
                return bb;
            }
        }
        float typeHeight = entity.getType().getHeight();
        if (Float.isFinite(typeHeight) && typeHeight > 0.1F) {
            return entity.isBaby() ? typeHeight * 0.5F : typeHeight;
        }
        return entity.getBbHeight();
    }

    private static Map<String, SpeciesOverride> overrides() {
        List<? extends String> raw = ConfigAccess.strings(McaMobCompatConfig.CLIENT.portraitSpeciesAdjustments, List.of());
        List<String> copy = raw == null ? List.of() : raw.stream().filter(s -> s != null).map(Object::toString).toList();
        if (cachedOverrides != null && copy.equals(cachedRawList)) {
            return cachedOverrides;
        }
        Map<String, SpeciesOverride> parsed = parseOverrides(copy, warning -> {
            if (WARNED.add(warning)) {
                McaMobCompat.LOGGER.warn("[rendering.portraitSpeciesAdjustments] {}", warning);
            }
        });
        cachedRawList = copy;
        cachedOverrides = parsed;
        return parsed;
    }

    /** Pure parser for {@code "<namespace:entity>=<scale>,<yOffset>"} entries; unit-tested directly. */
    static Map<String, SpeciesOverride> parseOverrides(List<String> entries,
                                                       java.util.function.Consumer<String> onWarning) {
        if (entries == null || entries.isEmpty()) {
            return Map.of();
        }
        Map<String, SpeciesOverride> result = new LinkedHashMap<>();
        for (String raw : entries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String trimmed = raw.trim();
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq == trimmed.length() - 1) {
                if (onWarning != null) {
                    onWarning.accept("Ignored malformed entry '" + trimmed + "' (expected 'ns:entity=scale,yOffset')");
                }
                continue;
            }
            String id = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            if (!id.contains(":")) {
                if (onWarning != null) {
                    onWarning.accept("Ignored entry without namespace '" + id + "'");
                }
                continue;
            }
            String[] parts = trimmed.substring(eq + 1).split(",");
            if (parts.length != 2) {
                if (onWarning != null) {
                    onWarning.accept("Ignored entry '" + trimmed + "' (expected scale,yOffset)");
                }
                continue;
            }
            try {
                float scale = Float.parseFloat(parts[0].trim());
                float yOffset = Float.parseFloat(parts[1].trim());
                if (!Float.isFinite(scale) || scale < MIN_OVERRIDE_SCALE || scale > MAX_OVERRIDE_SCALE
                        || !Float.isFinite(yOffset) || Math.abs(yOffset) > MAX_OVERRIDE_Y_OFFSET) {
                    if (onWarning != null) {
                        onWarning.accept("Ignored out-of-range portrait adjustment '" + trimmed + "'");
                    }
                    continue;
                }
                result.put(id, new SpeciesOverride(scale, yOffset));
            } catch (NumberFormatException e) {
                if (onWarning != null) {
                    onWarning.accept("Ignored non-numeric portrait adjustment '" + trimmed + "'");
                }
            }
        }
        return Collections.unmodifiableMap(result);
    }

    public static void invalidate() {
        cachedOverrides = null;
        cachedRawList = null;
        WARNED.clear();
    }
}
