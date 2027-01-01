package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** 仅在客户端主线程读写。隐身药水和实体标志不代表刺客隐身。 */
public final class AssassinRender {
    private static final Set<UUID> STEALTHED = new HashSet<>();

    private AssassinRender() {}

    public static void update(UUID id, boolean stealthed) {
        if (stealthed) {
            STEALTHED.add(id);
        } else {
            STEALTHED.remove(id);
        }
    }

    public static void clear() {
        STEALTHED.clear();
    }

    public static boolean isAssassinStealthed(Entity entity) {
        return entity instanceof Player && STEALTHED.contains(entity.getUUID());
    }

    public static boolean isLocalPlayerStealthed() {
        return isAssassinStealthed(Minecraft.getInstance().player);
    }

    public static boolean shouldCancelWholeEntityRender(Entity entity) {
        return isAssassinStealthed(entity) && entity != Minecraft.getInstance().player;
    }

    public static boolean shouldHideWearableLayers(Entity entity) {
        return isAssassinStealthed(entity);
    }
}
