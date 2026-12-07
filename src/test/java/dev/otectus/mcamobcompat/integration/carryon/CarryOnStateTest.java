package dev.otectus.mcamobcompat.integration.carryon;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.event.ProxyShapeHandler;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CarryOnStateTest {

    @Test
    void recognisesCarryTagAndReadsTypesAndCarriedEntity() {
        CompoundTag invalid = new CompoundTag();
        invalid.putString(CarryOnState.TYPE, CarryOnState.NOTHING);
        invalid.putBoolean(CarryOnState.KEY_PRESSED, false);
        invalid.putInt(CarryOnState.TICK, 0);
        assertTrue(CarryOnState.isCarryTag(invalid));
        assertFalse(CarryOnState.carrying(invalid));
        assertNull(CarryOnState.carriedEntity(invalid));

        CompoundTag block = invalid.copy();
        block.putString(CarryOnState.TYPE, "BLOCK");
        assertTrue(CarryOnState.carrying(block));
        assertNull(CarryOnState.carriedEntity(block));

        UUID actor = UUID.randomUUID();
        CompoundTag entityTag = new CompoundTag();
        entityTag.putUUID("UUID", actor);
        CompoundTag carryingEntity = invalid.copy();
        carryingEntity.putString(CarryOnState.TYPE, CarryOnState.CARRIES_ENTITY);
        carryingEntity.put(CarryOnState.ENTITY, entityTag);
        assertTrue(CarryOnState.carrying(carryingEntity));
        assertEquals(actor, CarryOnState.carriedEntity(carryingEntity));

        CompoundTag unrelated = new CompoundTag();
        unrelated.putString(CarryOnState.TYPE, CarryOnState.CARRIES_ENTITY);
        assertFalse(CarryOnState.isCarryTag(unrelated), "Missing keyPressed and tick must not match.");
    }

    @Test
    void carriedProxyOffsetsClearReachAndShrinkWithinGuardBounds() {
        assertTrue(CharacterTransport.CARRIER_Y_OFFSET > 6.0D,
                "Carried proxy must park well above the carrier's eyes and placement ray.");
        assertTrue(ProxyShapeHandler.CARRIED_PROXY_SIZE > 0.0F
                        && ProxyShapeHandler.CARRIED_PROXY_SIZE < GuardProxy.PROXY_WIDTH,
                "Carried proxy dimensions must be positive and strictly smaller than normal proxy width.");
    }
}
