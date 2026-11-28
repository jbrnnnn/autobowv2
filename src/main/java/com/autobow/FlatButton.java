package com.autobow;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Tombol datar bergaya modern dengan aksen warna di sisi kiri. */
final class FlatButton extends ClickableWidget {
    private final Supplier<String> label;
    private final IntSupplier accent;
    private final Runnable action;

    FlatButton(int x, int y, int w, int h, Supplier<String> label, IntSupplier accent, Runnable action) {
        super(x, y, w, h, Text.empty());
        this.label = label; this.accent = accent; this.action = action;
    }

    @Override
    protected void renderWidget(DrawContext c, int mx, int my, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int acc = accent.getAsInt();
        boolean hov = isHovered() && active;
        c.fill(x, y, x + w, y + h, hov ? 0xFF4A5A94 : 0xFF2B3558);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, hov ? 0xFF222B4A : 0xFF171D33);
        c.fill(x + 1, y + 1, x + 4, y + h - 1, acc);
        var tr = MinecraftClient.getInstance().textRenderer;
        String s = tr.trimToWidth(label.get(), w - 12);
        c.drawCenteredTextWithShadow(tr, s, x + w / 2 + 1, y + (h - 8) / 2, active ? 0xFFE6EAF5 : 0xFF6B7390);
    }

    @Override
    public void onClick(Click click, boolean doubled) { action.run(); }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
}
