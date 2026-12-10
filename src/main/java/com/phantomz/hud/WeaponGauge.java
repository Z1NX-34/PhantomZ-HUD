package com.phantomz.hud;

import static com.phantomz.hud.HudDraw.*;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.RegistryObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * One slim meter next to the skill diamonds for the weapons that track their own resource:
 * Yamato (Nightfall) with its devil-trigger stacks, Napoleon Buster (Weapons of Miracles) with its chambers and charge,
 * and the sunblade (Weapons of Miracles) with its heat / soul meter. Values are read from the skills' own data by
 * reflection, so neither mod is required. Nightfall draws the devil bar itself at the bottom-right of the screen; that
 * bar is blocked (depth occluder over exactly its rectangle) while this meter is shown.
 */
final class WeaponGauge {
    private WeaponGauge() {}

    private static final Logger LOG = LogManager.getLogger("PhantomZHud/WeaponGauge");
    private static final String EFN = "com.hm.efn.gameasset.EFNSKillDataKeys";
    private static final String WOM = "reascer.wom.skill.WOMSkillDataKeys";

    enum Kind { NONE, DEVIL, BULLET, SUN }

    static final class Info {
        Kind kind = Kind.NONE;
        String label = "", text = "";
        float fill;
        int cells;
        int col, dark;
        boolean full;
        int bullets, over;
    }

    private static final Info NONE = new Info();
    private static Info cached = NONE;
    private static long cachedAt;

    private static boolean failed, init;
    private static Method getDm, hasData, getData, getStack, getRes, getMaxRes, getMaxStack;
    private static final Map<String, Object> KEYS = new HashMap<>();

    private static void init() throws Exception {
        if (init) return;
        Class<?> sc = Class.forName("yesman.epicfight.skill.SkillContainer");
        Class<?> dm = Class.forName("yesman.epicfight.skill.SkillDataManager");
        Class<?> key = Class.forName("yesman.epicfight.skill.SkillDataKey");
        Class<?> sk = Class.forName("yesman.epicfight.skill.Skill");
        getDm = sc.getMethod("getDataManager");
        hasData = dm.getMethod("hasData", key);
        getData = dm.getMethod("getDataValue", key);
        getStack = sc.getMethod("getStack");
        getRes = sc.getMethod("getResource");
        getMaxRes = sc.getMethod("getMaxResource");
        getMaxStack = sk.getMethod("getMaxStack");
        init = true;
    }

    private static Object key(String cls, String field) {
        String id = cls + "#" + field;
        if (KEYS.containsKey(id)) return KEYS.get(id);
        Object k = null;
        try {
            Object ro = Class.forName(cls).getField(field).get(null);
            k = ro instanceof RegistryObject<?> r ? r.get() : ro;
        } catch (Throwable t) {
            LOG.warn("Skill data key {} not found: {}", id, t.toString());
        }
        KEYS.put(id, k);
        return k;
    }

    private static boolean has(Object container, String cls, String field) throws Exception {
        Object k = key(cls, field);
        return k != null && container != null && (Boolean) hasData.invoke(getDm.invoke(container), k);
    }

    /** The skill's data value, or null when the container has none under that key. */
    private static Object val(Object container, String cls, String field) throws Exception {
        if (!has(container, cls, field)) return null;
        return getData.invoke(getDm.invoke(container), key(cls, field));
    }

