package com.autobow.mixin;

import com.autobow.AutoBowController;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Saat Auto Bow sedang charge, abaikan stopUsingItem() dari luar (mis. Minecraft menganggap tombol klik kanan
 * dilepas karena ESC/chat/inventory dibuka). Auto Bow sendiri selalu melepas "kunci" dulu sebelum memanggilnya.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Inject(method = "stopUsingItem", at = @At("HEAD"), cancellable = true)
    private void autobow$keepCharging(PlayerEntity player, CallbackInfo ci) {
        if (AutoBowController.ownsUse()) ci.cancel();
    }
}
