package com.example.j35a.client;

import com.example.j35a.entity.J35AEntity;
import com.example.j35a.visual.GuideLayout;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Locale;

/** Read the actual bindings. Never consume clicks from the driver's movement or camera controls. */
final class ControlGuide {
    private static final int KEY_HEIGHT = 13, KEY_WIDTH = 16, GAP = 2;
    private static final int GROUND = 1, AIR = 2, BOTH = GROUND | AIR;
    private final Row[] rows;

    ControlGuide(Options options) {
        Map<String, Cap> keys = new HashMap<>();
        for (KeyMapping key : options.keyMappings) {
            if (key.getName().startsWith("key.j35a.")) keys.put(key.getName().substring("key.j35a.".length()), new Cap(key));
        }
        Cap w = new Cap(options.keyUp), s = new Cap(options.keyDown);
        Cap a = new Cap(options.keyLeft), d = new Cap(options.keyRight);
        rows = new Row[] {
                new Row(GROUND, "drive", w, s),
                new Row(AIR, "throttle", w, s),
                new Row(GROUND, "steer", a, d),
                new Row(AIR, "yaw", a, d),
                new Row(BOTH, "pitch", keys.get("nose_up"), keys.get("nose_down")),
                new Row(AIR, "roll", keys.get("roll_left"), keys.get("roll_right")),
                new Row(BOTH, "boost", new Cap(options.keyJump)),
                new Row(GROUND, "canopy", keys.get("canopy")),
                new Row(GROUND, "park", keys.get("parked")),
                new Row(AIR, "hold", keys.get("parked")),
                new Row(AIR, "gear", keys.get("gear")),
                new Row(BOTH, "bay", keys.get("bay")),
                new Row(AIR, "missile", keys.get("missile")),
                new Row(AIR, "smoke", keys.get("smoke")),
                new Row(BOTH, "lights", keys.get("lights")),
                new Row(BOTH, "camera", keys.get("chase_camera")),
                new Row(BOTH, "center", keys.get("center_camera")),
                new Row(BOTH, "zoom", keys.get("zoom_in"), keys.get("zoom_out")),
                new Row(BOTH, "cabin", keys.get("cabin")),
                new Row(BOTH, "hide", keys.get("guide"))
        };
    }

    private static final class Cap {
        private final KeyMapping mapping;
        private InputConstants.Key bound;
        private Language language;
        private String text;
        private long litUntil;

        Cap(KeyMapping mapping) { this.mapping = mapping; }

        void update(long time) {
            var key = KeyBindingHelper.getBoundKeyOf(mapping);
            if (bound != key || language != Language.getInstance()) {
                bound = key;
                language = Language.getInstance();
                text = switch (bound.getName()) {
                    case "key.keyboard.up" -> "↑";
                    case "key.keyboard.down" -> "↓";
                    case "key.keyboard.left" -> "←";
                    case "key.keyboard.right" -> "→";
                    case "key.keyboard.unknown" -> "—";
                    default -> mapping.getTranslatedKeyMessage().getString();
                };
                if (text.length() == 1) text = text.toUpperCase(Locale.ROOT);
                litUntil = 0;
            }
            if (mapping.isDown()) litUntil = time + 120;
        }

        int width(Font font) {
            return Math.max(KEY_WIDTH, Math.min(46, font.width(text) + 7));
        }

        void draw(GuiGraphics gui, Font font, int x, int y, int width, long time) {
            boolean pressed = litUntil > time;
            int edge = pressed ? 0xffccfff2 : 0xcce5ebf0;
            gui.fill(x + 1, y + 1, x + width - 1, y + KEY_HEIGHT - 1, pressed ? 0xf593efd5 : 0xb8141f2a);
            gui.renderOutline(x, y, width, KEY_HEIGHT, edge);
            int size = font.width(text);
            int ink = pressed ? 0xff0e302c : 0xfff5f9fd;
            if (size <= width - 4) {
                gui.drawString(font, text, x + (width - size + 1) / 2, y + 3, ink, false);
                return;
            }
            float scale = (width - 4f) / size;
            gui.pose().pushPose();
            gui.pose().translate(x + Math.round((width - size * scale) / 2), y + Math.round((KEY_HEIGHT - font.lineHeight * scale) / 2), 0);
            gui.pose().scale(scale, scale, 1);
            gui.drawString(font, text, 0, 0, ink, false);
            gui.pose().popPose();
        }
    }

    private static final class Row {
        final int modes;
        final String action;
        final Cap left, right;
        Component label;
        private int remaining = -1;
        private int width;
        private boolean shown;

        Row(int modes, String action, Cap left) { this(modes, action, left, null); }
        Row(int modes, String action, Cap left, Cap right) {
            this.modes = modes;
            this.action = action;
            this.left = left;
            this.right = right;
            this.label = Component.translatable("hud.j35a.guide." + action);
        }

        boolean show(J35AEntity plane, boolean ground) {
            if (left == null) return false;
            if (action.equals("zoom")) return J35AChaseCamera.mode != 0;
            if (action.equals("gear")) return !ground || !plane.isGearDown();
            if (action.equals("missile")) {
                if (ground || !plane.isBayOpen()) return false;
                if (remaining != plane.missiles()) {
                    remaining = plane.missiles();
                    label = Component.translatable("hud.j35a.guide.missile",remaining);
                }
                return true;
            }
            return (modes & (ground ? GROUND : AIR)) != 0;
        }
    }

    void draw(GuiGraphics gui, Font font, J35AEntity plane, boolean ground) {
        long time = Util.getMillis();
        int count = 0, column = 2 * KEY_WIDTH + GAP, longest = 0;
        for (Row row : rows) {
            row.shown = row.show(plane,ground);
            if (!row.shown) continue;
            row.left.update(time);
            row.width = row.left.width(font);
            if (row.right != null) {
                row.right.update(time);
                row.width += row.right.width(font) + GAP;
            }
            column = Math.max(column, row.width);
            longest = Math.max(longest, font.width(row.label));
            count++;
        }
        var layout = GuideLayout.fit(gui.guiWidth(), gui.guiHeight(), count, column + 7 + longest);
        gui.pose().pushPose();
        gui.pose().translate(layout.x(), layout.y(), 0);
        gui.pose().scale(layout.scale(), layout.scale(), 1);
        int y = 0;
        for (Row row : rows) {
            if (!row.shown) continue;
            boolean toggle = row.action.equals("hide");
            if (toggle) y += GuideLayout.EXTRA;
            int x = column - row.width;
            int w = row.left.width(font);
            row.left.draw(gui, font, x, y, w, time);
            if (row.right != null) row.right.draw(gui, font, x + w + GAP, y, row.right.width(font), time);
            gui.drawString(font, row.label, column + 7, y + 2, toggle ? 0xffaaf1df : 0xffffffff, true);
            y += GuideLayout.STEP;
        }
        gui.pose().popPose();
    }
}