    private static int i(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static float f(Object o) {
        return o instanceof Number n ? n.floatValue() : 0f;
    }

    private static boolean b(Object o) {
        return o instanceof Boolean v && v;
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

    private static int mix(int a, int c, float t) {
        t = clamp01(t);
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((c >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1f - t) + ((c >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (c & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** The meter to show right now (Kind.NONE when no supported weapon is held). Cached for a few milliseconds. */
    static Info current() {
        if (failed || !ModList.get().isLoaded("epicfight")) return NONE;
        long now = System.nanoTime();
        if (now - cachedAt < 4_000_000L) return cached;
        cachedAt = now;
        cached = NONE;
        try {
            init();
            EpicFightSkills.visible();                          // refreshes the containers below
            Object inn = EpicFightSkills.innate();
            Info in = null;
            if (inn != null && ModList.get().isLoaded("efn") && has(inn, EFN, "DOPPELGANGER_TICK")) {
                in = devil(inn);
            } else if (EpicFightSkills.napoleon != null && ModList.get().isLoaded("wom")) {
                in = bullet(EpicFightSkills.napoleon);
            } else if (EpicFightSkills.solar != null && ModList.get().isLoaded("wom")) {
                in = sun(EpicFightSkills.solar, inn);
            }
            if (in != null) cached = in;
        } catch (Throwable t) {
            failed = true;
            LOG.warn("Weapon gauge unavailable: {}", t.toString());
            cached = NONE;
        }
        return cached;
    }

    private static Info devil(Object inn) throws Exception {
        int stack = (Integer) getStack.invoke(inn);
        float res = (Float) getRes.invoke(inn), max = (Float) getMaxRes.invoke(inn);
        Object skill = EpicFightSkills.skillOf(inn);
        int ms = skill == null ? 10 : (Integer) getMaxStack.invoke(skill);
        int cells = Math.max(1, Math.min(10, ms <= 0 ? 10 : ms));
        stack = Math.max(0, Math.min(cells, stack));
        float frac = max > 0f ? clamp01(res / max) : 0f;
        Info in = new Info();
        in.kind = Kind.DEVIL;
        in.label = "DEVIL";
        in.cells = cells;
        in.fill = stack >= cells ? 1f : (stack + frac) / cells;
        in.text = stack + "/" + cells;
        in.col = argb(236, 70, 96, 255);
        in.dark = argb(116, 22, 58, 255);
        in.full = stack >= cells;
        return in;
    }

    private static Info bullet(Object nap) throws Exception {
        int loaded = Math.max(0, Math.min(6, i(val(nap, WOM, "BULLET_LOADED"))));
        int over = Math.max(0, Math.min(loaded, i(val(nap, WOM, "BULLET_OVERLOADED"))));
        int charge = Math.max(0, Math.min(1000, i(val(nap, WOM, "CHARGE"))));
        Info in = new Info();
        in.kind = Kind.BULLET;
        in.label = "CHARGE";
        in.bullets = loaded;
        in.over = over;
        in.fill = charge / 1000f;
        in.text = Math.round(charge / 10f) + "%";
        in.col = argb(255, 200, 84, 255);
        in.dark = argb(176, 104, 30, 255);
        in.full = b(val(nap, WOM, "CHARGED")) || charge >= 1000;
        return in;
    }

    private static Info sun(Object sol, Object inn) throws Exception {
        float heat = Math.max(0f, Math.min(100f, f(val(sol, WOM, "HEAT_LEVEL"))));
        boolean soul = (inn != null && b(val(inn, WOM, "SOLAR_OBSCURIDAD"))) || i(val(sol, WOM, "HEATING_SPEED")) == -5;
        Info in = new Info();
        in.kind = Kind.SUN;
        in.label = soul ? "SOUL" : "HEAT";
        in.fill = heat / 100f;
        in.text = String.valueOf(Math.round(heat));
        if (soul) {
            in.col = argb(150, 132, 255, 255);
            in.dark = argb(66, 52, 160, 255);
        } else {
            in.col = mix(argb(255, 190, 70, 255), argb(255, 70, 52, 255), in.fill);
            in.dark = mix(argb(176, 108, 30, 255), argb(138, 30, 26, 255), in.fill);
        }
        in.full = heat >= 100f;
        return in;
    }

    static boolean active() {
        return current().kind != Kind.NONE;
    }

    // ------------------------------------------------------------------------------------------ drawing

    private static final float H = 7f, LEN = 76f, PIP = 4.6f;

    private static float labelWidth(Font font, Info in) {
        return font.width(in.label) * 0.6f + 3f;
    }

    /** Width the meter takes (label, chambers, bar), for the module's frame. */
    static float reach() {
        Info in = current();
        if (in.kind == Kind.NONE) return 0f;
        Font font = Minecraft.getInstance().font;
        return labelWidth(font, in) + (in.kind == Kind.BULLET ? 6 * PIP + 2f : 0f) + H + LEN + 4f;
    }

    /** Draws the meter with its left edge at x and its vertical centre at cy (in the current pose's units). */
    static void render(GuiGraphics g, Font font, float x, float cy) {
        Info in = current();
        if (in.kind == Kind.NONE) return;
        float lw = labelWidth(font, in);
        g.pose().pushPose();
        g.pose().translate(x, cy - 2.4f, 0f);
        g.pose().scale(0.6f, 0.6f, 1f);
        g.drawString(font, in.label, 0, 0, GOLD, true);
        g.pose().popPose();

        float bx = x + lw;
        Matrix4f m = g.pose().last().pose();
        if (in.kind == Kind.BULLET) {
            for (int k = 0; k < 6; k++) {
                float px = bx + k * PIP + 2f;
                boolean loaded = k < in.bullets;
                boolean hot = loaded && k >= in.bullets - in.over;
                diamondFill(m, withAlpha(INK, 235), px, cy, 2.2f, 2.2f);
                if (loaded) diamondFill(m, hot ? RED : argb(255, 206, 96, 255), px, cy, 1.5f, 1.5f);
                diamondLine(m, loaded ? GOLD : DGOLD, px, cy, 2.2f, 2.2f, 0.5f);
            }
            bx += 6 * PIP + 2f;
        }

        int col = in.col, dark = in.dark;
        if (in.full) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 160.0);
            col = mix(col, WHITE, 0.35f * pulse);
        }
        float start = bx + H, y0 = cy - H / 2f;
        PlayerBlock.barAt(g, font, start, y0, H, LEN, in.fill, col, dark, -1f, in.text);

        // cell dividers on the devil meter
        if (in.cells > 1) {
            m = g.pose().last().pose();
            float ya = y0 + 1.1f, yb = y0 + H - 1.1f;
            for (int k = 1; k < in.cells; k++) {
                float xt = start + LEN * k / in.cells;
                line(m, withAlpha(INK, 175), xt - (ya - y0), ya, xt - (yb - y0), yb, 0.6f);
            }
        }
    }

    // ------------------------------------------------------------------------------------------ blocking Nightfall's own bar

    private static boolean occluding, depthWas;

    /** True while Nightfall's own devil bar (Yamato) is replaced by this meter. */
    static boolean replacesDevilBar() {
        return HudConfig.ENABLED.get() && HudConfig.SHOW_SKILLS.get() && current().kind == Kind.DEVIL;
    }

    static void begin(GuiGraphics g, int sw, int sh) {
        if (occluding) return;
        // Nightfall's rectangle: 96 x 26 at (sw - 112, sh - 58)
        float x0 = sw - 113f, x1 = sw - 15f, y0 = sh - 59f, y1 = sh - 31f;
        Matrix4f m = g.pose().last().pose();
        g.flush();
        depthWas = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        RenderSystem.enableDepthTest();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.colorMask(false, false, false, false);
        try {
            polyZ(m, WHITE, 300f, x0, y0, x1, y0, x1, y1, x0, y1);
        } finally {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
        }
        occluding = true;
    }

    static void end(GuiGraphics g) {
        if (!occluding) return;
        occluding = false;
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        if (!depthWas) RenderSystem.disableDepthTest();
    }
}
