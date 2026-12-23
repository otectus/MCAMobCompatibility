package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.EntityVitalsMirror;
import dev.otectus.mcamobcompat.character.SummonedZombieVillagerPolicy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.item.ItemStack;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Deterministic client-side visual bridge rendering eligible summoned zombie villagers tagged with
 * {@link SummonedZombieVillagerPolicy#TAG_UNDEAD_VISUAL} as MCA undead zombie villagers without
 * replacing the server entity or creating any social living citizen.
 */
public final class UndeadVisualBridge {

    private static final int LIMIT = 128;
    private static final int DEFAULT_CLOTHING_VARIANTS = 10;
    private static final int DEFAULT_HAIR_VARIANTS = 14;
    private static final Set<String> BUILTIN_PROFESSION_OUTFITS = Set.of(
            "armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman",
            "fletcher", "leatherworker", "librarian", "mason", "nitwit", "none",
            "shepherd", "toolsmith", "weaponsmith");
    private static final Map<UUID, ZombieVillager> VIEWS = new LinkedHashMap<>(32, 0.75F, true);
    private static final Set<EntityType<?>> FAILED = ConcurrentHashMap.newKeySet();

    private UndeadVisualBridge() {
    }

    /** True when {@code entity} should be rendered via the deterministic MCA undead visual bridge. */
    public static boolean handles(Entity entity) {
        if (!(entity instanceof ZombieVillager zv) || zv.isInvisible() || FAILED.contains(zv.getType())) {
            return false;
        }
        if (McaEntities.isMcaZombieVillager(zv) || !zv.getTags().contains(SummonedZombieVillagerPolicy.TAG_UNDEAD_VISUAL)) {
            return false;
        }
        if (!ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaAppearance, true)) {
            return false;
        }
        return !NativeRenderTypes.drawnNatively(zv.getType());
    }

    /** Renders {@code actor} through its deterministic detached MCA undead zombie villager view. */
    public static boolean render(ZombieVillager actor, float partialTick,
                                 PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        if (!(actor.level() instanceof ClientLevel level)) {
            return false;
        }
        ZombieVillager view = viewOf(actor, level);
        if (view == null) {
            return false;
        }
        HumanoidModel<?> model = null;
        NativePoseAdapter.ArmState arms = null;
        AnimationBridge.ArmPoseContext previousArmPose = AnimationBridge.beginArmPose(view, actor);
        poseStack.pushPose();
        try {
            applyPose(actor, view);
            EntityRenderer<? super ZombieVillager> renderer =
                    Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(view);
            if (!Hooks.armed(Hooks.MCA_MODEL_ANIMATION) && renderer instanceof LivingEntityRenderer<?, ?> living) {
                EntityModel<?> base = living.getModel();
                if (base instanceof HumanoidModel<?> humanoid) {
                    model = humanoid;
                    arms = NativePoseAdapter.poseArms(humanoid, actor);
                }
            }
            float yaw = Mth.lerp(partialTick, actor.yRotO, actor.getYRot());
            renderer.render(view, yaw, partialTick, poseStack, buffers, packedLight);
            return true;
        } catch (RuntimeException failure) {
            if (FAILED.add(actor.getType())) {
                McaMobCompat.LOGGER.warn("MCA undead visual bridge failed for {}; falling back to native renderer.",
                        EntityType.getKey(actor.getType()), failure);
            }
            return false;
        } finally {
            AnimationBridge.endArmPose(previousArmPose);
            if (model != null) {
                NativePoseAdapter.restoreArms(model, arms);
            }
            poseStack.popPose();
        }
    }

    private static ZombieVillager viewOf(ZombieVillager actor, ClientLevel level) {
        UUID key = actor.getUUID();
        ZombieVillager cached = VIEWS.get(key);
        if (cached != null && cached.level() == level) {
            return cached;
        }
        boolean female = (key.getLeastSignificantBits() & 1L) != 0L;
        ResourceLocation targetId = female ? McaEntities.FEMALE_ZOMBIE_VILLAGER : McaEntities.MALE_ZOMBIE_VILLAGER;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId).orElse(null);
        if (type == null || !targetId.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type))) {
            return null;
        }
        Entity created = type.create(level);
        if (!(created instanceof ZombieVillager view)) {
            if (created != null) {
                created.discard();
            }
            return null;
        }
        view.setId(CharacterRenderViews.nextSyntheticViewId());
        view.setUUID(key);
        view.setVillagerData(actor.getVillagerData());
        view.setBaby(actor.isBaby());
        seedAppearance(actor, view, key, female);
        VIEWS.put(key, view);
        while (VIEWS.size() > LIMIT) {
            Iterator<Map.Entry<UUID, ZombieVillager>> it = VIEWS.entrySet().iterator();
            it.next();
            it.remove();
        }
        return view;
    }

    private static void seedAppearance(ZombieVillager actor, ZombieVillager view, UUID key, boolean female) {
        ResourceLocation profKey = BuiltInRegistries.VILLAGER_PROFESSION.getKey(actor.getVillagerData().getProfession());
        String profPath = profKey != null ? profKey.getPath() : "none";
        Predicate<ResourceLocation> exists = UndeadVisualBridge::hasClientResource;
        String clothes = deterministicClothes(key, female, profPath, exists);
        String hair = deterministicHair(key, female, exists);
        McaBinding.seedDetachedZombieAppearance(view, key, female, clothes, hair);
    }

    private static boolean hasClientResource(ResourceLocation id) {
        if (id == null) {
            return false;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getResourceManager() != null
                    && mc.getResourceManager().getResource(id).isPresent();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** Deterministic clothing texture id for a detached undead view, verified against available resources. */
    static String deterministicClothes(UUID key, boolean female, String professionPath,
                                       Predicate<ResourceLocation> exists) {
        String gender = female ? "female" : "male";
        Random rng = new Random(key.getMostSignificantBits() * 17L ^ key.getLeastSignificantBits() ^ 0xC107E5L);
        int variant = rng.nextInt(DEFAULT_CLOTHING_VARIANTS);
        if (professionPath != null && BUILTIN_PROFESSION_OUTFITS.contains(professionPath)
                && !"none".equals(professionPath)) {
            ResourceLocation profCandidate = McaMobCompat.location("mca",
                    "skins/clothing/normal/" + gender + "/" + professionPath + "/" + variant + ".png");
            if (exists == null || exists.test(profCandidate)) {
                return profCandidate.toString();
            }
            ResourceLocation profZero = McaMobCompat.location("mca",
                    "skins/clothing/normal/" + gender + "/" + professionPath + "/0.png");
            if (exists.test(profZero)) {
                return profZero.toString();
            }
        }
        ResourceLocation noneCandidate = McaMobCompat.location("mca",
                "skins/clothing/normal/" + gender + "/none/" + variant + ".png");
        if (exists == null || exists.test(noneCandidate)) {
            return noneCandidate.toString();
        }
        return McaMobCompat.location("mca", "skins/clothing/normal/" + gender + "/none/0.png").toString();
    }

    /** Deterministic hair texture id for a detached undead view, verified against available resources. */
    static String deterministicHair(UUID key, boolean female, Predicate<ResourceLocation> exists) {
        String gender = female ? "female" : "male";
        Random rng = new Random(key.getMostSignificantBits() * 29L ^ key.getLeastSignificantBits() ^ 0x4A18L);
        int variant = rng.nextInt(DEFAULT_HAIR_VARIANTS);
        ResourceLocation candidate = McaMobCompat.location("mca",
                "skins/hair/" + gender + "/" + variant + ".png");
        if (exists == null || exists.test(candidate)) {
            return candidate.toString();
        }
        return McaMobCompat.location("mca", "skins/hair/" + gender + "/0.png").toString();
    }

    private static void applyPose(ZombieVillager actor, ZombieVillager view) {
        view.setPos(actor.getX(), actor.getY(), actor.getZ());
        view.xo = actor.xo;
        view.yo = actor.yo;
        view.zo = actor.zo;
        view.setYRot(actor.getYRot());
        view.yRotO = actor.yRotO;
        view.setXRot(actor.getXRot());
        view.xRotO = actor.xRotO;
        view.yBodyRot = actor.yBodyRot;
        view.yBodyRotO = actor.yBodyRotO;
        view.yHeadRot = actor.yHeadRot;
        view.yHeadRotO = actor.yHeadRotO;
        NativePoseAdapter.copyWalk(actor.walkAnimation, view.walkAnimation);
        view.swinging = actor.swinging;
        view.swingingArm = actor.swingingArm;
        view.swingTime = actor.swingTime;
        view.attackAnim = actor.attackAnim;
        view.oAttackAnim = actor.oAttackAnim;
        view.hurtTime = actor.hurtTime;
        view.hurtDuration = actor.hurtDuration;
        view.deathTime = actor.deathTime;
        view.tickCount = actor.tickCount;
        view.setBaby(actor.isBaby());
        view.setAggressive(actor.isAggressive());
        view.setLeftHanded(actor.isLeftHanded());
        view.setVillagerData(actor.getVillagerData());
        EntityVitalsMirror.mirrorNonHealthVitals(actor, view);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = actor.getItemBySlot(slot);
            if (view.getItemBySlot(slot) != worn) {
                view.setItemSlot(slot, worn);
            }
        }
        if (actor.hasCustomName()) {
            view.setCustomName(actor.getCustomName());
            view.setCustomNameVisible(actor.isCustomNameVisible());
        } else {
            view.setCustomName(null);
            view.setCustomNameVisible(false);
        }
    }

    public static void clear() {
        VIEWS.clear();
        FAILED.clear();
    }
}
