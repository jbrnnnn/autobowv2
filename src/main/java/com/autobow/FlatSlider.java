package com.autobow;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Slider integer bergaya datar. */
final class FlatSlider extends ClickableWidget {
    private final int min, max;
    private int value;
    private final IntFunction<String> label;
    private final IntConsumer setter;

    FlatSlider(int x, int y, int w, int h, int min, int max, int value, IntFunction<String> label, IntConsumer setter) {
        super(x, y, w, h, Text.empty());
        this.min = min; this.max = max; this.value = value; this.label = label; this.setter = setter;
    }

    private void fromMouse(double mx) {
        double f = (mx - (getX() + 3)) / (double) (getWidth() - 6);
        f = Math.max(0, Math.min(1, f));
        int v = min + (int) Math.round(f * (max - min));
        if (v != value) { value = v; setter.accept(v); }
    }

    @Override
    protected void renderWidget(DrawContext c, int mx, int my, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        int acc = !active ? 0xFF4A5068 : isHovered() ? 0xFF4FEAD3 : 0xFF38E1C8;
        c.fill(x, y, x + w, y + h, 0xFF2B3558);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF171D33);
        double f = (value - min) / (double) (max - min);
        int fw = (int) ((w - 2) * f);
        c.fill(x + 1, y + 1, x + 1 + fw, y + h - 1, (0x70 << 24) | (acc & 0xFFFFFF));
        c.fill(Math.max(x + 1, x + fw - 1), y + 1, x + 2 + fw, y + h - 1, acc);
        var tr = MinecraftClient.getInstance().textRenderer;
        c.drawCenteredTextWithShadow(tr, tr.trimToWidth(label.apply(value), w - 8), x + w / 2, y + (h - 8) / 2,
                active ? 0xFFE6EAF5 : 0xFF6B7390);
    }

    @Override public void onClick(Click click, boolean doubled) { if (active) fromMouse(click.x()); }
    @Override protected void onDrag(Click click, double dx, double dy) { if (active) fromMouse(click.x()); }
    @Override protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
}
