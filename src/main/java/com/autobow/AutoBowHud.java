package com.autobow;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

public final class AutoBowHud {
    private AutoBowHud() {}

    public static void render(DrawContext ctx, RenderTickCounter tc) {
        MinecraftClient mc = MinecraftClient.getInstance();
        AutoBowConfig cfg = AutoBowConfig.get();
        if (!cfg.enabled || !cfg.showHud || mc.player == null || mc.options.hudHidden) return;

        TextRenderer tr = mc.textRenderer;
        AutoBowController.State st = AutoBowController.state;
        int col;
        String label;
        switch (st) {
            case CHARGING -> { col = 0xFFFBBF24; label = "MENEMBAK"; }
            case SEARCHING -> { col = 0xFF38E1C8; label = "MEMINDAI"; }
            case NO_ARROWS -> { col = 0xFFF87171; label = "ARROW HABIS"; }
            case NO_BOW -> { col = 0xFFF87171; label = "TANPA BOW"; }
            case BOW_CRITICAL -> { col = 0xFFF87171; label = "BOW KRITIS"; }
            case PAUSED -> { col = 0xFF8B93AD; label = "JEDA"; }
            default -> { col = 0xFF8B93AD; label = "NONAKTIF"; }
        }

        int x = 6, y = 6, w = 156, h = 50;
        ctx.fill(x, y, x + w, y + h, 0xC00E1322);
        ctx.fill(x, y, x + 3, y + h, col);
        ctx.fill(x + 3, y, x + w, y + 1, 0xFF2B3558);
        ctx.fill(x + 3, y + h - 1, x + w, y + h, 0xFF2B3558);

        ctx.drawTextWithShadow(tr, "AUTO BOW", x + 8, y + 5, 0xFFE6EAF5);
        ctx.drawTextWithShadow(tr, label, x + w - 6 - tr.getWidth(label), y + 5, col);

        if (!AutoBowController.targetName.isEmpty()) {
            String n = tr.trimToWidth(AutoBowController.targetName, w - 60);
            ctx.drawTextWithShadow(tr, "> " + n, x + 8, y + 17, 0xFFE6EAF5);
            String d = String.format("%.1fm", AutoBowController.targetDist);
            ctx.drawTextWithShadow(tr, d, x + w - 6 - tr.getWidth(d), y + 17, 0xFF8B93AD);
        } else {
            ctx.drawTextWithShadow(tr, "Tidak ada target", x + 8, y + 17, 0xFF8B93AD);
        }

        // durabilitas bow
        float pct = AutoBowController.bowPercent;
        if (pct >= 0) {
            int bw = w - 16;
            int bc = pct <= cfg.warnPercent ? 0xFFF87171 : pct <= 40 ? 0xFFFBBF24 : 0xFF4ADE80;
            ctx.fill(x + 8, y + 30, x + 8 + bw, y + 34, 0xFF1A2138);
            ctx.fill(x + 8, y + 30, x + 8 + (int) (bw * Math.min(1f, pct / 100f)), y + 34, bc);
            ctx.drawTextWithShadow(tr, "Bow " + (int) pct + "%", x + 8, y + 38, bc);
        } else {
            ctx.drawTextWithShadow(tr, "Bow: -", x + 8, y + 38, 0xFF8B93AD);
        }
        // progress charge
        if (st == AutoBowController.State.CHARGING) {
            int cw = 56, cx = x + w - 6 - cw;
            ctx.fill(cx, y + 40, cx + cw, y + 44, 0xFF1A2138);
            ctx.fill(cx, y + 40, cx + (int) (cw * AutoBowController.chargeProgress), y + 44, 0xFFFBBF24);
        }

        // banner peringatan bow hampir hancur
        if (AutoBowController.durWarn) {
            boolean blink = (System.currentTimeMillis() / 350) % 2 == 0;
            boolean crit = AutoBowController.durCritical;
            String msg = crit ? "BOW HAMPIR HANCUR!  Sisa " + AutoBowController.bowRemaining
                    : "Durabilitas bow rendah: " + (int) AutoBowController.bowPercent + "%";
            int tw = tr.getWidth(msg) + 34;
            int sw = ctx.getScaledWindowWidth();
            int bx = (sw - tw) / 2, by = 24;
            ctx.fill(bx - 1, by - 1, bx + tw + 1, by + 19, blink ? 0xFFFF5555 : 0xFF8A2C2C);
            ctx.fill(bx, by, bx + tw, by + 18, blink ? 0xF0991B1B : 0xF0560E0E);
            ctx.fill(bx + 5, by + 3, bx + 17, by + 15, 0xFFFBBF24);
            ctx.drawTextWithShadow(tr, "!", bx + 10, by + 5, 0xFF1A1205);
            ctx.drawTextWithShadow(tr, msg, bx + 24, by + 5, 0xFFFFFFFF);
        }
    }
}
